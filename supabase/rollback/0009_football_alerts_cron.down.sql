select cron.unschedule('football-alerts');
select cron.unschedule('football-log-cleanup');
drop function if exists public._run_football_alerts();
-- (the pg_cron extension itself is left installed)
