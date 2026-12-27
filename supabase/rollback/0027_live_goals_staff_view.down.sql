-- Rollback of 0027: back to the Live view that production had before (8 columns, only matches somebody shares).
drop function if exists public.add_match_goal(uuid, text, int);
drop view if exists public.live_matches;
create view public.live_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.started_at,
       he.name as home_name, ae.name as away_name
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.status = 'live' and m.sharing and m.is_bye = false;
alter view public.live_matches set (security_invoker = true);
revoke all on public.live_matches from anon, authenticated;
grant select on public.live_matches to authenticated;
