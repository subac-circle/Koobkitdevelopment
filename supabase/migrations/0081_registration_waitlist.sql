-- 0081 Registration: waitlist (full tournaments) + approval toggle at creation.
-- A waitlisted player is a row of tournament_join_requests with status 'waitlisted'
-- (so the existing views / my_request_status already carry it to the app).

alter table public.tournament_join_requests drop constraint if exists tournament_join_requests_status_check;
alter table public.tournament_join_requests add constraint tournament_join_requests_status_check
  check (status = any (array['pending', 'accepted', 'rejected', 'waitlisted']));

-- _check_join: optional "the tournament may be full" (used when joining the waitlist)
drop function if exists public._check_join(uuid, uuid, uuid);
create or replace function public._check_join(p_uid uuid, p_tournament uuid, p_team uuid, p_allow_full boolean default false) returns void
language plpgsql security definer set search_path = '' as $$
declare v_t public.tournaments%rowtype; v_count int;
begin
    select * into v_t from public.tournaments where id = p_tournament and deleted_at is null;
    if not found or v_t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if exists (select 1 from public.tournament_blocks b where b.tournament_id = p_tournament and b.user_id = p_uid) then
        raise exception 'blocked' using errcode = '42501'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_tournament;
    if not p_allow_full and v_t.max_participants is not null and v_count >= v_t.max_participants then
        raise exception 'tournament is full' using errcode = 'P0001'; end if;
    if v_t.game = 'sport' then
        if p_team is null then raise exception 'team required' using errcode = 'P0001'; end if;
        if not exists (select 1 from public.sport_teams where id = p_team and owner_id = p_uid) then
            raise exception 'not your team' using errcode = '42501'; end if;
        if exists (select 1 from public.tournament_participants tp
                     join public.sport_teams st on st.id = tp.team_id
                    where tp.tournament_id = p_tournament and st.owner_id = p_uid) then
            raise exception 'already joined' using errcode = 'P0001'; end if;
    else
        if not exists (select 1 from public.game_accounts where user_id = p_uid and game = v_t.game) then
            raise exception 'game account required' using errcode = 'P0001'; end if;
        if exists (select 1 from public.tournament_participants where tournament_id = p_tournament and user_id = p_uid) then
            raise exception 'already joined' using errcode = 'P0001'; end if;
    end if;
end $$;
revoke all on function public._check_join(uuid, uuid, uuid, boolean) from public, anon, authenticated;

-- a waitlist promotion is allowed even when the organizer closed new registrations
create or replace function public._block_closed_registration() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    if coalesce(current_setting('app.waitlist_promote', true), '') <> 'on'
       and exists (select 1 from public.tournaments where id = new.tournament_id and registration_closed) then
        raise exception 'registration closed' using errcode = 'P0001';
    end if;
    return new;
end $$;

