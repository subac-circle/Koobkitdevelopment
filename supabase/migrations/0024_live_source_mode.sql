-- gerony - 0024_live_source_mode.sql  (phase 5o)
-- Live source mode, derived from tournaments.game (no existing row changes):
--   game = 'sport'                                  -> physical_sport_camera (camera of the real field)
--   efootball / fcmobile / pubg / freefire          -> esports_screen_share  (unchanged)
-- Physical sport: camera right = staff (owner/referee), the assigned camera person (matches.camera_user_id),
--   or - while nobody is assigned - the COACH (sport_teams.owner_id) of one of the two teams.
-- A coach / the referee / the owner can assign (or clear) the camera person by username.
-- Esports right is unchanged (staff or a player of the match).
--
-- NOTE (production reality, checked 2026-10-24): the DB already has `matches.camera_user_id` and `set_match_camera()`
-- from an older migration line ('0022_match_camera'). That migration ALSO overwrote set_match_sharing() with a
-- simple version, so the per-player sharing of '0021_sharing_per_player' (table match_sharers + referee notice when
-- a player stops) is currently NOT active. This migration puts that per-player logic back and adds the camera rules.
-- Rollback: supabase/rollback/0024_live_source_mode.down.sql

-- (the column already exists in production, referencing profiles; `if not exists` keeps it as it is)
alter table public.matches
    add column if not exists camera_user_id uuid references public.profiles (id) on delete set null;
create index if not exists matches_camera_user_idx on public.matches (camera_user_id)
    where camera_user_id is not null;

create or replace function public.live_mode_of(p_game text) returns text
language sql immutable set search_path = '' as $$
    select case when p_game = 'sport' then 'physical_sport_camera' else 'esports_screen_share' end;
$$;
revoke all on function public.live_mode_of(text) from public, anon;
grant execute on function public.live_mode_of(text) to authenticated;

-- Is this user the coach (sport_teams.owner_id) of one of the two teams of the match?
create or replace function public._is_match_coach(p_match uuid, p_user uuid) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists (
        select 1
          from public.matches m
          join public.tournament_participants tp on tp.id in (m.home_participant_id, m.away_participant_id)
          join public.sport_teams st on st.id = tp.team_id
         where m.id = p_match and st.owner_id = p_user);
$$;
revoke all on function public._is_match_coach(uuid, uuid) from public, anon, authenticated;

-- Owner / the match's referee / a coach of the match names the camera person by username (empty = clear).
create or replace function public.assign_match_camera(p_match uuid, p_username text) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    m public.matches%rowtype; v_game text; v_target uuid; v_tname text; v_uname text;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not (public.is_staff() or public._is_match_coach(p_match, v_uid)) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select t.game, t.name into v_game, v_tname from public.tournaments t where t.id = m.tournament_id;
    if v_game is distinct from 'sport' then
        raise exception 'camera is only for physical sports' using errcode = 'P0001'; end if;
    if m.status not in ('ready','scheduled','live') then
        raise exception 'match not open' using errcode = 'P0001'; end if;

    v_uname := lower(btrim(coalesce(p_username, '')));
    if v_uname = '' then
        update public.matches set camera_user_id = null where id = p_match;
        perform public.log_audit('assign_match_camera', 'matches', p_match::text, jsonb_build_object('camera_user', null));
        return;
    end if;
    select p.id into v_target from public.profiles p where p.username = v_uname;
    if v_target is null then raise exception 'user not found' using errcode = 'P0002'; end if;

    update public.matches set camera_user_id = v_target where id = p_match;
    perform public.log_audit('assign_match_camera', 'matches', p_match::text, jsonb_build_object('camera_user', v_target));
    if v_target <> v_uid then
        insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
        values (v_target, 'match_live', 'System', 'Kaamarad ayaa laguu qoondeeyay',
                coalesce(v_tname, '') || ': adigaa duubaya kaamaradda ciyaarta. Fur Live marka ciyaartu bilaabato.',
                p_match, m.tournament_id);
    end if;
