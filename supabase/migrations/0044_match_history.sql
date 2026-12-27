-- gerony - 0044_match_history.sql
-- History of finished matches for the app (Menu > History and Tournaments > Dhammaaday):
-- result, winner, start / end time, duration and the two competitors' pictures (for the "completed" poster).
-- A NEW view: nothing existing is changed. Same visibility as tournament_bracket (matches_select = true).
create or replace view public.match_history as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round,
       m.home_score, m.away_score,
       he.name as home_name, ae.name as away_name,
       he.photo_url as home_photo, ae.photo_url as away_photo,
       we.name as winner_name,
       m.started_at, m.finished_at,
       case when m.started_at is not null and m.finished_at is not null
            then greatest(0, extract(epoch from (m.finished_at - m.started_at))::int) end as duration_seconds,
       exists (
           select 1 from public.tournament_participants tp
           left join public.sport_teams st on st.id = tp.team_id
           where tp.id in (m.home_participant_id, m.away_participant_id)
             and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
       ) as is_mine,
       (m.winner_participant_id is not null and m.winner_participant_id in (
           select tp.id from public.tournament_participants tp
           left join public.sport_teams st on st.id = tp.team_id
           where tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid())
       )) as i_won
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
left join public.tournament_entries we on we.id = m.winner_participant_id
where m.status = 'finished' and m.is_bye = false;

alter view public.match_history set (security_invoker = true);
revoke all on public.match_history from anon, authenticated;
grant select on public.match_history to authenticated;