-- fills free places from the waitlist, first come first served
create or replace function public._promote_waitlist(p_tournament uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tournaments%rowtype; r public.tournament_join_requests%rowtype; v_count int;
begin
    select * into t from public.tournaments where id = p_tournament and status = 'open' and deleted_at is null;
    if not found then return; end if;
    perform set_config('app.waitlist_promote', 'on', true);
    loop
        select count(*) into v_count from public.tournament_participants where tournament_id = p_tournament;
        exit when t.max_participants is not null and v_count >= t.max_participants;
        select * into r from public.tournament_join_requests
         where tournament_id = p_tournament and status = 'waitlisted'
         order by created_at limit 1 for update skip locked;
        exit when not found;
        begin
            perform public._do_join(r.user_id, p_tournament, r.team_id);
            update public.tournament_join_requests set status = 'accepted', responded_at = now() where id = r.id;
            insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
            values (r.user_id, 'tournament_request_accepted', 'System', 'Goob ayaa banaanaatay',
                    'Waxaad ka gashay liiska sugitaanka: ' || t.name || '. Hadda waad ku jirtaa tartanka.', t.id);
        exception when others then
            update public.tournament_join_requests set status = 'rejected', responded_at = now() where id = r.id;
        end;
    end loop;
    perform set_config('app.waitlist_promote', 'off', true);
end $$;
revoke all on function public._promote_waitlist(uuid) from public, anon, authenticated;

create or replace function public._tg_promote_waitlist() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    if tg_op = 'DELETE' then perform public._promote_waitlist(old.tournament_id);
    else perform public._promote_waitlist(new.id); end if;
    return null;
end $$;
revoke all on function public._tg_promote_waitlist() from public, anon, authenticated;

drop trigger if exists tp_promote_waitlist on public.tournament_participants;
create trigger tp_promote_waitlist after delete on public.tournament_participants
    for each row execute function public._tg_promote_waitlist();
drop trigger if exists t_promote_waitlist on public.tournaments;
create trigger t_promote_waitlist after update of max_participants on public.tournaments
    for each row when (new.max_participants is distinct from old.max_participants)
    execute function public._tg_promote_waitlist();

create or replace function public.join_tournament(p_tournament uuid, p_team uuid default null) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_t public.tournaments%rowtype; v_name text; v_req uuid; v_status text; v_count int; v_full boolean;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into v_t from public.tournaments where id = p_tournament and deleted_at is null;
    if not found or v_t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if v_t.visibility = 'private' and v_t.created_by is distinct from v_uid and not public.is_staff() then
        raise exception 'private tournament' using errcode = '42501'; end if;

    -- the organizer joins directly (a full tournament stays an error for him)
    if v_t.created_by is not distinct from v_uid then
        perform public._do_join(v_uid, p_tournament, p_team);
        return;
    end if;

    select count(*) into v_count from public.tournament_participants where tournament_id = p_tournament;
    v_full := v_t.max_participants is not null and v_count >= v_t.max_participants;
    select status into v_status from public.tournament_join_requests where tournament_id = p_tournament and user_id = v_uid;
    if v_status = 'pending' then raise exception 'request pending' using errcode = 'P0001'; end if;
    if v_status = 'waitlisted' then raise exception 'already waitlisted' using errcode = 'P0001'; end if;

    if v_full then
        -- full: join the waitlist (max 50)
        perform public._check_join(v_uid, p_tournament, p_team, true);
        if v_t.registration_closed then raise exception 'registration closed' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournament_join_requests where tournament_id = p_tournament and status = 'waitlisted') >= 50 then
            raise exception 'waitlist full' using errcode = 'P0001'; end if;
        insert into public.tournament_join_requests (tournament_id, user_id, team_id, status)
        values (p_tournament, v_uid, p_team, 'waitlisted')
        on conflict (tournament_id, user_id) do update
           set status = 'waitlisted', team_id = excluded.team_id, created_at = now(), responded_at = null;
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (v_uid, 'info', 'System', 'Waxaad ku jirtaa liiska sugitaanka',
                v_t.name || ' waa buuxaa. Goob marka ay banaanaato si toos ah ayaa laguu gelinayaa.', p_tournament);
        return;
    end if;

    if not v_t.requires_approval then
        perform public._do_join(v_uid, p_tournament, p_team);
        return;
    end if;

    perform public._check_join(v_uid, p_tournament, p_team);
    if (select count(*) from public.tournament_join_requests where tournament_id = p_tournament and status = 'pending') >= 200 then
        raise exception 'too many requests' using errcode = 'P0001'; end if;

    insert into public.tournament_join_requests (tournament_id, user_id, team_id, status)
    values (p_tournament, v_uid, p_team, 'pending')
    on conflict (tournament_id, user_id) do update
       set status = 'pending', team_id = excluded.team_id, created_at = now(), responded_at = null
    returning id into v_req;

    if v_t.game = 'sport' then
        select name into v_name from public.sport_teams where id = p_team;
    else
        select in_game_name into v_name from public.game_accounts where user_id = v_uid and game = v_t.game limit 1;
    end if;
    v_name := coalesce(nullif(btrim(v_name), ''), (select coalesce(username, display_name, 'Ciyaartoy') from public.profiles where id = v_uid));
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id, ref)
    values (v_t.created_by, 'tournament_join_request', 'System', 'Codsi cusub oo tartan',
            v_name || ' wuxuu rabaa inuu ku soo biiro ' || v_t.name, p_tournament, v_req::text);
