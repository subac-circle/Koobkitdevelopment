-- gerony - 0049_organizer.sql  (Z1: every user can organize a tournament)
-- Until now only the owner could create a tournament. Now any signed-in user can, with limits; the creator is the
-- ORGANIZER of that tournament (tournaments.created_by, already there). The organizer can edit and stop OWN tournament.
-- The organizer chooses at creation: "I am the referee" (organizer_is_referee = true) or not (then Gerony staff run the matches).
-- public.can_run_tournament(id) = staff OR (organizer AND organizer_is_referee). It is added here but the 16 match/live functions
-- still use is_staff(): switching them over is phase Z1b.
-- Everything is ADDITIVE: new function names, the view gets one new column at the END, old functions untouched.
-- Rollback: supabase/rollback/0049_organizer.down.sql

alter table public.tournaments add column if not exists organizer_is_referee boolean not null default false;

create or replace view public.tournaments_overview as
 select t.id, t.game, t.name, t.description, t.format, t.status, t.starts_at, t.max_participants, t.created_at,
        (select count(*) from public.tournament_participants tp where tp.tournament_id = t.id)::integer as participant_count,
        exists (
            select 1 from public.tournament_participants tp
            left join public.sport_teams st on st.id = tp.team_id
            where tp.tournament_id = t.id and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
        ) as joined_by_me,
        t.platform, t.match_format, t.region, t.rules, t.entry_type, t.entry_fee_cents, t.currency,
        t.prize_text, t.sponsor_name, t.sponsor_details,
        t.created_by as organizer_id, t.organizer_is_referee
   from public.tournaments t
  where t.status <> 'draft' or public.is_owner();
alter view public.tournaments_overview set (security_invoker = true);

