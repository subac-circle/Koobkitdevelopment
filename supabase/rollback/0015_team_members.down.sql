drop function if exists public.rename_team(uuid, text);
drop function if exists public.set_team_captain(uuid);
drop function if exists public.remove_team_player(uuid);
drop function if exists public.set_team_player(uuid, text, text, text);
drop function if exists public.add_team_member(uuid, text, text, text);

drop trigger if exists sport_players_sync_chat on public.sport_players;
drop function if exists app_private.sync_team_chat();
drop function if exists app_private.notify_team_added(uuid, uuid, text, text);

-- restore the previous chat_open_team_chat (0012)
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
  return cid;
end $$;

-- restore the previous register_sport_team (without usernames)
create or replace function public.register_sport_team(p_name text, p_coach_name text, p_coach_phone text, p_players jsonb)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); v_team uuid; v_count int; v_caps int; v_owned int; v_player jsonb; v_i int := 0;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_players is null or jsonb_typeof(p_players) <> 'array' then
        raise exception 'players must be a list' using errcode = 'P0001'; end if;
    v_count := jsonb_array_length(p_players);
    if v_count < 11 or v_count > 18 then raise exception 'team needs 11 to 18 players' using errcode = 'P0001'; end if;
    select count(*) into v_caps from jsonb_array_elements(p_players) e where coalesce((e ->> 'is_captain')::boolean, false);
    if v_caps <> 1 then raise exception 'exactly one captain required' using errcode = 'P0001'; end if;
    select count(*) into v_owned from public.sport_teams where owner_id = v_uid;
    if v_owned >= 5 then raise exception 'team limit reached (5)' using errcode = 'P0001'; end if;
    insert into public.sport_teams (owner_id, name, coach_name, coach_phone)
    values (v_uid, trim(p_name), trim(p_coach_name), trim(p_coach_phone)) returning id into v_team;
    for v_player in select value from jsonb_array_elements(p_players) loop
        v_i := v_i + 1;
        insert into public.sport_players (team_id, full_name, player_position, is_captain, sort_order)
        values (v_team, trim(v_player ->> 'full_name'), upper(trim(v_player ->> 'player_position')),
                coalesce((v_player ->> 'is_captain')::boolean, false), v_i);
    end loop;
    perform public.log_audit('register_sport_team', 'sport_teams', v_team::text);
    return v_team;
end $$;

drop policy if exists sport_teams_select on public.sport_teams;
create policy sport_teams_select on public.sport_teams for select to authenticated
  using (owner_id = (select auth.uid()) or public.is_staff());
drop policy if exists sport_players_select on public.sport_players;
create policy sport_players_select on public.sport_players for select to authenticated
  using (public.is_staff() or exists (select 1 from public.sport_teams t where t.id = sport_players.team_id and t.owner_id = (select auth.uid())));
drop function if exists app_private.is_team_member(uuid);
revoke usage on schema app_private from authenticated;

delete from public.notifications where kind = 'team_added';
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result']));

drop index if exists public.sport_players_user_idx;
drop index if exists public.sport_players_team_user_uq;
alter table public.sport_players drop column if exists user_id, drop column if exists username;
