-- 0050 Z1b: organizers who are their own referee can run their tournament (start, LIVE, results),
-- and a tournament of N players starts all round-1 matches at once.

create or replace function public._can_run_match(p_match uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select public.can_run_tournament((select m.tournament_id from public.matches m where m.id = p_match));
$$;
revoke all on function public._can_run_match(uuid) from public, anon;
grant execute on function public._can_run_match(uuid) to authenticated;

create or replace function public.add_match_goal(p_match uuid, p_side text, p_delta integer default 1)
returns table(home integer, away integer) language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype;
begin
    if (select auth.uid()) is null or not public._can_run_match(p_match) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if p_side not in ('home', 'away') or p_delta not in (1, -1) then
        raise exception 'bad argument' using errcode = 'P0001'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_side = 'home' then
        update public.matches set home_score = greatest(0, coalesce(home_score, 0) + p_delta) where id = p_match;
    else
        update public.matches set away_score = greatest(0, coalesce(away_score, 0) + p_delta) where id = p_match;
    end if;
    return query select coalesce(x.home_score, 0), coalesce(x.away_score, 0) from public.matches x where x.id = p_match;
end $f$;

create or replace function public.finish_match_by_goals(p_match uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype; h int; a int; w uuid;
begin
    if (select auth.uid()) is null or not public._can_run_match(p_match) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    h := coalesce(m.home_score, 0); a := coalesce(m.away_score, 0);
    if h = a then raise exception 'tie' using errcode = 'P0001'; end if;
    w := case when h > a then m.home_participant_id else m.away_participant_id end;
    perform public.publish_result(p_match, w, h, a);
    perform public.log_audit('finish_match_by_goals', 'matches', p_match::text,
        jsonb_build_object('winner', w, 'home', h, 'away', a));
end $f$;

create or replace function public.forfeit_match(p_match uuid, p_loser uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype; h int; a int; w uuid;
begin
    if (select auth.uid()) is null or not public._can_run_match(p_match) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_loser is distinct from m.home_participant_id and p_loser is distinct from m.away_participant_id then
        raise exception 'loser must be a participant' using errcode = 'P0001'; end if;
    h := coalesce(m.home_score, 0); a := coalesce(m.away_score, 0);
    if p_loser = m.home_participant_id then
        w := m.away_participant_id; if a <= h then a := h + 1; end if;
    else
        w := m.home_participant_id; if h <= a then h := a + 1; end if;
    end if;
    perform public.publish_result(p_match, w, h, a);
    perform public.log_audit('forfeit_match', 'matches', p_match::text,
        jsonb_build_object('loser', p_loser, 'winner', w, 'home', h, 'away', a));
end $f$;

create or replace function public.publish_result(p_match uuid, p_winner uuid, p_home_score integer default null, p_away_score integer default null)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not public.can_run_tournament(m.tournament_id) then raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_winner is distinct from m.home_participant_id and p_winner is distinct from m.away_participant_id then
        raise exception 'winner must be a participant' using errcode = 'P0001'; end if;
    if coalesce(p_home_score, 0) < 0 or coalesce(p_away_score, 0) < 0 then
        raise exception 'invalid score' using errcode = 'P0001'; end if;
    update public.matches
       set winner_participant_id = p_winner, home_score = p_home_score, away_score = p_away_score,
           status = 'finished', finished_at = now()
     where id = p_match;
    perform public._advance_winner(p_match);
    perform public.log_audit('publish_result', 'matches', p_match::text,
        jsonb_build_object('winner', p_winner, 'home', p_home_score, 'away', p_away_score));
end $f$;

create or replace function public.set_match_camera(p_match uuid, p_user uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype; v_game text;
begin
    if (select auth.uid()) is null or not public._can_run_match(p_match) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status in ('finished', 'cancelled') then raise exception 'match closed' using errcode = 'P0001'; end if;
    select t.game into v_game from public.tournaments t where t.id = m.tournament_id;
    if v_game is distinct from 'sport' then
        raise exception 'camera only for sport matches' using errcode = 'P0001'; end if;
    if p_user is not null and not exists (select 1 from public.profiles where id = p_user) then
        raise exception 'user not found' using errcode = 'P0002'; end if;
    update public.matches set camera_user_id = p_user where id = p_match;
end $f$;

create or replace function public.start_match(p_match uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not public.can_run_tournament(m.tournament_id) then raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status <> 'scheduled' then raise exception 'match not scheduled' using errcode = 'P0001'; end if;
    update public.matches set status = 'live', started_at = now() where id = p_match;
    perform public.log_audit('start_match', 'matches', p_match::text);
end $f$;

create or replace function public.start_match_now(p_match uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not public.can_run_tournament(m.tournament_id) then raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status not in ('ready', 'scheduled') then raise exception 'match not ready' using errcode = 'P0001'; end if;
    if m.is_bye or m.home_participant_id is null or m.away_participant_id is null then
        raise exception 'both players required' using errcode = 'P0001'; end if;
    update public.matches
       set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, (select auth.uid()))
     where id = p_match;
    perform public.log_audit('start_match_now', 'matches', p_match::text);
end $f$;

create or replace function public.generate_knockout_bracket(p_tournament uuid)
returns void language plpgsql security definer set search_path to '' as $f$
begin
    if not public.can_run_tournament(p_tournament) then raise exception 'forbidden' using errcode = '42501'; end if;
    perform public._generate_bracket(p_tournament);
    perform public.log_audit('generate_bracket', 'tournaments', p_tournament::text);
end $f$;

create or replace function public.block_tournament_participant(p_participant uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    tp public.tournament_participants%rowtype; t public.tournaments%rowtype; v_user uuid;
begin
    select * into tp from public.tournament_participants where id = p_participant for update;
    if not found then raise exception 'participant not found' using errcode = 'P0002'; end if;
    if not public.can_run_tournament(tp.tournament_id) then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = tp.tournament_id;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    v_user := coalesce(tp.user_id, (select owner_id from public.sport_teams where id = tp.team_id));
    delete from public.tournament_participants where id = p_participant;
    if v_user is not null then
        insert into public.tournament_blocks (tournament_id, user_id, blocked_by)
        values (t.id, v_user, v_uid) on conflict do nothing;
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (v_user, 'tournament_blocked', 'System', 'Waa lagaa xannibay', t.name || ' waa lagaa xannibay.', t.id);
    end if;
    perform public.log_audit('block_tournament_participant', 'tournaments', t.id::text,
        jsonb_build_object('participant', p_participant, 'user', v_user));
end $f$;

-- live helpers: replace is_staff() by the per-match check
create or replace function public.get_match_room(p_match uuid)
returns table(host_user_id uuid, host_name text, room_code text, updated_at timestamptz, i_am_host boolean)
language sql stable security definer set search_path to '' as $f$
    select r.host_user_id, coalesce(p.username, p.display_name, 'Ciyaartoy'), r.room_code, r.updated_at,
           r.host_user_id = (select auth.uid())
      from public.match_rooms r left join public.profiles p on p.id = r.host_user_id
     where r.match_id = p_match
       and (public._can_run_match(p_match)
            or exists (select 1 from public._match_users(p_match) mu where mu.user_id = (select auth.uid())));
$f$;

create or replace function public.match_live_info(p_match uuid)
returns table(game text, live_mode text, match_status text, can_broadcast boolean, can_assign boolean, camera_username text)
language plpgsql stable security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    m public.matches%rowtype; g text; b boolean; a boolean; v_run boolean;
begin
    if v_uid is null then return; end if;
    select * into m from public.matches where id = p_match;
    if not found then return; end if;
    v_run := public.can_run_tournament(m.tournament_id);
    select t.game into g from public.tournaments t where t.id = m.tournament_id;
    if g = 'sport' then
        a := v_run or public._is_match_coach(p_match, v_uid);
        b := v_run or m.camera_user_id = v_uid
             or (m.camera_user_id is null and public._is_match_coach(p_match, v_uid));
    else
        a := false;
        b := v_run or exists (select 1 from public.my_matches mm where mm.id = m.id);
    end if;
    return query select g, public.live_mode_of(g), m.status::text, coalesce(b, false), coalesce(a, false),
        case when coalesce(a, false) or coalesce(b, false)
             then (select p.username from public.profiles p where p.id = m.camera_user_id) end;
end; $f$;

create or replace function public.set_match_sharing(p_match uuid, p_sharing boolean)
returns void language plpgsql security definer set search_path to '' as $f$
declare
    m public.matches%rowtype;
    v_uid uuid := (select auth.uid());
    v_was boolean; v_name text; v_tname text; v_body text; v_game text; v_ok boolean; v_run boolean;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    v_run := public.can_run_tournament(m.tournament_id);
    select t.game into v_game from public.tournaments t where t.id = m.tournament_id;
    if v_game = 'sport' then
        v_ok := v_run or m.camera_user_id = v_uid
                or (m.camera_user_id is null and public._is_match_coach(p_match, v_uid));
    else
        v_ok := v_run or exists (select 1 from public.my_matches mm where mm.id = p_match);
    end if;
    if not coalesce(v_ok, false) then raise exception 'forbidden' using errcode = '42501'; end if;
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
end; $f$;

-- Start the whole bracket: every round-1 match with two players goes LIVE at once.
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
    perform public._generate_bracket(p_tournament);
    update public.matches
       set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, (select auth.uid()))
     where tournament_id = p_tournament and status = 'ready' and not is_bye
       and home_participant_id is not null and away_participant_id is not null;
    get diagnostics v_started = row_count;
    perform set_config('app.quick_start', 'off', true);

    perform public.log_audit('organizer_start_tournament', 'tournaments', p_tournament::text,
        jsonb_build_object('players', n, 'live', v_started));
    return v_started;
end $f$;
revoke all on function public.organizer_start_tournament(uuid) from public, anon;
grant execute on function public.organizer_start_tournament(uuid) to authenticated;
