select cron.unschedule('tournament-reminders');
drop trigger if exists tournament_participants_notify on public.tournament_participants;
drop trigger if exists tournaments_notify_deleted on public.tournaments;
drop trigger if exists tournaments_notify_status on public.tournaments;
drop function if exists public._send_tournament_reminders();
drop function if exists public._notify_tournament_joined();
drop function if exists public._notify_tournament_deleted();
drop function if exists public._notify_tournament_change();
drop function if exists public._tournament_users(uuid);
