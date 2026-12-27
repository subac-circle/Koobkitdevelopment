-- egerony - 0005_matches_admin.sql
-- Match lifecycle (schedule -> live -> result), brackets with byes for ANY player count,
-- tournament edit/delete, history of reschedules, views for users and referees.

alter table public.matches
    add column scheduled_at timestamptz,
    add column referee_id   uuid references auth.users (id) on delete set null,
    add column started_at   timestamptz,
    add column finished_at  timestamptz,
    add column is_bye       boolean not null default false;

alter table public.matches drop constraint if exists matches_status_check;
alter table public.matches add constraint matches_status_check
    check (status in ('pending','ready','scheduled','live','finished','cancelled'));
create index matches_referee_idx on public.matches (referee_id) where referee_id is not null;

create table public.match_schedule_history (
    id               bigint generated always as identity primary key,
    match_id         uuid not null references public.matches (id) on delete cascade,
    old_scheduled_at timestamptz,
    new_scheduled_at timestamptz not null,
    changed_by       uuid references auth.users (id) on delete set null,
    created_at       timestamptz not null default now()
);
alter table public.match_schedule_history enable row level security;
create policy "msh_select_staff" on public.match_schedule_history for select to authenticated
    using (public.is_staff());
revoke all on public.match_schedule_history from anon, authenticated;
grant select on public.match_schedule_history to authenticated;

