-- Rollback of 0023: drops the 3 RPCs and restores _notify_tournament_change exactly as it was.
drop function if exists public.admin_delete_team(uuid, text);
drop function if exists public.admin_update_team(uuid, text, text, text);
drop function if exists public.cancel_tournament(uuid, text);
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
    v_body := new.name || ' waa la joojiyay.';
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
