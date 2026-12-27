-- Rollback of 0026: old join_tournament + old _notify_tournament_joined, drop block RPC/table, old kind list.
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

create or replace function public._notify_tournament_joined() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_user uuid; v_name text;
begin
  v_user := coalesce(new.user_id, (select owner_id from public.sport_teams where id = new.team_id));
  select name into v_name from public.tournaments where id = new.tournament_id;
  if v_user is not null then
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
    values (v_user, 'tournament_joined', 'System', 'Waad ku biirtay tartanka',
            coalesce(v_name, 'Tartanka') || ': diiwaangelintaada waa la aqbalay. Waxaan ku ogeysiin doonaa marka ciyaartaada la qorsheeyo.',
            new.tournament_id);
  end if;
  return new;
exception when others then
  return new;
end $$;

drop function if exists public.block_tournament_participant(uuid);
drop table if exists public.tournament_blocks;

delete from public.notifications where kind in ('tournament_join_admin','tournament_full','tournament_blocked');
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
    'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
    'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
    'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
    'chat_message']));
