-- 0011: 5 views -> security_invoker (applied to production 2026-10-18).
-- public_profiles & tournament_entries stay SECURITY DEFINER on purpose:
-- they expose only safe columns (name/photo) from tables holding email/phone.
grant select on public.tournament_participants to authenticated;
drop policy if exists tp_select_auth on public.tournament_participants;
create policy tp_select_auth on public.tournament_participants for select to authenticated using (true);
alter view public.live_matches set (security_invoker = true);
alter view public.my_matches set (security_invoker = true);
alter view public.referee_matches set (security_invoker = true);
alter view public.tournament_bracket set (security_invoker = true);
alter view public.tournaments_overview set (security_invoker = true);
