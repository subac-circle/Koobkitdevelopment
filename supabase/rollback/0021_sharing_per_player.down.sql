-- Rollback of 0021: restores the single-flag set_match_sharing exactly and drops the new objects.
drop trigger if exists matches_clear_sharers_trg on public.matches;
drop function if exists public._clear_match_sharers();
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
drop table if exists public.match_sharers;
