-- Rollback of 0031: back to 2..1024 and exactly 2 players for the quick start.
create or replace function public.create_tournament(p_game text, p_name text, p_max integer)
returns uuid language plpgsql security definer set search_path to '' as $$
declare v_id uuid;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if p_game not in ('efootball','fcmobile','pubg','freefire','sport') then raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(trim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    if p_max is null or p_max < 2 or p_max > 1024 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    insert into public.tournaments (game, name, status, max_participants, created_by)
    values (p_game, trim(p_name), 'open', p_max, (select auth.uid())) returning id into v_id;
    perform public.log_audit('create_tournament', 'tournaments', v_id::text, jsonb_build_object('game', p_game, 'max', p_max));
    return v_id;
end; $$;

create or replace function public.update_tournament(p_id uuid, p_name text, p_max integer)
returns void language plpgsql security definer set search_path to '' as $$
declare v_status text; v_count int;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select status into v_status from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if p_name is null or char_length(trim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_id;
    if p_max is null or p_max < 2 or p_max > 1024 or p_max < v_count then raise exception 'invalid size' using errcode = 'P0001'; end if;
    update public.tournaments set name = trim(p_name), max_participants = p_max where id = p_id;
    perform public.log_audit('update_tournament', 'tournaments', p_id::text);
end; $$;

create or replace function public.start_tournament_now(p_tournament uuid)
returns uuid language plpgsql security definer set search_path to '' as $$
declare t public.tournaments%rowtype; n int; v_match uuid;
begin
    if not public.is_staff() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = p_tournament for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    select count(*) into n from public.tournament_participants where tournament_id = p_tournament;
    if n <> 2 then raise exception 'exactly 2 participants required' using errcode = 'P0001'; end if;
    perform set_config('app.quick_start', 'on', true);
    perform public._generate_bracket(p_tournament);
    update public.matches
       set referee_id = (select auth.uid()), scheduled_at = now(), started_at = now(), status = 'live'
     where tournament_id = p_tournament and round = 1 and match_index = 1
    returning id into v_match;
    perform set_config('app.quick_start', 'off', true);
    perform public.log_audit('start_tournament_now', 'tournaments', p_tournament::text, jsonb_build_object('match', v_match));
    return v_match;
end; $$;
