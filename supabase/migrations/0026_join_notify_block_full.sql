-- gerony - 0026_join_notify_block_full.sql  (phase 5q)
-- 1) When someone joins a tournament: every OWNER (main admin) gets "X wuu ku biiray T" (kind tournament_join_admin,
--    ref = tournament_participants.id) with a Block action in the app.
-- 2) When the tournament becomes FULL: every OWNER and REFEREE gets "T wuu buuxsamay" (kind tournament_full)
--    with Start now / Schedule actions in the app.
-- 3) block_tournament_participant(): staff removes a participant from an OPEN tournament, the person is blocked
--    from joining it again (table tournament_blocks, RPC-only) and is notified (kind tournament_blocked).
-- 4) join_tournament(): identical to before + refuses blocked users.
-- Rollback: supabase/rollback/0026_join_notify_block_full.down.sql

alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
    'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
    'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
    'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
    'chat_message','tournament_join_admin','tournament_full','tournament_blocked']));

create table public.tournament_blocks (
    tournament_id uuid not null references public.tournaments (id) on delete cascade,
    user_id       uuid not null references auth.users (id) on delete cascade,
    blocked_by    uuid references auth.users (id) on delete set null,
    created_at    timestamptz not null default now(),
    primary key (tournament_id, user_id)
);
alter table public.tournament_blocks enable row level security;   -- no policy: RPC-only
revoke all on public.tournament_blocks from anon, authenticated;

-- Same as before (player gets "Waad ku biirtay"), plus the admin / full notifications.
create or replace function public._notify_tournament_joined() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    v_user uuid; v_t public.tournaments%rowtype; v_who text; v_count int; r record;
begin
    v_user := coalesce(new.user_id, (select owner_id from public.sport_teams where id = new.team_id));
    select * into v_t from public.tournaments where id = new.tournament_id;

    if v_user is not null then
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (v_user, 'tournament_joined', 'System', 'Waad ku biirtay tartanka',
                coalesce(v_t.name, 'Tartanka') || ': diiwaangelintaada waa la aqbalay. Waxaan ku ogeysiin doonaa marka ciyaartaada la qorsheeyo.',
                new.tournament_id);
    end if;

    begin
        if new.team_id is not null then
            select st.name into v_who from public.sport_teams st where st.id = new.team_id;
        else
            select coalesce(nullif(btrim(p.display_name), ''), p.username, 'Ciyaartoy') into v_who
              from public.profiles p where p.id = new.user_id;
        end if;
        v_who := coalesce(v_who, 'Ciyaartoy');

        -- main admin(s): who joined (+ Block action)
        for r in select p.id from public.profiles p where p.role = 'owner' and p.id is distinct from v_user loop
            insert into public.notifications (user_id, kind, sender, title, body, tournament_id, ref)
            values (r.id, 'tournament_join_admin', 'System', v_who || ' wuu ku biiray',
                    v_who || ' waxa uu ku biiray ' || coalesce(v_t.name, 'tartanka') || '. Haddii aadan rabin, xannib.',
                    new.tournament_id, new.id::text);
        end loop;

        -- full? -> owners + referees
        select count(*) into v_count from public.tournament_participants where tournament_id = new.tournament_id;
        if v_t.max_participants is not null and v_count >= v_t.max_participants then
            for r in select p.id from public.profiles p where p.role in ('owner', 'referee') loop
                insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
                values (r.id, 'tournament_full', 'System', 'Tartanku wuu buuxsamay',
                        coalesce(v_t.name, 'Tartanka') || ' wuu buuxsamay (' || v_count || '). Bilow hadda ama jadwal samee.',
                        new.tournament_id);
            end loop;
        end if;
    exception when others then
        null;
    end;
    return new;
exception when others then
    return new;
end $$;

-- Staff removes + blocks a participant of an OPEN tournament.
create or replace function public.block_tournament_participant(p_participant uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    tp public.tournament_participants%rowtype; t public.tournaments%rowtype; v_user uuid;
begin
    if not public.is_staff() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into tp from public.tournament_participants where id = p_participant for update;
    if not found then raise exception 'participant not found' using errcode = 'P0002'; end if;
    select * into t from public.tournaments where id = tp.tournament_id;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;

    v_user := coalesce(tp.user_id, (select owner_id from public.sport_teams where id = tp.team_id));
    delete from public.tournament_participants where id = p_participant;
    if v_user is not null then
        insert into public.tournament_blocks (tournament_id, user_id, blocked_by)
        values (t.id, v_user, v_uid) on conflict do nothing;
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (v_user, 'tournament_blocked', 'System', 'Waa lagaa xannibay',
                t.name || ' waa lagaa xannibay.', t.id);
    end if;
    perform public.log_audit('block_tournament_participant', 'tournaments', t.id::text,
        jsonb_build_object('participant', p_participant, 'user', v_user));
end $$;
revoke all on function public.block_tournament_participant(uuid) from public, anon;
grant execute on function public.block_tournament_participant(uuid) to authenticated;

-- join_tournament: unchanged except the blocked check.
create or replace function public.join_tournament(p_tournament uuid, p_team uuid default null) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid   uuid := (select auth.uid());
    v_t     public.tournaments%rowtype;
    v_count int;
begin
    if v_uid is null then
        raise exception 'not authenticated' using errcode = '28000';
    end if;

    select * into v_t from public.tournaments where id = p_tournament for update;
    if not found or v_t.status <> 'open' then
        raise exception 'tournament not open' using errcode = 'P0001';
    end if;

    if exists (select 1 from public.tournament_blocks b where b.tournament_id = p_tournament and b.user_id = v_uid) then
        raise exception 'blocked' using errcode = '42501';
    end if;

    select count(*) into v_count
    from public.tournament_participants where tournament_id = p_tournament;
    if v_t.max_participants is not null and v_count >= v_t.max_participants then
        raise exception 'tournament is full' using errcode = 'P0001';
    end if;

    if v_t.game = 'sport' then
        if p_team is null then
            raise exception 'team required' using errcode = 'P0001';
        end if;
        if not exists (select 1 from public.sport_teams where id = p_team and owner_id = v_uid) then
            raise exception 'not your team' using errcode = '42501';
        end if;
        if exists (
            select 1 from public.tournament_participants tp
            join public.sport_teams st on st.id = tp.team_id
            where tp.tournament_id = p_tournament and st.owner_id = v_uid
        ) then
            raise exception 'already joined' using errcode = 'P0001';
        end if;
        insert into public.tournament_participants (tournament_id, team_id)
        values (p_tournament, p_team);
    else
        if not exists (
            select 1 from public.game_accounts where user_id = v_uid and game = v_t.game
        ) then
            raise exception 'game account required' using errcode = 'P0001';
        end if;
        if exists (
            select 1 from public.tournament_participants
            where tournament_id = p_tournament and user_id = v_uid
        ) then
            raise exception 'already joined' using errcode = 'P0001';
        end if;
        insert into public.tournament_participants (tournament_id, user_id)
        values (p_tournament, v_uid);
    end if;
end;
$$;