end; $$;
revoke all on function public.assign_match_camera(uuid, text) from public, anon;
grant execute on function public.assign_match_camera(uuid, text) to authenticated;

-- set_match_sharing: identical to 0021 except the right check (see comment above).
create or replace function public.set_match_sharing(p_match uuid, p_sharing boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare
    m public.matches%rowtype;
    v_uid uuid := (select auth.uid());
    v_was boolean; v_name text; v_tname text; v_body text; v_game text; v_ok boolean;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    select t.game into v_game from public.tournaments t where t.id = m.tournament_id;
    if v_game = 'sport' then
        -- physical sport: staff, the assigned camera person, or (while nobody is assigned) a coach of the match.
        v_ok := public.is_staff() or m.camera_user_id = v_uid
                or (m.camera_user_id is null and public._is_match_coach(p_match, v_uid));
    else
        v_ok := public.is_staff() or exists (select 1 from public.my_matches mm where mm.id = p_match);
    end if;
    if not coalesce(v_ok, false) then
        raise exception 'forbidden' using errcode = '42501'; end if;

    v_was := exists (select 1 from public.match_sharers where match_id = p_match and user_id = v_uid);
    if p_sharing then
        insert into public.match_sharers (match_id, user_id) values (p_match, v_uid) on conflict do nothing;
    else
        delete from public.match_sharers where match_id = p_match and user_id = v_uid;
    end if;
    update public.matches set sharing = exists (select 1 from public.match_sharers where match_id = p_match)
     where id = p_match;

    if v_was and not p_sharing and m.referee_id is not null and m.referee_id <> v_uid then
        select coalesce(username, display_name, 'Ciyaartoy') into v_name from public.profiles where id = v_uid;
        select name into v_tname from public.tournaments where id = m.tournament_id;
        v_body := coalesce(v_tname, '') || ': ' || v_name || ' wuu joojiyay wadaagista shaashadda.';
        if not exists (select 1 from public.notifications
                        where user_id = m.referee_id and match_id = p_match
                          and title = 'Wadaagista way joogsatay' and body = v_body
                          and created_at > now() - interval '60 seconds') then
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (m.referee_id, 'match_live', 'System', 'Wadaagista way joogsatay', v_body, p_match, m.tournament_id);
        end if;
    end if;
end; $$;
revoke all on function public.set_match_sharing(uuid, boolean) from public, anon;
grant execute on function public.set_match_sharing(uuid, boolean) to authenticated;

-- What does the app show for this match, and may THIS caller publish / assign?
create or replace function public.match_live_info(p_match uuid)
returns table (game text, live_mode text, match_status text, can_broadcast boolean,
               can_assign boolean, camera_username text)
language plpgsql stable security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    m public.matches%rowtype; g text; b boolean; a boolean;
begin
    if v_uid is null then return; end if;
    select * into m from public.matches where id = p_match;
    if not found then return; end if;
    select t.game into g from public.tournaments t where t.id = m.tournament_id;
    if g = 'sport' then
        a := public.is_staff() or public._is_match_coach(p_match, v_uid);
        b := public.is_staff() or m.camera_user_id = v_uid
             or (m.camera_user_id is null and public._is_match_coach(p_match, v_uid));
    else
        a := false;
        b := public.is_staff() or exists (select 1 from public.my_matches mm where mm.id = m.id);
    end if;
    return query select g, public.live_mode_of(g), m.status::text, coalesce(b, false), coalesce(a, false),
        case when coalesce(a, false) or coalesce(b, false)
             then (select p.username from public.profiles p where p.id = m.camera_user_id) end;
end; $$;
revoke all on function public.match_live_info(uuid) from public, anon;
grant execute on function public.match_live_info(uuid) to authenticated;

-- Live tab view: same rows as before + live_mode (new column LAST).
create or replace view public.live_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.started_at,
       he.name as home_name, ae.name as away_name,
       public.live_mode_of(t.game) as live_mode
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.status = 'live' and m.sharing and m.is_bye = false;
alter view public.live_matches set (security_invoker = true);
revoke all on public.live_matches from anon, authenticated;
grant select on public.live_matches to authenticated;
