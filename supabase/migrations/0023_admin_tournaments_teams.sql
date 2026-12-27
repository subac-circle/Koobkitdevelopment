-- gerony - 0023_admin_tournaments_teams.sql
-- Phase 5b:
--  * cancel_tournament(p_id, p_reason): the owner stops a running tournament. Open matches are cancelled,
--    every player is notified (with the reason). The old plain UPDATE of status still works (no reason).
--  * admin_update_team / admin_delete_team: the owner edits (name, coach, phone) or deletes a Sport team;
--    the team owner (and members on delete) are notified. A team that ever entered a tournament cannot be deleted.
-- Deleting a tournament already notifies its players (trigger tournaments_notify_deleted) - unchanged.

create or replace function public._notify_tournament_change()
returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; v_kind text; v_title text; v_body text;
begin
  if new.status = 'ongoing' and coalesce(current_setting('app.quick_start', true), '') = 'on' then
    return new;
  end if;
  if new.status = 'ongoing' then
    v_kind := 'tournament_started'; v_title := 'Tartanku wuu bilaabmay';
    v_body := new.name || ': bracket-ka waa diyaar. Fur Matches si aad u aragto ciyaartaada.';
  elsif new.status = 'finished' then
    v_kind := 'tournament_finished'; v_title := 'Tartanku wuu dhammaaday';
    v_body := new.name || ' waa dhammaaday. Mahadsanid ka qaybgalka!';
  elsif new.status = 'cancelled' then
    v_kind := 'tournament_cancelled'; v_title := 'Tartanka waa la joojiyay';
    v_body := new.name || ' waa la joojiyay.'
              || coalesce(' Sabab: ' || nullif(btrim(current_setting('app.cancel_reason', true)), ''), '');
  else
    return new;
  end if;
  for r in select * from public._tournament_users(new.id) loop
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
    values (r.user_id, v_kind, 'System', v_title, v_body, new.id);
  end loop;
  return new;
exception when others then
  return new;
end $$;

create or replace function public.cancel_tournament(p_id uuid, p_reason text default null)
returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tournaments%rowtype; v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = p_id for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.status not in ('open', 'ongoing') then raise exception 'tournament not active' using errcode = 'P0001'; end if;
    if v_reason is not null and char_length(v_reason) > 200 then
        raise exception 'reason too long' using errcode = '22023'; end if;
    perform set_config('app.cancel_reason', coalesce(v_reason, ''), true);
    update public.matches set status = 'cancelled' where tournament_id = p_id and status <> 'finished';
    update public.tournaments set status = 'cancelled' where id = p_id;   -- trigger notifies the players
    perform set_config('app.cancel_reason', '', true);
    perform public.log_audit('cancel_tournament', 'tournaments', p_id::text, jsonb_build_object('reason', v_reason));
end; $$;
revoke all on function public.cancel_tournament(uuid, text) from public, anon;
grant execute on function public.cancel_tournament(uuid, text) to authenticated;

create or replace function public.admin_update_team(p_team uuid, p_name text, p_coach_name text, p_coach_phone text)
returns void
language plpgsql security definer set search_path = '' as $$
declare t public.sport_teams%rowtype;
        nm text := btrim(coalesce(p_name, '')); cn text := btrim(coalesce(p_coach_name, '')); cp text := btrim(coalesce(p_coach_phone, ''));
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.sport_teams where id = p_team;
    if not found then raise exception 'team not found' using errcode = 'P0002'; end if;
    if char_length(nm) not between 2 and 60 then raise exception 'invalid name' using errcode = '22023'; end if;
    if char_length(cn) not between 2 and 60 then raise exception 'invalid coach name' using errcode = '22023'; end if;
    if char_length(cp) not between 5 and 20 then raise exception 'invalid phone' using errcode = '22023'; end if;
    begin
        update public.sport_teams set name = nm, coach_name = cn, coach_phone = cp where id = p_team;
    exception when unique_violation then
        raise exception 'team name already used' using errcode = '23505';
    end;
    update public.chat_conversations set title = nm where team_id = p_team;
    insert into public.notifications (user_id, kind, sender, title, body)
    values (t.owner_id, 'info', 'Admin', 'Kooxdaada waa la tafatiray', 'Admin-ku wuu tafatiray xogta kooxda ' || nm || '.');
    perform public.log_audit('admin_update_team', 'sport_teams', p_team::text,
        jsonb_build_object('name', nm, 'coach_name', cn));
end; $$;
revoke all on function public.admin_update_team(uuid, text, text, text) from public, anon;
grant execute on function public.admin_update_team(uuid, text, text, text) to authenticated;

create or replace function public.admin_delete_team(p_team uuid, p_reason text default null)
returns void
language plpgsql security definer set search_path = '' as $$
declare t public.sport_teams%rowtype; v_reason text := nullif(btrim(coalesce(p_reason, '')), ''); r record;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.sport_teams where id = p_team;
    if not found then raise exception 'team not found' using errcode = 'P0002'; end if;
    if v_reason is not null and char_length(v_reason) > 200 then
        raise exception 'reason too long' using errcode = '22023'; end if;
    if exists (select 1 from public.tournament_participants where team_id = p_team) then
        raise exception 'team has tournament history' using errcode = 'P0001'; end if;
    for r in select u from (select t.owner_id as u
                            union select user_id from public.sport_players where team_id = p_team and user_id is not null) s loop
        insert into public.notifications (user_id, kind, sender, title, body)
        values (r.u, 'info', 'Admin', 'Kooxda waa la tirtiray',
                'Kooxda ' || t.name || ' waa la tirtiray.' || coalesce(' Sabab: ' || v_reason, ''));
    end loop;
    delete from public.sport_teams where id = p_team;
    perform public.log_audit('admin_delete_team', 'sport_teams', p_team::text,
        jsonb_build_object('name', t.name, 'reason', v_reason));
end; $$;
revoke all on function public.admin_delete_team(uuid, text) from public, anon;
grant execute on function public.admin_delete_team(uuid, text) to authenticated;
