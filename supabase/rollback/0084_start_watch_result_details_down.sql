drop trigger if exists matches_notify_start_watchers on public.matches;
drop function if exists public._notify_start_watchers();
drop function if exists public.tournament_result_details(uuid);
drop function if exists public.my_start_watches();
drop function if exists public.tournament_watch_set(uuid, boolean);
drop table if exists public.tournament_start_watch;
