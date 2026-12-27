-- 0069_match_referees (Koobkit 1.3.0, phase 2): ONE REFEREE PER MATCH that goes live together.
-- Referee pool of a tournament = its organizer (when he made himself referee) + its moderators ("Referee-yada tartanka").
-- * organizer_set_match_referee: the organizer (or owner) picks the referee of one match (null = clear).
-- * parallel tournaments: matches that start together each need a DIFFERENT referee. Free referees are assigned
--   automatically; when the pool is too small NOTHING starts (the matches stay 'ready') so the organizer can add referees.
-- * sequential tournaments (and a single ready match): the old behaviour, the starter is the referee.
create or replace function public._referee_pool(p_tournament uuid) returns uuid[]
language sql stable security definer set search_path = '' as $$
  select coalesce(array_agg(distinct x.u), '{}'::uuid[]) from (
    select t.created_by as u from public.tournaments t where t.id = p_tournament and t.organizer_is_referee
    union
    select m.user_id from public.tournament_moderators m where m.tournament_id = p_tournament
  ) x;
$$;
revoke all on function public._referee_pool(uuid) from public, anon, authenticated;

create or replace function public._assign_and_start(p_tournament uuid, p_statuses text[]) returns integer
language plpgsql security definer set search_path = '' as $f$
declare
  t public.tournaments%rowtype; ids uuid[]; k int; pool uuid[]; used uuid[]; m_id uuid; r uuid;
  started int := 0; ok boolean := true; me uuid := (select auth.uid());
begin
  select * into t from public.tournaments where id = p_tournament;
  select coalesce(array_agg(m.id order by m.round, m.match_index), '{}'::uuid[]) into ids
    from public.matches m
   where m.tournament_id = p_tournament and m.status = any(p_statuses) and not m.is_bye
     and m.home_participant_id is not null and m.away_participant_id is not null;
  k := coalesce(array_length(ids, 1), 0);
  if k = 0 then return 0; end if;

  if t.run_mode = 'sequential' or k = 1 then
    update public.matches
       set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, me)
     where id = ids[1];
    return 1;
  end if;

  -- parallel: a different referee for every match that starts together
  pool := public._referee_pool(p_tournament);
  select coalesce(array_agg(referee_id), '{}'::uuid[]) into used from public.matches where id = any(ids) and referee_id is not null;
  foreach m_id in array ids loop
    if exists (select 1 from public.matches where id = m_id and referee_id is null) then
      r := null;
      select u into r from unnest(pool) as u where u <> all(used) limit 1;
      if r is null then
        ok := false;
      else
        update public.matches set referee_id = r where id = m_id;
        used := used || r;
      end if;
    end if;
  end loop;
  if ok and (select count(distinct referee_id) from public.matches where id = any(ids)) <> k then ok := false; end if;
  if not ok then return 0; end if;

  update public.matches
     set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now())
   where id = any(ids);
  get diagnostics started = row_count;
  return started;
end $f$;
revoke all on function public._assign_and_start(uuid, text[]) from public, anon, authenticated;

create or replace function public.organizer_start_tournament(p_tournament uuid)
returns integer language plpgsql security definer set search_path to '' as $f$
declare t public.tournaments%rowtype; n int; v_started int;
begin
    if (select auth.uid()) is null or not public.can_run_tournament(p_tournament) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = p_tournament for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    select count(*) into n from public.tournament_participants where tournament_id = p_tournament;
    if n < 2 then raise exception 'at least 2 participants required' using errcode = 'P0001'; end if;

    perform set_config('app.quick_start', 'on', true);
    perform public._start_format(p_tournament);
    v_started := public._assign_and_start(p_tournament, array['ready']);
    perform set_config('app.quick_start', 'off', true);

    perform public.log_audit('organizer_start_tournament', 'tournaments', p_tournament::text,
        jsonb_build_object('players', n, 'live', v_started, 'format', t.format, 'run_mode', t.run_mode));
    return v_started;
end $f$;

create or replace function public.organizer_start_ready_matches(p_tournament uuid)
returns integer language plpgsql security definer set search_path to '' as $f$
declare v int; t public.tournaments%rowtype;
begin
    if (select auth.uid()) is null or not public.can_run_tournament(p_tournament) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = p_tournament;
    if not found or t.status <> 'ongoing' then
        raise exception 'tournament not ongoing' using errcode = 'P0001'; end if;
    if t.run_mode = 'sequential' and exists (
         select 1 from public.matches where tournament_id = p_tournament and status = 'live') then
        raise exception 'match still live' using errcode = 'P0001'; end if;
    v := public._assign_and_start(p_tournament, array['ready', 'scheduled']);
    perform public.log_audit('organizer_start_ready_matches', 'tournaments', p_tournament::text,
        jsonb_build_object('live', v, 'run_mode', t.run_mode));
    return v;
end $f$;
revoke all on function public.organizer_start_ready_matches(uuid) from public, anon;
grant execute on function public.organizer_start_ready_matches(uuid) to authenticated;

-- the organizer (or owner) picks the referee of ONE match that has not started (p_referee null = clear)
create or replace function public.organizer_set_match_referee(p_match uuid, p_referee uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype; t public.tournaments%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into m from public.matches where id = p_match;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  select * into t from public.tournaments where id = m.tournament_id;
  if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  if m.status not in ('pending', 'ready', 'scheduled') then raise exception 'match not editable' using errcode = 'P0001'; end if;
  if p_referee is not null then
    if p_referee is distinct from t.created_by and not exists (
         select 1 from public.tournament_moderators x where x.tournament_id = t.id and x.user_id = p_referee) then
      raise exception 'not a referee' using errcode = 'P0001';
    end if;
    if t.run_mode = 'parallel' and exists (
         select 1 from public.matches o
          where o.tournament_id = m.tournament_id and o.id <> m.id and o.round = m.round and not o.is_bye
            and o.referee_id = p_referee and o.status in ('pending', 'ready', 'scheduled', 'live')) then
      raise exception 'referee busy' using errcode = 'P0001';
    end if;
  end if;
  update public.matches set referee_id = p_referee where id = p_match;
  if p_referee is not null and p_referee <> v_uid then
    insert into public.notifications (user_id, kind, sender, title, body, archived)
    values (p_referee, 'info', 'Koobkit', 'Waxaa laguu magacaabay referee',
            t.name || ': wareeg ' || m.round || ', kulan ' || m.match_index || '. Fur tartanka si aad u aragto.', false);
  end if;
  perform public.log_audit('organizer_set_match_referee', 'matches', p_match::text,
                           jsonb_build_object('referee', p_referee));
end $$;
revoke all on function public.organizer_set_match_referee(uuid, uuid) from public, anon;
grant execute on function public.organizer_set_match_referee(uuid, uuid) to authenticated;
