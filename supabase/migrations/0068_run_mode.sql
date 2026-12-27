-- 0068_run_mode (Koobkit 1.2.0, phase 1): how the matches of a tournament go live.
--   'parallel'   = every ready match starts together (A vs B and C vs D at once): ONE REFEREE PER MATCH is needed.
--   'sequential' = one match at a time (A vs B, then C vs D when it finished): ONE REFEREE is enough.
-- Existing tournaments keep the old behaviour (parallel). The organizer chooses in the tournament form.
alter table public.tournaments add column if not exists run_mode text not null default 'parallel';
alter table public.tournaments drop constraint if exists tournaments_run_mode_chk;
alter table public.tournaments add constraint tournaments_run_mode_chk check (run_mode in ('sequential', 'parallel'));

create or replace view public.tournaments_overview with (security_invoker = true) as
 SELECT id, game, name, description, format, status, starts_at, max_participants, created_at,
    (( SELECT count(*) AS count FROM tournament_participants tp WHERE tp.tournament_id = t.id))::integer AS participant_count,
    (EXISTS ( SELECT 1 FROM tournament_participants tp
             LEFT JOIN sport_teams st ON st.id = tp.team_id
          WHERE tp.tournament_id = t.id AND (tp.user_id = (( SELECT auth.uid() AS uid)) OR st.owner_id = (( SELECT auth.uid() AS uid))))) AS joined_by_me,
    platform, match_format, region, rules, entry_type, entry_fee_cents, currency, prize_text, sponsor_name, sponsor_details,
    created_by AS organizer_id, organizer_is_referee, visibility, requires_approval,
    ( SELECT r.status FROM tournament_join_requests r
          WHERE r.tournament_id = t.id AND r.user_id = (( SELECT auth.uid() AS uid))) AS my_request_status,
        CASE
            WHEN created_by = (( SELECT auth.uid() AS uid)) THEN ( SELECT count(*) AS count FROM tournament_join_requests r
              WHERE r.tournament_id = t.id AND r.status = 'pending'::text)
            ELSE 0::bigint
        END::integer AS pending_requests,
    rr_legs, registration_closed,
    ( SELECT p.display_name FROM public_profiles p WHERE p.id = t.created_by) AS organizer_name,
    ( SELECT p.username FROM public_profiles p WHERE p.id = t.created_by) AS organizer_username,
    loser_refund_bp, prize_kind, prize_value, max_viewers, run_mode
   FROM tournaments t
  WHERE (status <> 'draft'::text OR is_owner()) AND NOT (EXISTS ( SELECT 1 FROM tournament_hidden h
          WHERE h.tournament_id = t.id AND h.user_id = (( SELECT auth.uid() AS uid))));

create or replace function public.set_tournament_run_mode(p_id uuid, p_mode text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.tournaments where id = p_id;
  if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
  if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  if t.status in ('finished', 'cancelled') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
  if p_mode not in ('sequential', 'parallel') then raise exception 'invalid run mode' using errcode = 'P0001'; end if;
  update public.tournaments set run_mode = p_mode where id = p_id;
  perform public.log_audit('set_tournament_run_mode', 'tournaments', p_id::text, jsonb_build_object('mode', p_mode));
end $$;
revoke all on function public.set_tournament_run_mode(uuid, text) from public, anon;
grant execute on function public.set_tournament_run_mode(uuid, text) to authenticated;

-- start the tournament: parallel = every ready match goes live; sequential = only the FIRST ready match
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
    update public.matches m
       set status = 'live', started_at = now(), scheduled_at = coalesce(m.scheduled_at, now()),
           referee_id = coalesce(m.referee_id, (select auth.uid()))
     where m.tournament_id = p_tournament and m.status = 'ready' and not m.is_bye
       and m.home_participant_id is not null and m.away_participant_id is not null
       and (t.run_mode = 'parallel' or m.id = (
             select m2.id from public.matches m2
              where m2.tournament_id = p_tournament and m2.status = 'ready' and not m2.is_bye
                and m2.home_participant_id is not null and m2.away_participant_id is not null
              order by m2.round, m2.match_index limit 1));
    get diagnostics v_started = row_count;
    perform set_config('app.quick_start', 'off', true);

    perform public.log_audit('organizer_start_tournament', 'tournaments', p_tournament::text,
        jsonb_build_object('players', n, 'live', v_started, 'format', t.format, 'run_mode', t.run_mode));
    return v_started;
end $f$;

-- start the ready matches: parallel = all; sequential = the next one, only when no match of the tournament is live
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
    update public.matches m
       set status = 'live', started_at = now(), scheduled_at = coalesce(m.scheduled_at, now()),
           referee_id = coalesce(m.referee_id, (select auth.uid()))
     where m.tournament_id = p_tournament and m.status in ('ready', 'scheduled') and not m.is_bye
       and m.home_participant_id is not null and m.away_participant_id is not null
       and (t.run_mode = 'parallel' or m.id = (
             select m2.id from public.matches m2
              where m2.tournament_id = p_tournament and m2.status in ('ready', 'scheduled') and not m2.is_bye
                and m2.home_participant_id is not null and m2.away_participant_id is not null
              order by m2.round, m2.match_index limit 1));
    get diagnostics v = row_count;
    perform public.log_audit('organizer_start_ready_matches', 'tournaments', p_tournament::text,
        jsonb_build_object('live', v, 'run_mode', t.run_mode));
    return v;
end $f$;
revoke all on function public.organizer_start_ready_matches(uuid) from public, anon;
grant execute on function public.organizer_start_ready_matches(uuid) to authenticated;
