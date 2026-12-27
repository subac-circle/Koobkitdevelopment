-- Z3: moderators (co-referees chosen by the organizer) + registration open/closed switch.

create table if not exists public.tournament_moderators (
    tournament_id uuid not null references public.tournaments(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    added_by uuid references public.profiles(id) on delete set null,
    created_at timestamptz not null default now(),
    primary key (tournament_id, user_id)
);
alter table public.tournament_moderators enable row level security;
-- a moderator sees only his own rows; the organizer lists them through organizer_moderators() (avoids RLS recursion)
drop policy if exists tm_select_self on public.tournament_moderators;
create policy tm_select_self on public.tournament_moderators for select to authenticated
    using (user_id = (select auth.uid()));
revoke all on public.tournament_moderators from anon, authenticated;
grant select on public.tournament_moderators to authenticated;

alter table public.tournaments add column if not exists registration_closed boolean not null default false;

-- moderators run matches like the organizer-referee does
create or replace function public.can_run_tournament(p_tournament uuid)
returns boolean language sql stable security definer set search_path to '' as $f$
    select public.is_staff() or exists (
        select 1 from public.tournaments t
         where t.id = p_tournament and t.created_by = (select auth.uid()) and t.organizer_is_referee
    ) or exists (
        select 1 from public.tournament_moderators m
         where m.tournament_id = p_tournament and m.user_id = (select auth.uid())
    );
$f$;

-- a moderator must still see a PRIVATE tournament
drop policy if exists tournaments_select on public.tournaments;
create policy tournaments_select on public.tournaments for select using (
    ((deleted_at is null) or is_owner())
    and ((status <> 'draft') or is_owner())
    and (
        (visibility = 'public')
        or (created_by = (select auth.uid()))
        or is_staff()
        or exists (select 1 from public.tournament_moderators m
                    where m.tournament_id = tournaments.id and m.user_id = (select auth.uid()))
        or exists (select 1 from public.tournament_participants tp
                     left join public.sport_teams st on st.id = tp.team_id
                    where tp.tournament_id = tournaments.id
                      and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid())))
    )
);

-- closed registration blocks every way of joining (join, invite code, accepting a request)
create or replace function public._block_closed_registration()
returns trigger language plpgsql security definer set search_path = '' as $f$
begin
    if exists (select 1 from public.tournaments where id = new.tournament_id and registration_closed) then
        raise exception 'registration closed' using errcode = 'P0001';
    end if;
    return new;
end $f$;
revoke all on function public._block_closed_registration() from public, anon, authenticated;
drop trigger if exists tp_block_closed on public.tournament_participants;
create trigger tp_block_closed before insert on public.tournament_participants
    for each row execute function public._block_closed_registration();
drop trigger if exists tjr_block_closed on public.tournament_join_requests;
create trigger tjr_block_closed before insert on public.tournament_join_requests
    for each row execute function public._block_closed_registration();

create or replace function public.organizer_set_registration(p_tournament uuid, p_closed boolean)
returns void language plpgsql security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into t from public.tournaments where id = p_tournament;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    update public.tournaments set registration_closed = coalesce(p_closed, false) where id = p_tournament;
    perform public.log_audit('organizer_set_registration', 'tournaments', p_tournament::text,
        jsonb_build_object('closed', coalesce(p_closed, false)));
end $f$;

