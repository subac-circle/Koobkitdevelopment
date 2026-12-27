-- Phase 3b: run the football-alerts Edge Function every minute (only when someone follows a team/league)
create extension if not exists pg_cron;

create or replace function public._run_football_alerts() returns void
language plpgsql security definer set search_path = '' as $$
declare v_secret text;
begin
  if not exists (select 1 from public.football_follows limit 1) then
    return; -- nobody follows anything: do not call the function at all
  end if;
  select value into v_secret from public.app_config where key = 'push_secret';
  perform net.http_post(
    url := 'https://urbojghiysfhaeekjkrg.supabase.co/functions/v1/football-alerts',
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', coalesce(v_secret, '')),
    body := '{}'::jsonb,
    timeout_milliseconds := 25000
  );
exception when others then
  null;
end $$;
revoke execute on function public._run_football_alerts() from public, anon, authenticated;

select cron.schedule('football-alerts', '* * * * *', 'select public._run_football_alerts()');
select cron.schedule('football-log-cleanup', '17 3 * * *',
  $$delete from public.football_alert_log where created_at < now() - interval '3 days'$$);
