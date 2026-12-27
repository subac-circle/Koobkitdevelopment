-- 0015: team members linked by username (notification, visibility, chat membership) + manage-team RPCs.
alter table public.sport_players
  add column username text check (username is null or username ~ '^[a-z0-9_]{3,20}$'),
  add column user_id uuid references public.profiles(id) on delete set null;
create unique index sport_players_team_user_uq on public.sport_players(team_id, user_id) where user_id is not null;
create index sport_players_user_idx on public.sport_players(user_id) where user_id is not null;

alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added']));

grant usage on schema app_private to authenticated;

create function app_private.is_team_member(p_team uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.sport_players sp
                 where sp.team_id = p_team and sp.user_id = (select auth.uid()))
$$;
revoke execute on function app_private.is_team_member(uuid) from public, anon;
grant execute on function app_private.is_team_member(uuid) to authenticated;

drop policy sport_teams_select on public.sport_teams;
create policy sport_teams_select on public.sport_teams for select to authenticated
  using (owner_id = (select auth.uid()) or public.is_staff() or app_private.is_team_member(id));
drop policy sport_players_select on public.sport_players;
create policy sport_players_select on public.sport_players for select to authenticated
  using (public.is_staff() or app_private.is_team_member(team_id)
         or exists (select 1 from public.sport_teams t where t.id = sport_players.team_id and t.owner_id = (select auth.uid())));

create function app_private.notify_team_added(p_user uuid, p_team uuid, p_team_name text, p_sender text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.notifications(user_id, kind, sender, title, body, ref)
  values (p_user, 'team_added', p_sender, 'Koox cusub', 'Waxaa lagugu daray kooxda ' || p_team_name, p_team::text);
end $$;
revoke execute on function app_private.notify_team_added(uuid, uuid, text, text) from public, anon, authenticated;

-- keep the team chat members in sync with the roster
create function app_private.sync_team_chat() returns trigger
language plpgsql security definer set search_path = '' as $$
declare cid uuid; v_team uuid; v_old uuid := null; v_new uuid := null; v_old_id uuid := null;
begin
  if tg_op <> 'INSERT' then v_old := old.user_id; v_old_id := old.id; v_team := old.team_id; end if;
  if tg_op <> 'DELETE' then v_new := new.user_id; v_team := new.team_id; end if;
  select id into cid from public.chat_conversations where team_id = v_team;
  if cid is null then return null; end if;
  if v_old is not null and v_old is distinct from v_new then
    delete from public.chat_members cm
     where cm.conversation_id = cid and cm.user_id = v_old and cm.role <> 'owner'
       and not exists (select 1 from public.sport_players sp
                       where sp.team_id = v_team and sp.user_id = v_old and sp.id <> v_old_id);
  end if;
  if v_new is not null then
    insert into public.chat_members(conversation_id, user_id, role) values (cid, v_new, 'member') on conflict do nothing;
  end if;
  return null;
end $$;
revoke execute on function app_private.sync_team_chat() from public, anon, authenticated;
create trigger sport_players_sync_chat after insert or update of user_id or delete on public.sport_players
  for each row execute function app_private.sync_team_chat();

-- coach opens (creates once) the team chat; every linked player becomes a member
create or replace function public.chat_open_team_chat(p_team uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); t public.sport_teams%rowtype; cid uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.sport_teams where id = p_team;
  if not found then raise exception 'team not found' using errcode = 'P0002'; end if;
  if t.owner_id <> me then raise exception 'forbidden' using errcode = '42501'; end if;
  select id into cid from public.chat_conversations where team_id = p_team;
  if cid is null then
    insert into public.chat_conversations(kind, title, team_id, created_by)
      values ('team', t.name, p_team, me) returning id into cid;
  end if;
  insert into public.chat_members(conversation_id, user_id, role) values (cid, me, 'owner') on conflict do nothing;
  insert into public.chat_members(conversation_id, user_id, role)
    select cid, sp.user_id, 'member' from public.sport_players sp
     where sp.team_id = p_team and sp.user_id is not null on conflict do nothing;
  return cid;
end $$;

-- register team: players may carry an optional username (linked account gets a notification)
create or replace function public.register_sport_team(p_name text, p_coach_name text, p_coach_phone text, p_players jsonb)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); v_team uuid; v_count int; v_caps int; v_owned int;
    v_player jsonb; v_i int := 0; v_u text; v_target uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_players is null or jsonb_typeof(p_players) <> 'array' then
        raise exception 'players must be a list' using errcode = 'P0001';
    end if;
    v_count := jsonb_array_length(p_players);
    if v_count < 11 or v_count > 18 then
        raise exception 'team needs 11 to 18 players' using errcode = 'P0001';
    end if;
    select count(*) into v_caps from jsonb_array_elements(p_players) e
     where coalesce((e ->> 'is_captain')::boolean, false);
    if v_caps <> 1 then raise exception 'exactly one captain required' using errcode = 'P0001'; end if;
    select count(*) into v_owned from public.sport_teams where owner_id = v_uid;
    if v_owned >= 5 then raise exception 'team limit reached (5)' using errcode = 'P0001'; end if;

    insert into public.sport_teams (owner_id, name, coach_name, coach_phone)
    values (v_uid, trim(p_name), trim(p_coach_name), trim(p_coach_phone))
    returning id into v_team;

    for v_player in select value from jsonb_array_elements(p_players) loop
        v_i := v_i + 1;
        v_u := nullif(lower(btrim(coalesce(v_player ->> 'username', ''))), '');
        v_target := null;
        if v_u is not null then
            select id into v_target from public.profiles where username = v_u;
            if v_target is null then raise exception 'username not found' using errcode = 'P0002'; end if;
        end if;
        begin
            insert into public.sport_players (team_id, full_name, player_position, is_captain, sort_order, username, user_id)
            values (v_team, trim(v_player ->> 'full_name'), upper(trim(v_player ->> 'player_position')),
                    coalesce((v_player ->> 'is_captain')::boolean, false), v_i, v_u, v_target);
        exception when unique_violation then
            raise exception 'user already in team' using errcode = '23505';
        end;
        if v_target is not null and v_target <> v_uid then
            perform app_private.notify_team_added(v_target, v_team, trim(p_name), trim(p_coach_name));
        end if;
    end loop;

    perform public.log_audit('register_sport_team', 'sport_teams', v_team::text);
    return v_team;
