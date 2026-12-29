-- 1.28.0: a PLAYER can say "the match is over" by sending a screenshot of the final screen.
-- The match stays LIVE in the database (publish_result still works) but is flagged: the players stop sharing,
-- the organizer / referee get a notification and enter the score looking at the screenshot.
alter table public.matches
  add column if not exists result_requested_at timestamptz,
  add column if not exists result_requested_by uuid references public.profiles(id) on delete set null;

-- the flag belongs to one "live period": any status change (stop, restart, finish) clears it
create or replace function public._matches_clear_result_request() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.status is distinct from old.status then
    new.result_requested_at := null;
    new.result_requested_by := null;
  end if;
  return new;
end $$;
drop trigger if exists matches_clear_result_request on public.matches;
create trigger matches_clear_result_request before update on public.matches
  for each row execute function public._matches_clear_result_request();

-- player: send the final screenshot (the file was uploaded to match-evidence/<match>/...)
create or replace function public.match_result_request(p_match uuid, p_path text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype; t public.tournaments%rowtype; v_first boolean; r record; v_name text;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not public._is_player(p_match, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  if left(coalesce(p_path, ''), 37) <> p_match::text || '/' then raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into m from public.matches where id = p_match for update;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
  -- at most 3 pictures per player per match (no spam)
  if (select count(*) from public.match_evidence e where e.match_id = p_match and e.captured_by = v_uid) >= 3 then
    raise exception 'too many pictures' using errcode = 'P0001'; end if;
  select * into t from public.tournaments where id = m.tournament_id;
  v_name := public._duel_name(v_uid);
  insert into public.match_evidence (match_id, subject_user, subject_name, path, kind, reported_home, reported_away, captured_by)
  values (p_match, v_uid, v_name, p_path, 'final', m.home_score, m.away_score, v_uid);
  v_first := m.result_requested_at is null;
  if v_first then
    update public.matches set result_requested_at = now(), result_requested_by = v_uid, sharing = false where id = p_match;
    -- organizer + referee
    for r in select distinct x as uid from unnest(array[t.created_by, m.referee_id]) x where x is not null and x <> v_uid loop
      insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
      values (r.uid, 'match_live', coalesce(v_name, 'Ciyaartoy'), 'Natiijo la codsaday',
              coalesce(t.name, 'Tartanka') || ': ' || coalesce(v_name, 'ciyaartoy') || ' wuxuu sheegay inay ciyaartu dhammaatay. Fur sawirka oo qor natiijada.', p_match, t.id);
    end loop;
    -- the other player
    for r in select mu.user_id from public._match_users(p_match) mu where mu.user_id is not null and mu.user_id <> v_uid loop
      insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
      values (r.user_id, 'info', coalesce(v_name, 'Ciyaartoy'), 'Ciyaarta waa la dhammeeyay',
              coalesce(v_name, 'Ciyaartoy') || ' ayaa sheegay inay ciyaartu dhammaatay. Referee-ga/abaabulaha ayaa natiijada qorayaa.', p_match, t.id);
    end loop;
    perform public.log_audit('match_result_request', 'matches', p_match::text, jsonb_build_object('by', v_uid));
  end if;
end $$;
revoke all on function public.match_result_request(uuid, text) from public, anon;
grant execute on function public.match_result_request(uuid, text) to authenticated;

-- organizer / referee: the request was a mistake, the match goes on (players share again)
create or replace function public.match_result_resume(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; t public.tournaments%rowtype; r record;
begin
  if (select auth.uid()) is null or not public._can_review(p_match) then raise exception 'forbidden' using errcode = '42501'; end if;
  select * into m from public.matches where id = p_match for update;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
  update public.matches set result_requested_at = null, result_requested_by = null where id = p_match;
  select * into t from public.tournaments where id = m.tournament_id;
  for r in select mu.user_id from public._match_users(p_match) mu where mu.user_id is not null loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
    values (r.user_id, 'match_live', 'Referee', 'Ciyaarta way sii socotaa',
            coalesce(t.name, 'Tartanka') || ': ciyaartu ma dhammaan. Mar kale wadaag shaashadda.', p_match, t.id);
  end loop;
  perform public.log_audit('match_result_resume', 'matches', p_match::text, '{}'::jsonb);
end $$;
revoke all on function public.match_result_resume(uuid) from public, anon;
grant execute on function public.match_result_resume(uuid) to authenticated;

-- players may upload their final screenshot while the match is LIVE
drop policy if exists match_evidence_insert on storage.objects;
create policy match_evidence_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'match-evidence' and (
    public._can_review(((storage.foldername(name))[1])::uuid)
    or (public._is_player(((storage.foldername(name))[1])::uuid, (select auth.uid()))
        and exists (select 1 from public.matches mm where mm.id = ((storage.foldername(name))[1])::uuid and mm.status = 'live'))));

-- the flag is visible in match_details
do $$
declare o text; d text;
begin
  o := pg_get_functiondef('public.match_details(uuid)'::regprocedure);
  d := replace(o, '''status'', m.status,', '''status'', m.status, ''result_requested'', m.result_requested_at is not null,');
  if d = o then raise exception 'no change in match_details'; end if;
  execute d;
end $$;
