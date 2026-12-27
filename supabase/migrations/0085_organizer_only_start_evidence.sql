-- 1.19.0: (1) only the organizer of a tournament can START it; staff / owner can only STOP a live match or cancel;
--         (2) screenshot evidence of the final screens of both players, stored with the score the referee entered.

create or replace function public._can_start_tournament(p_tournament uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.tournaments t where t.id = p_tournament and t.created_by = (select auth.uid()));
$$;
revoke all on function public._can_start_tournament(uuid) from public, anon, authenticated;

do $$
declare d text; o text; f text;
begin
  foreach f in array array['organizer_start_tournament(uuid)', 'organizer_start_ready_matches(uuid)'] loop
    o := pg_get_functiondef(('public.' || f)::regprocedure);
    d := replace(o, 'public.can_run_tournament(p_tournament)', 'public._can_start_tournament(p_tournament)');
    if d = o then raise exception 'no change in %', f; end if;
    execute d;
  end loop;
  foreach f in array array['start_match(uuid)', 'start_match_now(uuid)'] loop
    o := pg_get_functiondef(('public.' || f)::regprocedure);
    d := replace(o, 'public.can_run_tournament(m.tournament_id)', 'public._can_start_tournament(m.tournament_id)');
    if d = o then raise exception 'no change in %', f; end if;
    execute d;
  end loop;
  o := pg_get_functiondef('public.start_tournament_now(uuid)'::regprocedure);
  d := replace(o, E'if t.status <> ''open'' then raise exception ''tournament not open''',
      E'if t.created_by is distinct from (select auth.uid()) then raise exception ''forbidden'' using errcode = ''42501''; end if;\n    if t.status <> ''open'' then raise exception ''tournament not open''');
  if d = o then raise exception 'no change in start_tournament_now'; end if;
  execute d;
end $$;

-- staff / owner: stop a LIVE match (it goes back to READY; the organizer can start it again or cancel the tournament)
create or replace function public.staff_stop_live(p_match uuid, p_reason text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; t public.tournaments%rowtype; r record; v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
begin
  if not public.is_staff() then raise exception 'forbidden' using errcode = '42501'; end if;
  if v_reason is not null and char_length(v_reason) > 200 then raise exception 'reason too long' using errcode = '22023'; end if;
  select * into m from public.matches where id = p_match for update;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
  select * into t from public.tournaments where id = m.tournament_id;
  perform set_config('app.quick_start', 'on', true);
  update public.matches set status = 'ready', started_at = null, sharing = false where id = p_match;
  perform set_config('app.quick_start', 'off', true);
  for r in select user_id from public._match_users(p_match) loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
    values (r.user_id, 'info', 'Admin', 'LIVE-ka waa la joojiyay',
            coalesce(t.name, 'Tartanka') || ': ciyaarta waa la hakiyay' || coalesce('. Sabab: ' || v_reason, '') || '.', p_match, t.id);
  end loop;
  if t.created_by is not null then
    insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
    values (t.created_by, 'info', 'Admin', 'LIVE-ka waa la joojiyay',
            coalesce(t.name, 'Tartanka') || ': Admin ayaa joojiyay ciyaar LIVE ah' || coalesce('. Sabab: ' || v_reason, '') || '.', p_match, t.id);
  end if;
  perform public.log_audit('staff_stop_live', 'matches', p_match::text, jsonb_build_object('reason', v_reason));
end $$;
revoke all on function public.staff_stop_live(uuid, text) from public, anon;
grant execute on function public.staff_stop_live(uuid, text) to authenticated;

-- evidence
create table if not exists public.match_evidence (
  id uuid primary key default gen_random_uuid(),
  match_id uuid not null references public.matches(id) on delete cascade,
  subject_user uuid references public.profiles(id) on delete set null,
  subject_name text,
  path text not null,
  kind text not null default 'final' check (kind in ('final', 'manual')),
  reported_home integer,
  reported_away integer,
  captured_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists match_evidence_match_idx on public.match_evidence (match_id, created_at);
alter table public.match_evidence enable row level security;

create or replace function public.match_evidence_add(p_match uuid, p_subject uuid, p_path text, p_kind text default 'final') returns uuid
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; v_id uuid; v_kind text := case when p_kind = 'manual' then 'manual' else 'final' end;
begin
  if (select auth.uid()) is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not public._can_review(p_match) then raise exception 'forbidden' using errcode = '42501'; end if;
  if left(coalesce(p_path, ''), 37) <> p_match::text || '/' then raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into m from public.matches where id = p_match;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  insert into public.match_evidence (match_id, subject_user, subject_name, path, kind, reported_home, reported_away, captured_by)
  values (p_match, p_subject, case when p_subject is null then null else public._duel_name(p_subject) end, p_path, v_kind,
          m.home_score, m.away_score, (select auth.uid()))
  returning id into v_id;
  return v_id;
end $$;
revoke all on function public.match_evidence_add(uuid, uuid, text, text) from public, anon;
grant execute on function public.match_evidence_add(uuid, uuid, text, text) to authenticated;

create or replace function public.match_evidence_list(p_match uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid());
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not (public._can_review(p_match) or public._is_player(p_match, v_uid)) then return '[]'::jsonb; end if;
  return coalesce((select jsonb_agg(jsonb_build_object(
      'id', e.id, 'path', e.path, 'kind', e.kind, 'subject_name', e.subject_name,
      'reported_home', e.reported_home, 'reported_away', e.reported_away, 'created_at', e.created_at,
      'home_name', (select x.name from public.tournament_entries x where x.id = m.home_participant_id),
      'away_name', (select x.name from public.tournament_entries x where x.id = m.away_participant_id)) order by e.created_at)
    from public.match_evidence e join public.matches m on m.id = e.match_id where e.match_id = p_match), '[]'::jsonb);
end $$;
revoke all on function public.match_evidence_list(uuid) from public, anon;
grant execute on function public.match_evidence_list(uuid) to authenticated;

-- private bucket
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('match-evidence', 'match-evidence', false, 3145728, array['image/jpeg'])
on conflict (id) do nothing;

drop policy if exists match_evidence_insert on storage.objects;
create policy match_evidence_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'match-evidence' and public._can_review(((storage.foldername(name))[1])::uuid));
drop policy if exists match_evidence_select on storage.objects;
create policy match_evidence_select on storage.objects for select to authenticated
  using (bucket_id = 'match-evidence' and (public._can_review(((storage.foldername(name))[1])::uuid)
         or public._is_player(((storage.foldername(name))[1])::uuid, (select auth.uid()))));