end $$;

create function public.add_team_member(p_team uuid, p_full_name text, p_position text, p_username text default null)
returns uuid language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); t public.sport_teams%rowtype; n int; pid uuid; target uuid;
        u text := nullif(lower(btrim(coalesce(p_username, ''))), '');
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.sport_teams where id = p_team and owner_id = me;
  if not found then raise exception 'not your team' using errcode = '42501'; end if;
  select count(*) into n from public.sport_players where team_id = p_team;
  if n >= 18 then raise exception 'team is full (18)' using errcode = 'P0001'; end if;
  if u is not null then
    select id into target from public.profiles where username = u;
    if target is null then raise exception 'username not found' using errcode = 'P0002'; end if;
  end if;
  begin
    insert into public.sport_players(team_id, full_name, player_position, is_captain, sort_order, username, user_id)
    values (p_team, btrim(p_full_name), upper(btrim(p_position)), false,
            (select coalesce(max(sort_order), 0) + 1 from public.sport_players where team_id = p_team), u, target)
    returning id into pid;
  exception when unique_violation then
    raise exception 'user already in team' using errcode = '23505';
  end;
  if target is not null and target <> me then
    perform app_private.notify_team_added(target, p_team, t.name, t.coach_name);
  end if;
  perform public.log_audit('add_team_member', 'sport_teams', p_team::text);
  return pid;
end $$;

create function public.set_team_player(p_player uuid, p_full_name text, p_position text, p_username text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); pl public.sport_players%rowtype; t public.sport_teams%rowtype; target uuid;
        u text := nullif(lower(btrim(coalesce(p_username, ''))), '');
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into pl from public.sport_players where id = p_player;
  select * into t from public.sport_teams where id = pl.team_id and owner_id = me;
  if pl.id is null or t.id is null then raise exception 'not your team' using errcode = '42501'; end if;
  if u is not null then
    select id into target from public.profiles where username = u;
    if target is null then raise exception 'username not found' using errcode = 'P0002'; end if;
  end if;
  begin
    update public.sport_players
       set full_name = btrim(p_full_name), player_position = upper(btrim(p_position)), username = u, user_id = target
     where id = p_player;
  exception when unique_violation then
    raise exception 'user already in team' using errcode = '23505';
  end;
  if target is not null and target is distinct from pl.user_id and target <> me then
    perform app_private.notify_team_added(target, t.id, t.name, t.coach_name);
  end if;
  perform public.log_audit('set_team_player', 'sport_teams', t.id::text);
end $$;

create function public.remove_team_player(p_player uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); pl public.sport_players%rowtype; n int;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select sp.* into pl from public.sport_players sp join public.sport_teams t on t.id = sp.team_id
   where sp.id = p_player and t.owner_id = me;
  if pl.id is null then raise exception 'not your team' using errcode = '42501'; end if;
  if pl.is_captain then raise exception 'cannot remove the captain' using errcode = 'P0001'; end if;
  select count(*) into n from public.sport_players where team_id = pl.team_id;
  if n <= 11 then raise exception 'team needs at least 11 players' using errcode = 'P0001'; end if;
  delete from public.sport_players where id = p_player;
  perform public.log_audit('remove_team_player', 'sport_teams', pl.team_id::text);
end $$;

create function public.set_team_captain(p_player uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); pl public.sport_players%rowtype;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select sp.* into pl from public.sport_players sp join public.sport_teams t on t.id = sp.team_id
   where sp.id = p_player and t.owner_id = me;
  if pl.id is null then raise exception 'not your team' using errcode = '42501'; end if;
  update public.sport_players set is_captain = false where team_id = pl.team_id and is_captain;
  update public.sport_players set is_captain = true where id = p_player;
end $$;

create function public.rename_team(p_team uuid, p_name text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); nm text := btrim(coalesce(p_name, ''));
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not exists (select 1 from public.sport_teams where id = p_team and owner_id = me) then
    raise exception 'not your team' using errcode = '42501';
  end if;
  if char_length(nm) not between 2 and 60 then raise exception 'invalid name' using errcode = '22023'; end if;
  begin
    update public.sport_teams set name = nm where id = p_team;
  exception when unique_violation then
    raise exception 'team name already used' using errcode = '23505';
  end;
  update public.chat_conversations set title = nm where team_id = p_team;
  perform public.log_audit('rename_team', 'sport_teams', p_team::text);
end $$;

revoke execute on function public.add_team_member(uuid, text, text, text) from public, anon;
revoke execute on function public.set_team_player(uuid, text, text, text) from public, anon;
revoke execute on function public.remove_team_player(uuid) from public, anon;
revoke execute on function public.set_team_captain(uuid) from public, anon;
revoke execute on function public.rename_team(uuid, text) from public, anon;
grant execute on function public.add_team_member(uuid, text, text, text) to authenticated;
grant execute on function public.set_team_player(uuid, text, text, text) to authenticated;
grant execute on function public.remove_team_player(uuid) to authenticated;
grant execute on function public.set_team_captain(uuid) to authenticated;
grant execute on function public.rename_team(uuid, text) to authenticated;
