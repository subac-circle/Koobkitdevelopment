-- egerony - 0003_hardening.sql (applied after 0002)
-- League views read only public data -> run them with the caller's rights.
alter view public.league_fixtures_view set (security_invoker = true);
alter view public.league_standings    set (security_invoker = true);
alter view public.league_top_scorers  set (security_invoker = true);

-- Trigger function must not be callable through the API.
revoke execute on function public.handle_new_user() from public, anon, authenticated;
