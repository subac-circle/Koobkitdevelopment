-- 0090: safe hardening from Supabase advisors (no data change, no behaviour change for the app)
-- 1) trigger-only SECURITY DEFINER functions must not be callable through /rest/v1/rpc
revoke execute on function public._notify_start_watchers() from public, anon, authenticated;
revoke execute on function public.tg_enforce_plan_limits() from public, anon, authenticated;
-- 2) pin search_path on pure helper functions
alter function public.rating_tier set search_path = public;
alter function public.player_level set search_path = public;
alter function public.level_title set search_path = public;
