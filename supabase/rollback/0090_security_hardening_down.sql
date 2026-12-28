grant execute on function public._notify_start_watchers() to public, anon, authenticated;
grant execute on function public.tg_enforce_plan_limits() to public, anon, authenticated;
alter function public.rating_tier reset search_path;
alter function public.player_level reset search_path;
alter function public.level_title reset search_path;
