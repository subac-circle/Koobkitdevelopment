-- gerony - 0021_sharing_per_player.sql
-- Phase 4: screen sharing is tracked PER PLAYER. Before, `matches.sharing` was one flag: when one of
-- the two players stopped, the match vanished from the Live tab even if the other still shared.
-- Also: the referee gets a notification when a player stops sharing. Same RPC signature (old APKs keep working).

create table if not exists public.match_sharers (
    match_id uuid not null references public.matches (id) on delete cascade,
    user_id  uuid not null references auth.users (id) on delete cascade,
    since    timestamptz not null default now(),
    primary key (match_id, user_id)
);
alter table public.match_sharers enable row level security;
revoke all on table public.match_sharers from anon, authenticated;   -- RPC-only

create or replace function public.set_match_sharing(p_match uuid, p_sharing boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare
    m public.matches%rowtype;
    v_uid uuid := (select auth.uid());
    v_was boolean; v_name text; v_tname text; v_body text;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if not (public.is_owner() or exists (select 1 from public.my_matches mm where mm.id = p_match)) then
        raise exception 'forbidden' using errcode = '42501'; end if;

    v_was := exists (select 1 from public.match_sharers where match_id = p_match and user_id = v_uid);
    if p_sharing then
        insert into public.match_sharers (match_id, user_id) values (p_match, v_uid) on conflict do nothing;
    else
        delete from public.match_sharers where match_id = p_match and user_id = v_uid;
    end if;
    update public.matches set sharing = exists (select 1 from public.match_sharers where match_id = p_match)
     where id = p_match;

    if v_was and not p_sharing and m.referee_id is not null and m.referee_id <> v_uid then
        select coalesce(username, display_name, 'Ciyaartoy') into v_name from public.profiles where id = v_uid;
        select name into v_tname from public.tournaments where id = m.tournament_id;
        v_body := coalesce(v_tname, '') || ': ' || v_name || ' wuu joojiyay wadaagista shaashadda.';
        if not exists (select 1 from public.notifications
                        where user_id = m.referee_id and match_id = p_match
                          and title = 'Wadaagista way joogsatay' and body = v_body
                          and created_at > now() - interval '60 seconds') then
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (m.referee_id, 'match_live', 'System', 'Wadaagista way joogsatay', v_body, p_match, m.tournament_id);
        end if;
    end if;
end; $$;
revoke all on function public.set_match_sharing(uuid, boolean) from public, anon;
grant execute on function public.set_match_sharing(uuid, boolean) to authenticated;

-- when the match leaves LIVE (finished / cancelled ...) forget who was sharing
create or replace function public._clear_match_sharers() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    delete from public.match_sharers where match_id = new.id;
    return new;
end; $$;
revoke execute on function public._clear_match_sharers() from public, anon, authenticated;
drop trigger if exists matches_clear_sharers_trg on public.matches;
create trigger matches_clear_sharers_trg after update of status on public.matches
    for each row when (old.status = 'live' and new.status is distinct from 'live')
    execute function public._clear_match_sharers();
