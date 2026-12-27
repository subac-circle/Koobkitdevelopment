-- gerony - 0027_live_goals_staff_view.sql  (phase 5s)
-- 1) Staff (owner/referee) see every LIVE match in the Live tab, even before anybody shares
--    (other users still see a match only while somebody shares). View gets: home_score, away_score, sharing, live_mode.
-- 2) add_match_goal(): staff add / remove a goal DURING the match (live score). The final result is still
--    written by the existing finish flow. Score updates do not trigger notifications (only status changes do).
-- Deploy order: 0024 first (or alone). Do NOT deploy 0024 after 0027 (its smaller view would fail to replace this one).
-- Rollback: supabase/rollback/0027_live_goals_staff_view.down.sql

create or replace function public.live_mode_of(p_game text) returns text
language sql immutable set search_path = '' as $$
    select case when p_game = 'sport' then 'physical_sport_camera' else 'esports_screen_share' end;
$$;
revoke all on function public.live_mode_of(text) from public, anon;
grant execute on function public.live_mode_of(text) to authenticated;

create or replace view public.live_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.started_at,
       he.name as home_name, ae.name as away_name,
       public.live_mode_of(t.game) as live_mode,
       m.home_score, m.away_score, m.sharing
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.status = 'live' and m.is_bye = false and (m.sharing or public.is_staff());
alter view public.live_matches set (security_invoker = true);
revoke all on public.live_matches from anon, authenticated;
grant select on public.live_matches to authenticated;

create or replace function public.add_match_goal(p_match uuid, p_side text, p_delta int default 1)
returns table (home int, away int)
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    if (select auth.uid()) is null or not public.is_staff() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if p_side not in ('home', 'away') or p_delta not in (1, -1) then
        raise exception 'bad argument' using errcode = 'P0001'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;

    if p_side = 'home' then
        update public.matches set home_score = greatest(0, coalesce(home_score, 0) + p_delta) where id = p_match;
    else
        update public.matches set away_score = greatest(0, coalesce(away_score, 0) + p_delta) where id = p_match;
    end if;
    return query select coalesce(x.home_score, 0), coalesce(x.away_score, 0) from public.matches x where x.id = p_match;
end $$;
revoke all on function public.add_match_goal(uuid, text, int) from public, anon;
grant execute on function public.add_match_goal(uuid, text, int) to authenticated;
