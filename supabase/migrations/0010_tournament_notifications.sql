-- Phase 3c: tournament notifications (started / finished / cancelled / deleted / joined) and
-- 10-minute reminders (matches and tournaments). All go through `notifications`, so the user's
-- switches (notification_prefs) and the push trigger apply automatically.
-- A failing notification must never block an admin action: every trigger swallows its own errors.

create or replace function public._tournament_users(p_tournament uuid)
returns table(user_id uuid)
language sql stable security definer set search_path = '' as $$
  select distinct coalesce(tp.user_id, st.owner_id)
  from public.tournament_participants tp
  left join public.sport_teams st on st.id = tp.team_id
  where tp.tournament_id = p_tournament and coalesce(tp.user_id, st.owner_id) is not null;
$$;
revoke execute on function public._tournament_users(uuid) from public, anon, authenticated;

-- status changes: ongoing / finished / cancelled
create or replace function public._notify_tournament_change() returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; v_kind text; v_title text; v_body text;
begin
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
revoke execute on function public._notify_tournament_change() from public, anon, authenticated;
drop trigger if exists tournaments_notify_status on public.tournaments;
create trigger tournaments_notify_status after update of status on public.tournaments
  for each row when (old.status is distinct from new.status)
  execute function public._notify_tournament_change();

-- deleted while open / ongoing (tournament_id stays empty: the tournament is gone)
create or replace function public._notify_tournament_deleted() returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record;
begin
  if old.status in ('open', 'ongoing') then
    for r in select * from public._tournament_users(old.id) loop
      insert into public.notifications (user_id, kind, sender, title, body)
      values (r.user_id, 'tournament_cancelled', 'System', 'Tartanka waa la tirtiray',
              old.name || ' waa la tirtiray.');
    end loop;
  end if;
  return old;
exception when others then
  return old;
end $$;
revoke execute on function public._notify_tournament_deleted() from public, anon, authenticated;
drop trigger if exists tournaments_notify_deleted on public.tournaments;
create trigger tournaments_notify_deleted before delete on public.tournaments
  for each row execute function public._notify_tournament_deleted();

-- joined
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
revoke execute on function public._notify_tournament_joined() from public, anon, authenticated;
drop trigger if exists tournament_participants_notify on public.tournament_participants;
create trigger tournament_participants_notify after insert on public.tournament_participants
  for each row execute function public._notify_tournament_joined();

-- 10-minute reminders, run every minute by pg_cron. Each reminder is claimed once in
-- football_alert_log (shared "already sent" table), so a run never repeats it. A rescheduled
-- match gets a new reminder because the key contains its time.
create or replace function public._send_tournament_reminders() returns void
language plpgsql security definer set search_path = '' as $$
declare r record; u record; v_n int; v_mins int;
begin
  for r in
    select m.id, m.tournament_id, m.scheduled_at, m.referee_id, t.name as t_name
    from public.matches m join public.tournaments t on t.id = m.tournament_id
    where m.status = 'scheduled' and not m.is_bye
      and m.scheduled_at > now() and m.scheduled_at <= now() + interval '10 minutes'
  loop
    insert into public.football_alert_log (event_key)
    values ('mrem:' || r.id || ':' || extract(epoch from r.scheduled_at)::bigint)
    on conflict do nothing;
    get diagnostics v_n = row_count;
    if v_n = 1 then
      v_mins := greatest(1, ceil(extract(epoch from (r.scheduled_at - now())) / 60)::int);
      for u in
        select mu.user_id from public._match_users(r.id) mu
        union
        select r.referee_id where r.referee_id is not null
      loop
        insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
        values (u.user_id, 'match_reminder', 'System', 'Ciyaartu waa dhawdahay',
                r.t_name || ': ciyaartu waxay bilaabanaysaa ~' || v_mins || ' daqiiqo gudahood.',
                r.id, r.tournament_id);
      end loop;
    end if;
  end loop;

  for r in
    select t.id, t.name, t.starts_at from public.tournaments t
    where t.status = 'open' and t.starts_at is not null
      and t.starts_at > now() and t.starts_at <= now() + interval '10 minutes'
  loop
    insert into public.football_alert_log (event_key)
    values ('trem:' || r.id || ':' || extract(epoch from r.starts_at)::bigint)
    on conflict do nothing;
    get diagnostics v_n = row_count;
    if v_n = 1 then
      v_mins := greatest(1, ceil(extract(epoch from (r.starts_at - now())) / 60)::int);
      for u in select * from public._tournament_users(r.id) loop
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (u.user_id, 'tournament_reminder', 'System', 'Tartanku waa dhawdahay',
                r.name || ' wuxuu bilaabmayaa ~' || v_mins || ' daqiiqo gudahood.', r.id);
      end loop;
    end if;
  end loop;
exception when others then
  raise warning 'tournament reminders failed: %', sqlerrm;
end $$;
revoke execute on function public._send_tournament_reminders() from public, anon, authenticated;

select cron.schedule('tournament-reminders', '* * * * *', 'select public._send_tournament_reminders()');
