-- egerony - 0006_live_games.sql
-- The Live tab shows only tournament matches that are LIVE and whose player is sharing the screen.
alter table public.matches add column sharing boolean not null default false;

create or replace function public.matches_clear_sharing()
returns trigger language plpgsql set search_path = '' as $$
begin
    if new.status <> 'live' then new.sharing := false; end if;
    return new;
end; $$;
create trigger matches_clear_sharing_trg
    before update on public.matches
    for each row execute function public.matches_clear_sharing();

-- A player of the match (or the admin) reports that screen sharing started/stopped.
create or replace function public.set_match_sharing(p_match uuid, p_sharing boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if not (public.is_owner() or exists (select 1 from public.my_matches mm where mm.id = p_match)) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    update public.matches set sharing = p_sharing where id = p_match;
end; $$;
revoke all on function public.set_match_sharing(uuid, boolean) from public, anon;
grant execute on function public.set_match_sharing(uuid, boolean) to authenticated;

create or replace view public.live_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.started_at,
       he.name as home_name, ae.name as away_name
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.status = 'live' and m.sharing and m.is_bye = false;
revoke all on public.live_matches from anon, authenticated;
grant select on public.live_matches to authenticated;
