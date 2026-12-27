-- Rollback of 0025.
select cron.unschedule('chat-media-cleanup') where exists (select 1 from cron.job where jobname = 'chat-media-cleanup');
select cron.unschedule('chat-notif-cleanup') where exists (select 1 from cron.job where jobname = 'chat-notif-cleanup');

drop function if exists public._run_chat_media_cleanup();
drop function if exists public.chat_media_mark_removed(bigint[]);
drop function if exists public.chat_media_pending(int);
alter table public.chat_messages drop column if exists media_removed_at;

drop trigger if exists chat_messages_push on public.chat_messages;
drop function if exists public._chat_push_notify();

-- the new kind must be gone before the old constraint comes back
delete from public.notifications where kind = 'chat_message';
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
    'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
    'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
    'football_start','football_goal','football_result','team_added','account_banned','account_unbanned']));