create or replace function public.organizer_add_moderator(p_tournament uuid, p_query text)
returns text language plpgsql security definer set search_path = '' as $f$
declare
    v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
    q text := lower(btrim(coalesce(p_query, ''))); n int; v_user uuid; v_name text;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into t from public.tournaments where id = p_tournament;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if t.status not in ('open', 'ongoing') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if char_length(q) < 2 then raise exception 'user not found' using errcode = 'P0001'; end if;

    select count(*) into n from public.profiles where lower(email) = q;
    if n = 1 then
        select id, display_name into v_user, v_name from public.profiles where lower(email) = q;
    else
        select count(*) into n from public.profiles where lower(display_name) = q;
        if n = 0 then raise exception 'user not found' using errcode = 'P0001'; end if;
        if n > 1 then raise exception 'several users match' using errcode = 'P0001'; end if;
        select id, display_name into v_user, v_name from public.profiles where lower(display_name) = q;
    end if;
    if v_user = t.created_by then raise exception 'cannot add yourself' using errcode = 'P0001'; end if;
    if (select count(*) from public.tournament_moderators where tournament_id = p_tournament) >= 5
       and not exists (select 1 from public.tournament_moderators where tournament_id = p_tournament and user_id = v_user) then
        raise exception 'too many moderators' using errcode = 'P0001'; end if;
    insert into public.tournament_moderators (tournament_id, user_id, added_by)
    values (p_tournament, v_user, v_uid) on conflict do nothing;
    perform public.log_audit('organizer_add_moderator', 'tournaments', p_tournament::text,
        jsonb_build_object('user', v_user));
    return coalesce(v_name, '?');
end $f$;

create or replace function public.organizer_remove_moderator(p_tournament uuid, p_user uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid()); v_by uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_by into v_by from public.tournaments where id = p_tournament;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    delete from public.tournament_moderators where tournament_id = p_tournament and user_id = p_user;
    perform public.log_audit('organizer_remove_moderator', 'tournaments', p_tournament::text,
        jsonb_build_object('user', p_user));
end $f$;

create or replace function public.organizer_moderators(p_tournament uuid)
returns table(user_id uuid, name text) language plpgsql stable security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid()); v_by uuid;
begin
    select created_by into v_by from public.tournaments where id = p_tournament;
    if v_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    return query
        select m.user_id, coalesce(p.display_name, p.email, '?')
          from public.tournament_moderators m join public.profiles p on p.id = m.user_id
         where m.tournament_id = p_tournament order by m.created_at;
end $f$;

revoke all on function public.organizer_set_registration(uuid, boolean), public.organizer_add_moderator(uuid, text),
    public.organizer_remove_moderator(uuid, uuid), public.organizer_moderators(uuid) from public, anon;
grant execute on function public.organizer_set_registration(uuid, boolean), public.organizer_add_moderator(uuid, text),
    public.organizer_remove_moderator(uuid, uuid), public.organizer_moderators(uuid) to authenticated;

-- the list shows the switch (new column at the END; security_invoker must be set again after replacing a view)
create or replace view public.tournaments_overview as
 SELECT id, game, name, description, format, status, starts_at, max_participants, created_at,
    (( SELECT count(*) FROM tournament_participants tp WHERE tp.tournament_id = t.id))::integer AS participant_count,
    (EXISTS ( SELECT 1 FROM tournament_participants tp LEFT JOIN sport_teams st ON st.id = tp.team_id
              WHERE tp.tournament_id = t.id AND (tp.user_id = (SELECT auth.uid()) OR st.owner_id = (SELECT auth.uid())))) AS joined_by_me,
    platform, match_format, region, rules, entry_type, entry_fee_cents, currency, prize_text,
    sponsor_name, sponsor_details, created_by AS organizer_id, organizer_is_referee,
    visibility, requires_approval,
    (SELECT r.status FROM tournament_join_requests r WHERE r.tournament_id = t.id AND r.user_id = (SELECT auth.uid())) AS my_request_status,
    (CASE WHEN t.created_by = (SELECT auth.uid())
          THEN (SELECT count(*) FROM tournament_join_requests r WHERE r.tournament_id = t.id AND r.status = 'pending')
          ELSE 0 END)::integer AS pending_requests,
    rr_legs, registration_closed
   FROM tournaments t
  WHERE (status <> 'draft' OR is_owner())
    AND NOT EXISTS (SELECT 1 FROM tournament_hidden h WHERE h.tournament_id = t.id AND h.user_id = (SELECT auth.uid()));
alter view public.tournaments_overview set (security_invoker = true);
