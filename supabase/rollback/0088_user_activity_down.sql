drop function if exists public.admin_user_activity_list(text, int);
drop function if exists public.admin_user_activity();
drop function if exists public.app_heartbeat();
drop index if exists public.profiles_last_seen_idx;
alter table public.profiles drop column if exists last_seen_at;
