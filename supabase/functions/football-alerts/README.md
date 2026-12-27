# football-alerts (Edge Function)

Called every minute by pg_cron (`_run_football_alerts()`), only when someone follows a team/league.
Creates `football_start`, `football_goal`, `football_result` notifications for followers.
Auth: header `x-push-secret` = `app_config.push_secret` (verify_jwt = false, like send-push).
Dry run: POST `{"dryRun":true,"ignoreFollows":true}` with the secret to see what it would send.
Dedupe: `football_alert_log` (event_key primary key) — an alert is claimed before it is sent.
