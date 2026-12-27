-- Rollback of 0022. NOTE: users who are banned right now are NOT unbanned automatically:
-- run  update auth.users set banned_until = null where id in (select id from public.profiles where banned_at is not null);  BEFORE this script.
drop function if exists public.admin_set_ban(uuid, boolean, text);
delete from public.notifications where kind in ('account_banned', 'account_unbanned');
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added']));
alter table public.profiles drop constraint profiles_ban_reason_len;
alter table public.profiles drop column ban_reason;
alter table public.profiles drop column banned_at;
