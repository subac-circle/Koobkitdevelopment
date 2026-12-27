-- 0078 (Koobkit 1.13.1): Quick Match screenshots (the proof), history, and the Live tab list of duels that are screen-shared.
-- Rollback: supabase/rollback/0078_duel_screenshots_live_down.sql

create table if not exists public.duel_shots (
  id uuid primary key default gen_random_uuid(),
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  path text not null,
  created_at timestamptz not null default now()
);
create index if not exists duel_shots_match_idx on public.duel_shots (match_id);
alter table public.duel_shots enable row level security;
revoke all on public.duel_shots from anon, authenticated;

-- public bucket, unguessable paths "<match id>/<user id>_<time>.jpg"; only the 2 players of a duel may upload
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('duel-shots', 'duel-shots', true, 1500000, array['image/jpeg'])
on conflict (id) do nothing;

create or replace function public._duel_can_shoot(p_name text) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_match uuid;
begin
  if v_uid is null then return false; end if;
  if split_part(p_name, '/', 1) !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then return false; end if;
  v_match := split_part(p_name, '/', 1)::uuid;
  if split_part(p_name, '/', 2) not like (v_uid::text || '\_%') then return false; end if;
  return exists (select 1 from public.duels d where d.match_id = v_match and v_uid in (d.user_a, d.user_b) and d.status in ('ready', 'finished'));
end $$;
revoke all on function public._duel_can_shoot(text) from public, anon;
grant execute on function public._duel_can_shoot(text) to authenticated;

drop policy if exists duel_shots_insert on storage.objects;
create policy duel_shots_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'duel-shots' and public._duel_can_shoot(name));

