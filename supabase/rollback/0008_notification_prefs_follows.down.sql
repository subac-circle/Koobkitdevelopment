drop trigger if exists notifications_prefs_gate on public.notifications;
drop function if exists public._notifications_prefs_gate();
drop table if exists public.football_alert_log;
drop table if exists public.football_follows;
drop function if exists public._football_follows_limit();
drop table if exists public.notification_prefs;
alter table public.notifications drop column if exists ref;
alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info']));
