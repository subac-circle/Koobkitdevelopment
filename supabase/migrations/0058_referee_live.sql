-- Z8b: referee live UX + organizer with his OWN LiveKit picks his referees by username.

-- true when the organizer of the tournament saved his own LiveKit project
create or replace function public._tournament_uses_own_livekit(p_tournament uuid)
returns boolean language sql stable security definer set search_path = '' as $f$
    select exists (select 1 from public.tournaments t join public.user_livekit l on l.user_id = t.created_by
                    where t.id = p_tournament);
$f$;
revoke all on function public._tournament_uses_own_livekit(uuid) from public, anon;
grant execute on function public._tournament_uses_own_livekit(uuid) to authenticated, service_role;

-- Gerony referees (staff) do NOT run a tournament that lives on its organizer's own LiveKit:
-- there only the organizer (if he is referee) and the moderators he chose by username run matches. The owner always can.
create or replace function public.can_run_tournament(p_tournament uuid)
returns boolean language sql stable security definer set search_path to '' as $f$
    select public.is_owner()
        or (public.is_staff() and not public._tournament_uses_own_livekit(p_tournament))
        or exists (
            select 1 from public.tournaments t
             where t.id = p_tournament and t.created_by = (select auth.uid()) and t.organizer_is_referee
        ) or exists (
            select 1 from public.tournament_moderators m
             where m.tournament_id = p_tournament and m.user_id = (select auth.uid())
        );
$f$;

-- moderators (= the referees the organizer chose): by @username first, then email, then exact display name
create or replace function public.organizer_add_moderator(p_tournament uuid, p_query text)
returns text language plpgsql security definer set search_path = '' as $f$
declare
    v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
    q text := lower(btrim(coalesce(p_query, ''))); n int; v_user uuid; v_name text;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into t from public.tournaments where id = p_tournament;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if t.status not in ('open', 'ongoing') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    q := regexp_replace(q, '^@', '');
    if char_length(q) < 2 then raise exception 'user not found' using errcode = 'P0001'; end if;

    select id, coalesce(nullif(display_name, ''), username) into v_user, v_name
      from public.profiles where lower(username) = q;
    if v_user is null then
        select count(*) into n from public.profiles where lower(email) = q;
        if n = 1 then
            select id, display_name into v_user, v_name from public.profiles where lower(email) = q;
        else
            select count(*) into n from public.profiles where lower(display_name) = q;
            if n = 0 then raise exception 'user not found' using errcode = 'P0001'; end if;
            if n > 1 then raise exception 'several users match' using errcode = 'P0001'; end if;
            select id, display_name into v_user, v_name from public.profiles where lower(display_name) = q;
        end if;
    end if;
    if v_user = t.created_by then raise exception 'cannot add yourself' using errcode = 'P0001'; end if;
    if (select count(*) from public.tournament_moderators where tournament_id = p_tournament) >= 5
       and not exists (select 1 from public.tournament_moderators where tournament_id = p_tournament and user_id = v_user) then
        raise exception 'too many moderators' using errcode = 'P0001'; end if;
    insert into public.tournament_moderators (tournament_id, user_id, added_by)
    values (p_tournament, v_user, v_uid) on conflict do nothing;
    perform public.log_audit('organizer_add_moderator', 'tournaments', p_tournament::text,
        jsonb_build_object('user', v_user));
    return coalesce(v_name, '?');
end $f$;

create or replace function public.organizer_moderators(p_tournament uuid)
returns table(user_id uuid, name text) language plpgsql stable security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid()); v_by uuid;
begin
    select created_by into v_by from public.tournaments where id = p_tournament;
    if v_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    return query
        select m.user_id, coalesce(nullif(p.display_name, ''), p.email, '?') || coalesce(' @' || p.username, '')
          from public.tournament_moderators m join public.profiles p on p.id = m.user_id
         where m.tournament_id = p_tournament order by m.created_at;
end $f$;

-- Live tab: also tells me if I referee this match and which side I play (for the goal messages).
-- A referee / moderator sees the LIVE match even before anybody shares.
create or replace view public.live_matches as
 SELECT m.id, m.tournament_id, t.name AS tournament_name, t.game, m.round, m.started_at,
    he.name AS home_name, ae.name AS away_name, live_mode_of(t.game) AS live_mode,
    m.home_score, m.away_score, m.sharing,
    he.photo_url AS home_photo, ae.photo_url AS away_photo,
    (m.referee_id = (SELECT auth.uid())
       OR (t.created_by = (SELECT auth.uid()) AND t.organizer_is_referee)
       OR EXISTS (SELECT 1 FROM tournament_moderators tm WHERE tm.tournament_id = t.id AND tm.user_id = (SELECT auth.uid()))
    ) AS i_am_referee,
    (CASE
       WHEN EXISTS (SELECT 1 FROM tournament_participants tp LEFT JOIN sport_teams st ON st.id = tp.team_id
                     WHERE tp.id = m.home_participant_id AND (tp.user_id = (SELECT auth.uid()) OR st.owner_id = (SELECT auth.uid()))) THEN 'home'
       WHEN EXISTS (SELECT 1 FROM tournament_participants tp LEFT JOIN sport_teams st ON st.id = tp.team_id
                     WHERE tp.id = m.away_participant_id AND (tp.user_id = (SELECT auth.uid()) OR st.owner_id = (SELECT auth.uid()))) THEN 'away'
       ELSE NULL END) AS my_side
   FROM matches m
     JOIN tournaments t ON t.id = m.tournament_id
     LEFT JOIN tournament_entries he ON he.id = m.home_participant_id
     LEFT JOIN tournament_entries ae ON ae.id = m.away_participant_id
  WHERE m.status = 'live'::text AND m.is_bye = false
    AND (m.sharing OR is_staff() OR public.can_run_tournament(t.id)
         OR (EXISTS (SELECT 1 FROM my_matches mm WHERE mm.id = m.id)));
alter view public.live_matches set (security_invoker = true);