-- ---------------------------------------------------------------- organizer: create (free, digital games)
create or replace function public.organizer_create_tournament(
    p_game text, p_name text, p_max int,
    p_description text default null, p_match_format text default 'best_of_1', p_region text default 'open',
    p_rules text default null, p_prize_text text default null,
    p_sponsor_name text default null, p_sponsor_details text default null, p_i_am_referee boolean default true
) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_id uuid;
    v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
    v_created timestamptz;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_at into v_created from public.profiles where id = v_uid;
    if not found then raise exception 'profile not found' using errcode = 'P0002'; end if;

    -- staff are not limited; everybody else: account >= 1 hour old, <= 3 open tournaments, <= 5 new per 24 h
    if not public.is_staff() then
        if v_created > now() - interval '1 hour' then raise exception 'account too new' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournaments
             where created_by = v_uid and status in ('open', 'ongoing')) >= 3 then
            raise exception 'too many open tournaments' using errcode = 'P0001';
        end if;
        if (select count(*) from public.tournaments
             where created_by = v_uid and created_at > now() - interval '24 hours') >= 5 then
            raise exception 'daily limit reached' using errcode = 'P0001';
        end if;
        if p_max is null or p_max < 2 or p_max > 128 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    else
        if p_max is null or p_max < 1 or p_max > 1024 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    end if;

    -- Sports tournaments need registered teams (owner only for now)
    if p_game not in ('efootball','fcmobile','pubg','freefire') then raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(btrim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    if p_match_format not in ('best_of_1','best_of_3','best_of_5','best_of_7') then raise exception 'invalid match format' using errcode = 'P0001'; end if;
    if char_length(v_region) not between 2 and 40 then raise exception 'invalid region' using errcode = 'P0001'; end if;
    if char_length(coalesce(p_description, '')) > 1000 or char_length(coalesce(p_rules, '')) > 4000
       or char_length(coalesce(p_prize_text, '')) > 200 or char_length(coalesce(p_sponsor_name, '')) > 80
       or char_length(coalesce(p_sponsor_details, '')) > 1000 then
        raise exception 'text too long' using errcode = 'P0001';
    end if;

    insert into public.tournaments (game, name, description, status, max_participants, created_by,
                                    match_format, region, rules, prize_text, sponsor_name, sponsor_details, organizer_is_referee)
    values (p_game, btrim(p_name), nullif(btrim(coalesce(p_description, '')), ''), 'open', p_max, v_uid,
            p_match_format, v_region, nullif(btrim(coalesce(p_rules, '')), ''), nullif(btrim(coalesce(p_prize_text, '')), ''),
            nullif(btrim(coalesce(p_sponsor_name, '')), ''), nullif(btrim(coalesce(p_sponsor_details, '')), ''),
            coalesce(p_i_am_referee, true))
    returning id into v_id;

    perform public.log_audit('organizer_create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max, 'match_format', p_match_format, 'region', v_region, 'referee', coalesce(p_i_am_referee, true)));
    return v_id;
end $$;
revoke all on function public.organizer_create_tournament(text, text, int, text, text, text, text, text, text, text, boolean) from public, anon;
grant execute on function public.organizer_create_tournament(text, text, int, text, text, text, text, text, text, text, boolean) to authenticated;

-- ---------------------------------------------------------------- organizer: edit OWN open tournament
create or replace function public.organizer_update_tournament(
    p_id uuid, p_name text, p_max int, p_description text, p_match_format text, p_region text,
    p_rules text, p_prize_text text, p_sponsor_name text, p_sponsor_details text, p_i_am_referee boolean
) returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_status text; v_by uuid; v_count int;
    v_cap int := case when public.is_owner() then 1024 else 128 end;
    v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select status, created_by into v_status, v_by from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if v_status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if p_name is null or char_length(btrim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_id;
    if p_max is null or p_max < 2 or p_max > v_cap or p_max < v_count then
        raise exception 'invalid size' using errcode = 'P0001';
    end if;
    if p_match_format not in ('best_of_1','best_of_3','best_of_5','best_of_7') then raise exception 'invalid match format' using errcode = 'P0001'; end if;
    if char_length(v_region) not between 2 and 40 then raise exception 'invalid region' using errcode = 'P0001'; end if;
    if char_length(coalesce(p_description, '')) > 1000 or char_length(coalesce(p_rules, '')) > 4000
       or char_length(coalesce(p_prize_text, '')) > 200 or char_length(coalesce(p_sponsor_name, '')) > 80
       or char_length(coalesce(p_sponsor_details, '')) > 1000 then
        raise exception 'text too long' using errcode = 'P0001';
    end if;

    update public.tournaments set
        name = btrim(p_name), max_participants = p_max,
        description = nullif(btrim(coalesce(p_description, '')), ''),
        match_format = p_match_format, region = v_region,
        rules = nullif(btrim(coalesce(p_rules, '')), ''),
        prize_text = nullif(btrim(coalesce(p_prize_text, '')), ''),
        sponsor_name = nullif(btrim(coalesce(p_sponsor_name, '')), ''),
        sponsor_details = nullif(btrim(coalesce(p_sponsor_details, '')), ''),
        organizer_is_referee = coalesce(p_i_am_referee, organizer_is_referee)
    where id = p_id;
    perform public.log_audit('organizer_update_tournament', 'tournaments', p_id::text);
end $$;
revoke all on function public.organizer_update_tournament(uuid, text, int, text, text, text, text, text, text, text, boolean) from public, anon;
grant execute on function public.organizer_update_tournament(uuid, text, int, text, text, text, text, text, text, text, boolean) to authenticated;

-- ---------------------------------------------------------------- organizer: stop OWN tournament
create or replace function public.organizer_cancel_tournament(p_id uuid)
returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_by uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_by into v_by from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.tournaments set status = 'cancelled' where id = p_id and status in ('open', 'ongoing');
    if not found then raise exception 'tournament cannot be stopped' using errcode = 'P0001'; end if;
    update public.matches set status = 'cancelled'
     where tournament_id = p_id and status in ('pending', 'ready', 'scheduled', 'live');
    perform public.log_audit('organizer_cancel_tournament', 'tournaments', p_id::text);
end $$;
revoke all on function public.organizer_cancel_tournament(uuid) from public, anon;
grant execute on function public.organizer_cancel_tournament(uuid) to authenticated;

-- ---------------------------------------------------------------- may this user run matches of this tournament?
create or replace function public.can_run_tournament(p_tournament uuid)
returns boolean
language sql stable security definer set search_path = '' as $$
    select public.is_staff() or exists (
        select 1 from public.tournaments t
         where t.id = p_tournament and t.created_by = (select auth.uid()) and t.organizer_is_referee
    );
$$;
revoke all on function public.can_run_tournament(uuid) from public, anon;
grant execute on function public.can_run_tournament(uuid) to authenticated;
