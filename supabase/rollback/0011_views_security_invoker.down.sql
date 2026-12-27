alter view public.live_matches set (security_invoker = false);
alter view public.my_matches set (security_invoker = false);
alter view public.referee_matches set (security_invoker = false);
alter view public.tournament_bracket set (security_invoker = false);
alter view public.tournaments_overview set (security_invoker = false);
drop policy if exists tp_select_auth on public.tournament_participants;
revoke select on public.tournament_participants from authenticated;
