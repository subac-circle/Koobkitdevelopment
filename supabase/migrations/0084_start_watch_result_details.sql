-- 1.18.0: "Notify me when start" for full tournaments + the finished-tournament details page.

create table if not exists public.tournament_start_watch (
  tournament_id uuid not null references public.tournaments(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (tournament_id, user_id)
);
alter table public.tournament_start_watch enable row level security;

-- on / off (one tap); only while the tournament has not started
create or replace function public.tournament_watch_set(p_tournament uuid, p_on boolean) returns boolean
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.tournaments where id = p_tournament and deleted_at is null;
  if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
  if t.visibility <> 'public' and not (public.can_run_tournament(t.id) or exists (
       select 1 from public.tournament_participants tp where tp.tournament_id = t.id and tp.user_id = v_uid)) then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if p_on then
    if t.status <> 'open' then raise exception 'already started' using errcode = 'P0001'; end if;
    insert into public.tournament_start_watch (tournament_id, user_id) values (p_tournament, v_uid) on conflict do nothing;
  else
    delete from public.tournament_start_watch where tournament_id = p_tournament and user_id = v_uid;
  end if;
  return p_on;
end $$;
revoke all on function public.tournament_watch_set(uuid, boolean) from public, anon;
grant execute on function public.tournament_watch_set(uuid, boolean) to authenticated;

create or replace function public.my_start_watches() returns uuid[]
language sql stable security definer set search_path = '' as $$
  select coalesce(array_agg(tournament_id), '{}') from public.tournament_start_watch where user_id = (select auth.uid());
$$;
revoke all on function public.my_start_watches() from public, anon;
grant execute on function public.my_start_watches() to authenticated;

-- first match LIVE of a tournament -> tell the watchers once: "X wuu bilowday • A vs B • LIVE NOW"
create or replace function public._notify_start_watchers() returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; t_name text; home_n text; away_n text;
begin
  if new.is_bye or new.status <> 'live' or old.status is not distinct from 'live' then return new; end if;
  if not exists (select 1 from public.tournament_start_watch w where w.tournament_id = new.tournament_id) then return new; end if;
  select name into t_name from public.tournaments where id = new.tournament_id;
  select name into home_n from public.tournament_entries where id = new.home_participant_id;
  select name into away_n from public.tournament_entries where id = new.away_participant_id;
  for r in select user_id from public.tournament_start_watch where tournament_id = new.tournament_id loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
    values (r.user_id, 'info', 'System', 'Tartanku wuu bilowday',
            coalesce(t_name, 'Tartan') || ' wuu bilowday ' || chr(8226) || ' ' || coalesce(home_n, '?') || ' vs ' || coalesce(away_n, '?') || ' ' || chr(8226) || ' LIVE NOW',
            new.id, new.tournament_id);
  end loop;
  delete from public.tournament_start_watch where tournament_id = new.tournament_id;
  return new;
exception when others then
  return new;
end $$;
drop trigger if exists matches_notify_start_watchers on public.matches;
create trigger matches_notify_start_watchers after update of status on public.matches
  for each row execute function public._notify_start_watchers();

-- details page of a finished tournament
create or replace function public.tournament_result_details(p_tournament uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare t public.tournaments%rowtype; c record; v_uid uuid := (select auth.uid());
begin
  select * into t from public.tournaments where id = p_tournament and deleted_at is null;
  if not found then return null; end if;
  if t.visibility <> 'public' and not (public.can_run_tournament(t.id) or public.is_staff() or exists (
       select 1 from public.tournament_participants tp where tp.tournament_id = t.id and tp.user_id = v_uid)) then
    return null;
  end if;
  select * into c from public.tournament_cards(array[p_tournament]);
  return jsonb_build_object(
    'name', t.name, 'game', t.game, 'format', t.format, 'match_format', t.match_format, 'status', t.status,
    'organizer', (select coalesce(nullif(btrim(p.display_name), ''), p.username) from public.public_profiles p where p.id = t.created_by),
    'starts_at', t.starts_at,
    'started_at', (select min(m.started_at) from public.matches m where m.tournament_id = t.id),
    'finished_at', c.finished_at,
    'joined', c.joined, 'prize_text', t.prize_text, 'prize_cents', c.prize_cents, 'currency', t.currency,
    'sponsor_name', t.sponsor_name, 'sponsor_details', t.sponsor_details,
    'viewers', c.viewers_total, 'follows_gained', c.follows_gained,
    'final', jsonb_build_object(
      'match_id', c.final_match_id, 'home_name', c.home_name, 'home_photo', c.home_photo,
      'away_name', c.away_name, 'away_photo', c.away_photo, 'home_score', c.home_score, 'away_score', c.away_score,
      'winner_name', c.winner_name, 'winner_photo', c.winner_photo, 'duration_min', c.duration_min),
    'goals_total', (select coalesce(sum(coalesce(m.home_score, 0) + coalesce(m.away_score, 0)), 0)::int
                      from public.matches m where m.tournament_id = t.id and m.status = 'finished' and not m.is_bye),
    'matches_played', (select count(*)::int from public.matches m where m.tournament_id = t.id and m.status = 'finished' and not m.is_bye),
    'matches', coalesce((select jsonb_agg(x order by (x->>'round')::int, (x->>'idx')::int) from (
        select jsonb_build_object('round', m.round, 'idx', m.match_index,
                 'home', (select e.name from public.tournament_entries e where e.id = m.home_participant_id),
                 'away', (select e.name from public.tournament_entries e where e.id = m.away_participant_id),
                 'home_score', m.home_score, 'away_score', m.away_score,
                 'home_won', m.winner_participant_id is not null and m.winner_participant_id = m.home_participant_id,
                 'away_won', m.winner_participant_id is not null and m.winner_participant_id = m.away_participant_id) x
          from public.matches m where m.tournament_id = t.id and m.status = 'finished' and not m.is_bye
          order by m.round, m.match_index limit 64) q), '[]'::jsonb));
end $$;
revoke all on function public.tournament_result_details(uuid) from public, anon;
grant execute on function public.tournament_result_details(uuid) to authenticated;
