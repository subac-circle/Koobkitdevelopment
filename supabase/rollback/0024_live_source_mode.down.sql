-- Rollback of 0024: restores the set_match_sharing that was in production BEFORE 0024 (from '0022_match_camera')
-- and the 0006 live_matches view. The column matches.camera_user_id pre-existed, so it is NOT dropped.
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

create or replace function public.set_match_sharing(p_match uuid, p_sharing boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if not (public.is_staff()
            or m.camera_user_id = (select auth.uid())
            or exists (select 1 from public.my_matches mm where mm.id = p_match)) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    update public.matches set sharing = p_sharing where id = p_match;
end $$;

drop function if exists public.match_live_info(uuid);
drop function if exists public._is_match_coach(uuid, uuid);
drop function if exists public.assign_match_camera(uuid, text);
drop function if exists public.live_mode_of(text);
drop index if exists public.matches_camera_user_idx;
