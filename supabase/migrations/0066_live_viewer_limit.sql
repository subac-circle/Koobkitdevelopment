-- 0066_live_viewer_limit (Koobkit v0.73.0): the organizer limits how many people may WATCH a match live.
-- tournaments.max_viewers: NULL = unlimited (default), else 2..100000. Referees and the two players never count.
-- When the live is FULL a new viewer gets "live-kan wuu buuxaa"; a viewer who already got in may reconnect.
alter table public.tournaments add column if not exists max_viewers integer;
alter table public.tournaments drop constraint if exists tournaments_max_viewers_chk;
alter table public.tournaments add constraint tournaments_max_viewers_chk check (max_viewers is null or max_viewers between 2 and 100000);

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
    loser_refund_bp, prize_kind, prize_value, max_viewers
   FROM tournaments t
  WHERE (status <> 'draft'::text OR is_owner()) AND NOT (EXISTS ( SELECT 1 FROM tournament_hidden h
          WHERE h.tournament_id = t.id AND h.user_id = (( SELECT auth.uid() AS uid))));

-- the organizer (or the owner) sets / clears the viewer limit of ONE tournament (p_max NULL = unlimited); allowed any time before it finishes
create or replace function public.set_tournament_max_viewers(p_id uuid, p_max integer) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.tournaments where id = p_id;
  if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
  if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  if t.status in ('finished', 'cancelled') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
  if p_max is not null and p_max not between 2 and 100000 then raise exception 'invalid viewers' using errcode = 'P0001'; end if;
  update public.tournaments set max_viewers = p_max where id = p_id;
  perform public.log_audit('set_tournament_max_viewers', 'tournaments', p_id::text);
end $$;
revoke all on function public.set_tournament_max_viewers(uuid, integer) from public, anon;
grant execute on function public.set_tournament_max_viewers(uuid, integer) to authenticated;

-- livekit-token (viewers only): atomically check the match's viewer limit and log the token.
-- Returns false when the live is FULL. A viewer who already got in (token in the last 2 h) may come back.
-- A viewer keeps his place for the token's life (2 h); referees and players never use this function.
create or replace function public.lk_log_viewer(p_match uuid, p_source text, p_user uuid) returns boolean
language plpgsql security definer set search_path = '' as $$
declare v_max integer; v_n integer;
begin
  select t.max_viewers into v_max from public.matches m join public.tournaments t on t.id = m.tournament_id where m.id = p_match;
  perform pg_advisory_xact_lock(hashtextextended('lkv:' || p_match::text, 0));
  if v_max is not null and not exists (
       select 1 from public.livekit_usage u
        where u.match_id = p_match and u.user_id = p_user and u.role = 'viewer' and u.issued_at > now() - interval '2 hours') then
    select count(distinct u.user_id) into v_n from public.livekit_usage u
     where u.match_id = p_match and u.role = 'viewer' and u.issued_at > now() - interval '2 hours';
    if v_n >= v_max then return false; end if;
  end if;
  perform public.lk_log_usage(p_match, p_source, p_user, 'viewer');
  return true;
end $$;
revoke all on function public.lk_log_viewer(uuid, text, uuid) from public, anon, authenticated;
grant execute on function public.lk_log_viewer(uuid, text, uuid) to service_role;