end $$;

-- accepting a request into a full tournament puts the player on the waitlist
create or replace function public.respond_join_request(p_request uuid, p_accept boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    r public.tournament_join_requests%rowtype; t public.tournaments%rowtype; v_count int; v_wait boolean := false;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into r from public.tournament_join_requests where id = p_request for update;
    if not found then raise exception 'request not found' using errcode = 'P0002'; end if;
    select * into t from public.tournaments where id = r.tournament_id;
    if t.created_by is distinct from v_uid and not public.is_staff() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if r.status <> 'pending' then raise exception 'already answered' using errcode = 'P0001'; end if;

    if p_accept then
        select count(*) into v_count from public.tournament_participants where tournament_id = t.id;
        if t.max_participants is not null and v_count >= t.max_participants then
            v_wait := true;
        else
            perform public._do_join(r.user_id, r.tournament_id, r.team_id);
        end if;
    end if;
    update public.tournament_join_requests
       set status = case when v_wait then 'waitlisted' when p_accept then 'accepted' else 'rejected' end,
           responded_at = now(),
           created_at = case when v_wait then now() else created_at end
     where id = p_request;
    update public.notifications set ref = 'done:' || p_request::text
     where kind = 'tournament_join_request' and ref = p_request::text;

    if v_wait then
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (r.user_id, 'info', 'System', 'Waxaad ku jirtaa liiska sugitaanka',
                'Codsigaaga waa la aqbalay laakiin ' || t.name || ' waa buuxaa. Goob marka ay banaanaato ayaa laguu gelinayaa.', t.id);
    elsif p_accept then
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (r.user_id, 'tournament_request_accepted', 'System', 'Waa lagu aqbalay',
                'Codsigaaga waa la aqbalay: ' || t.name || '. Waad ku jirtaa tartanka.', t.id);
    else
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (r.user_id, 'tournament_request_rejected', 'System', 'Waa lagu diiday',
                'Codsigaaga ' || t.name || ' waa la diiday.', t.id);
    end if;
    perform public.log_audit('respond_join_request', 'tournaments', t.id::text,
        jsonb_build_object('request', p_request, 'accepted', p_accept, 'waitlisted', v_wait));
end $$;

create or replace function public.cancel_join_request(p_tournament uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_id uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    delete from public.tournament_join_requests
     where tournament_id = p_tournament and user_id = v_uid and status in ('pending', 'waitlisted') returning id into v_id;
    if v_id is not null then
        update public.notifications set ref = 'done:' || v_id::text
         where kind = 'tournament_join_request' and ref = v_id::text;
    end if;
end $$;

-- 1 = first in line; null = not on the waitlist
create or replace function public.my_waitlist_position(p_tournament uuid) returns integer
language sql stable security definer set search_path = '' as $$
  select (select count(*) from public.tournament_join_requests x
           where x.tournament_id = p_tournament and x.status = 'waitlisted' and x.created_at <= r.created_at)::int
    from public.tournament_join_requests r
   where r.tournament_id = p_tournament and r.user_id = (select auth.uid()) and r.status = 'waitlisted';
$$;
revoke all on function public.my_waitlist_position(uuid) from public, anon;
grant execute on function public.my_waitlist_position(uuid) to authenticated;

-- 0081c: organizer_create_tournament gets p_requires_approval (default true = same as before)
drop function if exists public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer);
create or replace function public.organizer_create_tournament(p_game text, p_name text, p_max integer, p_description text default null, p_match_format text default 'best_of_1', p_region text default 'open', p_rules text default null, p_prize_text text default null, p_sponsor_name text default null, p_sponsor_details text default null, p_i_am_referee boolean default true, p_visibility text default 'public', p_format text default 'knockout', p_legs integer default 1, p_requires_approval boolean default true) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_id uuid;
    v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
    v_created timestamptz;
    v_vis text := coalesce(p_visibility, 'public');
    v_fmt text := coalesce(p_format, 'knockout');
    v_legs int := coalesce(p_legs, 1);
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_at into v_created from public.profiles where id = v_uid;
    if not found then raise exception 'profile not found' using errcode = 'P0002'; end if;
    if v_vis not in ('public','private') then raise exception 'invalid visibility' using errcode = 'P0001'; end if;
    if v_fmt not in ('knockout','round_robin','groups_knockout') then raise exception 'invalid format' using errcode = 'P0001'; end if;
    if v_legs not in (1, 2) then raise exception 'invalid format' using errcode = 'P0001'; end if;

    if not public.is_staff() and not exists (select 1 from public.user_livekit where user_id = v_uid) then
        raise exception 'livekit required' using errcode = 'P0001'; end if;
    if not public.is_staff() and exists (
        select 1 from public.user_livekit l
          cross join lateral public._lk_usage_own(l.user_id) u
          cross join lateral public.lk_plan_limits(l.plan) lim
         where l.user_id = v_uid and (u.minutes >= lim.minutes or u.gb >= lim.gb)) then
        raise exception 'livekit limit reached' using errcode = 'P0001'; end if;

    if not public.is_staff() then
        if v_created > now() - interval '1 hour' then raise exception 'account too new' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournaments where created_by = v_uid and status in ('open', 'ongoing') and deleted_at is null) >= 3 then
            raise exception 'too many open tournaments' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournaments where created_by = v_uid and created_at > now() - interval '24 hours') >= 5 then
            raise exception 'daily limit reached' using errcode = 'P0001'; end if;
        if p_max is null or p_max < 2 or p_max > 100 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    else
        if p_max is null or p_max < 1 or p_max > 1024 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    end if;
    if v_fmt = 'groups_knockout' and p_max < 8 then raise exception 'groups need at least 8 participants' using errcode = 'P0001'; end if;

    if p_game not in ('efootball','fcmobile','pubg','freefire') then raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(btrim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    if p_match_format not in ('best_of_1','best_of_3','best_of_5','best_of_7') then raise exception 'invalid match format' using errcode = 'P0001'; end if;
    if char_length(v_region) not between 2 and 40 then raise exception 'invalid region' using errcode = 'P0001'; end if;
    if char_length(coalesce(p_description, '')) > 1000 or char_length(coalesce(p_rules, '')) > 4000
       or char_length(coalesce(p_prize_text, '')) > 200 or char_length(coalesce(p_sponsor_name, '')) > 80
       or char_length(coalesce(p_sponsor_details, '')) > 1000 then
        raise exception 'text too long' using errcode = 'P0001';
    end if;

    insert into public.tournaments (game, name, description, status, max_participants, created_by,
                                    match_format, region, rules, prize_text, sponsor_name, sponsor_details,
                                    organizer_is_referee, visibility, requires_approval, format, rr_legs)
    values (p_game, btrim(p_name), nullif(btrim(coalesce(p_description, '')), ''), 'open', p_max, v_uid,
            p_match_format, v_region, nullif(btrim(coalesce(p_rules, '')), ''), nullif(btrim(coalesce(p_prize_text, '')), ''),
            nullif(btrim(coalesce(p_sponsor_name, '')), ''), nullif(btrim(coalesce(p_sponsor_details, '')), ''),
            coalesce(p_i_am_referee, true), v_vis, coalesce(p_requires_approval, true), v_fmt, case when v_fmt = 'knockout' then 1 else v_legs end)
    returning id into v_id;
    if v_vis = 'private' then
        insert into public.tournament_invites (tournament_id, code) values (v_id, public._new_invite_code());
    end if;
    perform public.log_audit('organizer_create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max, 'visibility', v_vis, 'format', v_fmt, 'legs', v_legs,
                           'referee', coalesce(p_i_am_referee, true), 'approval', coalesce(p_requires_approval, true)));
    return v_id;
end $$;
revoke all on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer, boolean) from public, anon;
grant execute on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer, boolean) to authenticated;
