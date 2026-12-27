-- gerony - 0030_live_visible_to_players.sql  (phase 5u)  DEPLOYED 2026-10-25 (after a rolled-back test)
-- MatchSquater-style Live tab: a player sees his own LIVE match in the Live tab as soon as it is LIVE
-- (so he can start sharing from there). Staff too. Everybody else sees a match only while somebody shares.
create or replace view public.live_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.started_at,
       he.name as home_name, ae.name as away_name,
       public.live_mode_of(t.game) as live_mode,
       m.home_score, m.away_score, m.sharing
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.status = 'live' and m.is_bye = false
  and (m.sharing or public.is_staff() or exists (select 1 from public.my_matches mm where mm.id = m.id));
alter view public.live_matches set (security_invoker = true);
revoke all on public.live_matches from anon, authenticated;
grant select on public.live_matches to authenticated;