-- duels can be watched by many, but never more than 30 at once
create or replace function public._duel_start(p_duel uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare d public.duels%rowtype; tid uuid; pa uuid; pb uuid; mid uuid; gname text;
begin
  select * into d from public.duels where id = p_duel for update;
  if not found or d.status <> 'pending' or d.user_b is null then return; end if;
  perform set_config('app.quick_start', 'on', true);
  gname := case d.game when 'efootball' then 'eFootball' else 'FC Mobile' end;
  insert into public.tournaments (game, name, format, status, max_participants, visibility, match_format, is_duel, created_by, starts_at, max_viewers)
  values (d.game, left(gname || ': ' || public._duel_name(d.user_a) || ' vs ' || public._duel_name(d.user_b), 80),
          'knockout', 'ongoing', 2, 'private', d.match_format, true, null, now(), 30)
  returning id into tid;
  insert into public.tournament_participants (tournament_id, user_id) values (tid, d.user_a) returning id into pa;
  insert into public.tournament_participants (tournament_id, user_id) values (tid, d.user_b) returning id into pb;
  insert into public.matches (tournament_id, round, match_index, home_participant_id, away_participant_id, status, stage, started_at)
  values (tid, 1, 1, pa, pb, 'live', 'knockout', now()) returning id into mid;
  update public.duels set status = 'ready', match_id = mid, tournament_id = tid, a_ok = true, b_ok = true where id = p_duel;
end $$;
revoke all on function public._duel_start(uuid) from public, anon, authenticated;

-- a player registers an uploaded screenshot. Taking one means "the game is over": the opponent is told to enter the result.
create or replace function public.duel_shot_add(p_match uuid, p_path text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype; v_first boolean;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where match_id = p_match;
  if not found or v_uid not in (d.user_a, d.user_b) then raise exception 'duel not found' using errcode = 'P0002'; end if;
  if d.status not in ('ready', 'finished') or (d.status = 'finished' and d.finished_at < now() - interval '6 hours') then
    raise exception 'duel expired' using errcode = 'P0001'; end if;
  if p_path is null or left(p_path, length(p_match::text || '/' || v_uid::text || '_')) <> (p_match::text || '/' || v_uid::text || '_') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  if (select count(*) from public.duel_shots s where s.match_id = p_match and s.user_id = v_uid) >= 3 then
    raise exception 'shot limit' using errcode = 'P0001'; end if;
  v_first := not exists (select 1 from public.duel_shots s where s.match_id = p_match and s.user_id = v_uid);
  insert into public.duel_shots (match_id, user_id, path) values (p_match, v_uid, p_path);
  if v_first and d.status = 'ready' then
    perform public._duel_notify(case when v_uid = d.user_a then d.user_b else d.user_a end,
      'Screenshot la qaaday', public._duel_name(v_uid) || ' ayaa qaaday screenshot: ciyaarta waa dhammaatay. Gudbi natiijada.', p_match);
  end if;
end $$;
revoke all on function public.duel_shot_add(uuid, text) from public, anon;
grant execute on function public.duel_shot_add(uuid, text) to authenticated;

-- my Quick Match history: newest first. The score is shown only when both players agreed (or it ended by a forfeit: no score).
create or replace function public.duel_history(p_limit integer default 20) returns jsonb
language sql stable security definer set search_path = '' as $$
  select coalesce(jsonb_agg(x order by (x->>'sort') desc), '[]'::jsonb) from (
    select jsonb_build_object(
      'id', d.id, 'match_id', d.match_id, 'game', d.game, 'match_format', d.match_format, 'status', d.status, 'kind', d.kind,
      'sort', coalesce(d.finished_at, d.created_at),
      'at', coalesce(d.finished_at, d.created_at),
      'agreed', d.status = 'finished' and m.home_score is not null and m.away_score is not null,
      'forfeit', d.status = 'finished' and (m.home_score is null or m.away_score is null),
      'my_score', case when d.status = 'finished' then case when (select auth.uid()) = d.user_a then m.home_score else m.away_score end end,
      'opp_score', case when d.status = 'finished' then case when (select auth.uid()) = d.user_a then m.away_score else m.home_score end end,
      'i_won', case when d.status = 'finished' then
                 (select tp.user_id = (select auth.uid()) from public.tournament_participants tp where tp.id = m.winner_participant_id) end,
      'delta', (select e.delta from public.rating_events e where e.match_id = d.match_id and e.user_id = (select auth.uid()) and e.kind = 'match'),
      'opponent', (select jsonb_build_object('id', o.id, 'name', coalesce(nullif(btrim(o.display_name), ''), o.username, 'Ciyaartoy'),
                          'username', o.username, 'avatar_url', o.avatar_url)
                     from public.profiles o where o.id = case when (select auth.uid()) = d.user_a then d.user_b else d.user_a end),
      'shots', coalesce((select jsonb_agg(jsonb_build_object('path', s.path, 'mine', s.user_id = (select auth.uid()), 'at', s.created_at) order by s.created_at)
                           from public.duel_shots s where s.match_id = d.match_id), '[]'::jsonb)
    ) as x
    from public.duels d left join public.matches m on m.id = d.match_id
   where (select auth.uid()) in (d.user_a, d.user_b) and d.match_id is not null and d.status in ('ready', 'finished', 'cancelled')
   order by coalesce(d.finished_at, d.created_at) desc
   limit least(greatest(coalesce(p_limit, 20), 1), 50)
  ) t;
$$;
revoke all on function public.duel_history(integer) from public, anon;
grant execute on function public.duel_history(integer) to authenticated;

-- Live tab: Quick Match duels whose players are screen-sharing right now
create or replace function public.live_duels()
returns table(match_id uuid, game text, home_name text, away_name text, home_photo text, away_photo text, home_rating integer, away_rating integer, started_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select d.match_id, d.game,
         coalesce(nullif(btrim(a.display_name), ''), a.username, 'Ciyaartoy'),
         coalesce(nullif(btrim(b.display_name), ''), b.username, 'Ciyaartoy'),
         a.avatar_url, b.avatar_url,
         coalesce(ra.rating, 1000), coalesce(rb.rating, 1000), m.started_at
    from public.duels d
    join public.matches m on m.id = d.match_id and m.status = 'live' and m.sharing
    join public.profiles a on a.id = d.user_a
    join public.profiles b on b.id = d.user_b
    left join public.player_ratings ra on ra.user_id = d.user_a
    left join public.player_ratings rb on rb.user_id = d.user_b
   where d.status = 'ready' and (select auth.uid()) is not null
   order by m.started_at desc limit 30;
$$;
revoke all on function public.live_duels() from public, anon;
grant execute on function public.live_duels() to authenticated;

-- duel_overview JSON: how many screenshots each side took
create or replace function public._duel_json(p_duel uuid, p_uid uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'id', d.id, 'kind', d.kind, 'game', d.game, 'match_format', d.match_format, 'status', d.status,
    'match_id', d.match_id, 'mismatches', d.mismatches,
    'expires_in', greatest(0, extract(epoch from d.expires_at - now())::int),
    'me_ok', case when p_uid = d.user_a then d.a_ok else d.b_ok end,
    'opp_ok', case when p_uid = d.user_a then d.b_ok else d.a_ok end,
    'i_started', p_uid = d.user_a,
    'my_report', (select jsonb_build_object('my', r.my_score, 'opp', r.opp_score) from public.duel_reports r where r.match_id = d.match_id and r.user_id = p_uid),
    'opp_reported', exists (select 1 from public.duel_reports r where r.match_id = d.match_id and r.user_id <> p_uid),
    'my_shots', (select count(*) from public.duel_shots s where s.match_id = d.match_id and s.user_id = p_uid),
    'opp_shots', (select count(*) from public.duel_shots s where s.match_id = d.match_id and s.user_id <> p_uid),
    'opponent', (select jsonb_build_object('id', o.id, 'name', coalesce(nullif(btrim(o.display_name), ''), o.username, 'Ciyaartoy'),
                   'username', o.username, 'avatar_url', o.avatar_url,
                   'in_game_name', (select g.in_game_name from public.game_accounts g where g.user_id = o.id and g.game = d.game),
                   'rating', coalesce(pr.rating, 1000), 'tier', public.rating_tier(coalesce(pr.rating, 1000)))
                  from public.profiles o left join public.player_ratings pr on pr.user_id = o.id
                 where o.id = case when p_uid = d.user_a then d.user_b else d.user_a end)
  ) from public.duels d where d.id = p_duel;
$$;
revoke all on function public._duel_json(uuid, uuid) from public, anon, authenticated;