-- Winner moves to the next round (or the tournament finishes after the final).
create or replace function public._advance_winner(p_match uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match;
    if m.next_match_id is null then
        update public.tournaments set status = 'finished' where id = m.tournament_id;
        return;
    end if;
    if m.next_slot = 'home' then
        update public.matches set home_participant_id = m.winner_participant_id where id = m.next_match_id;
    else
        update public.matches set away_participant_id = m.winner_participant_id where id = m.next_match_id;
    end if;
    update public.matches set status = 'ready'
     where id = m.next_match_id and status = 'pending'
       and home_participant_id is not null and away_participant_id is not null;
end; $$;

-- Knockout bracket for any number of participants >= 2 (extra slots become byes).
create or replace function public._generate_bracket(p_tournament uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    parts    uuid[];
    n        int;
    size     int := 2;
    rounds   int := 1;
    byes     int;
    idx      int := 1;
    prev_ids uuid[] := '{}';
    cur_ids  uuid[];
    new_id   uuid;
    bye_id   uuid;
begin
    if not exists (select 1 from public.tournaments where id = p_tournament and status = 'open') then
        raise exception 'tournament must be open' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.matches where tournament_id = p_tournament) then
        raise exception 'bracket already exists' using errcode = 'P0001';
    end if;

    select coalesce(array_agg(id order by random()), '{}') into parts
      from public.tournament_participants where tournament_id = p_tournament;
    n := coalesce(array_length(parts, 1), 0);
    if n < 2 then
        raise exception 'at least 2 participants required' using errcode = 'P0001';
    end if;

    while size < n loop
        size := size * 2;
        rounds := rounds + 1;
    end loop;
    byes := size - n;

    for r in reverse rounds..1 loop
        cur_ids := '{}';
        for i in 1..(size >> r) loop
            new_id := gen_random_uuid();
            insert into public.matches (id, tournament_id, round, match_index, next_match_id, next_slot)
            values (
                new_id, p_tournament, r, i,
                case when r = rounds then null else prev_ids[(i + 1) / 2] end,
                case when r = rounds then null when i % 2 = 1 then 'home' else 'away' end
            );
            cur_ids := cur_ids || new_id;
        end loop;
        prev_ids := cur_ids;
    end loop;

    for i in 1..(size / 2) loop
        if i <= byes then
            update public.matches
               set home_participant_id = parts[idx], winner_participant_id = parts[idx],
                   is_bye = true, status = 'finished'
             where tournament_id = p_tournament and round = 1 and match_index = i;
            idx := idx + 1;
        else
            update public.matches
               set home_participant_id = parts[idx], away_participant_id = parts[idx + 1], status = 'ready'
             where tournament_id = p_tournament and round = 1 and match_index = i;
            idx := idx + 2;
        end if;
    end loop;

    for bye_id in select id from public.matches where tournament_id = p_tournament and is_bye loop
        perform public._advance_winner(bye_id);
    end loop;

    update public.tournaments set status = 'ongoing' where id = p_tournament;
end; $$;

-- Owner: set time + referee (also used to reschedule; every time change is logged).
create or replace function public.schedule_match(p_match uuid, p_scheduled_at timestamptz, p_referee uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status not in ('ready','scheduled') then
        raise exception 'match cannot be scheduled' using errcode = 'P0001'; end if;
    if p_scheduled_at is null then raise exception 'time required' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.profiles where id = p_referee and role in ('referee','owner')) then
        raise exception 'invalid referee' using errcode = 'P0001'; end if;

    if m.scheduled_at is not null and m.scheduled_at <> p_scheduled_at then
        insert into public.match_schedule_history (match_id, old_scheduled_at, new_scheduled_at, changed_by)
        values (p_match, m.scheduled_at, p_scheduled_at, (select auth.uid()));
    end if;
    update public.matches
       set scheduled_at = p_scheduled_at, referee_id = p_referee, status = 'scheduled'
     where id = p_match;
    perform public.log_audit('schedule_match', 'matches', p_match::text,
        jsonb_build_object('at', p_scheduled_at, 'referee', p_referee));
end; $$;

create or replace function public.start_match(p_match uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not (public.is_owner() or m.referee_id = (select auth.uid())) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status <> 'scheduled' then raise exception 'match not scheduled' using errcode = 'P0001'; end if;
    update public.matches set status = 'live', started_at = now() where id = p_match;
    perform public.log_audit('start_match', 'matches', p_match::text);
end; $$;

-- Referee/Owner publishes the result: the winner is "Finished", the other player "Failed".
create or replace function public.publish_result(
    p_match uuid, p_winner uuid, p_home_score int default null, p_away_score int default null)
returns void language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not (public.is_owner() or m.referee_id = (select auth.uid())) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_winner is distinct from m.home_participant_id and p_winner is distinct from m.away_participant_id then
        raise exception 'winner must be a participant' using errcode = 'P0001'; end if;
    if coalesce(p_home_score, 0) < 0 or coalesce(p_away_score, 0) < 0 then
        raise exception 'invalid score' using errcode = 'P0001'; end if;

    update public.matches
       set winner_participant_id = p_winner, home_score = p_home_score, away_score = p_away_score,
           status = 'finished', finished_at = now()
     where id = p_match;
    perform public._advance_winner(p_match);
    perform public.log_audit('publish_result', 'matches', p_match::text,
        jsonb_build_object('winner', p_winner, 'home', p_home_score, 'away', p_away_score));
end; $$;

create or replace function public.update_tournament(p_id uuid, p_name text, p_max int)
returns void language plpgsql security definer set search_path = '' as $$
declare v_status text; v_count int;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select status into v_status from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if p_name is null or char_length(trim(p_name)) not between 2 and 80 then
        raise exception 'invalid name' using errcode = 'P0001'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_id;
    if p_max is null or p_max < 2 or p_max > 1024 or p_max < v_count then
        raise exception 'invalid size' using errcode = 'P0001'; end if;
    update public.tournaments set name = trim(p_name), max_participants = p_max where id = p_id;
    perform public.log_audit('update_tournament', 'tournaments', p_id::text);
end; $$;

create or replace function public.delete_tournament(p_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    delete from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    perform public.log_audit('delete_tournament', 'tournaments', p_id::text);
end; $$;

-- Views
create or replace view public.tournament_bracket as
select m.id, m.tournament_id, m.round, m.match_index, m.status,
       m.home_score, m.away_score,
       m.home_participant_id, m.away_participant_id, m.winner_participant_id,
       he.name as home_name, ae.name as away_name,
       m.scheduled_at, m.is_bye, m.referee_id
from public.matches m
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id;

create or replace view public.my_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.status, m.scheduled_at,
       m.home_score, m.away_score, he.name as home_name, ae.name as away_name,
       (m.winner_participant_id is not null and m.winner_participant_id in (
            select tp.id from public.tournament_participants tp
            left join public.sport_teams st on st.id = tp.team_id
            where tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid())
       )) as i_won
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.is_bye = false
  and exists (
      select 1 from public.tournament_participants tp
      left join public.sport_teams st on st.id = tp.team_id
      where tp.id in (m.home_participant_id, m.away_participant_id)
        and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
  );

create or replace view public.referee_matches as
select m.id, m.tournament_id, t.name as tournament_name, t.game, m.round, m.status, m.scheduled_at,
       m.home_participant_id, m.away_participant_id, he.name as home_name, ae.name as away_name
from public.matches m
join public.tournaments t on t.id = m.tournament_id
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id
where m.referee_id = (select auth.uid()) and m.status in ('scheduled','live','finished');

-- Privileges
revoke all on public.my_matches, public.referee_matches from anon, authenticated;
grant select on public.my_matches, public.referee_matches to authenticated;
revoke all on function public._advance_winner(uuid) from public, anon, authenticated;
revoke all on function public.schedule_match(uuid, timestamptz, uuid) from public, anon;
revoke all on function public.start_match(uuid) from public, anon;
revoke all on function public.publish_result(uuid, uuid, int, int) from public, anon;
revoke all on function public.update_tournament(uuid, text, int) from public, anon;
revoke all on function public.delete_tournament(uuid) from public, anon;
grant execute on function public.schedule_match(uuid, timestamptz, uuid) to authenticated;
grant execute on function public.start_match(uuid) to authenticated;
grant execute on function public.publish_result(uuid, uuid, int, int) to authenticated;
grant execute on function public.update_tournament(uuid, text, int) to authenticated;
grant execute on function public.delete_tournament(uuid) to authenticated;
