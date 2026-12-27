select cron.unschedule('group-calls-cleanup');
drop function if exists public.group_call_leave(uuid);
drop function if exists public.group_call_heartbeat(uuid);
drop function if exists public.group_call_join(uuid);
drop function if exists public.group_call_start(uuid, text);
drop function if exists public.group_call_active(uuid);
drop function if exists public._group_call_sweep(uuid);
drop table if exists public.group_call_participants;
drop table if exists public.group_calls;
