-- 0052 Z4: Round Robin and Round Robin + Knockout (groups), standings, draws, "start ready matches".

alter table public.tournaments drop constraint if exists tournaments_format_check;
alter table public.tournaments add constraint tournaments_format_check
  check (format in ('knockout', 'round_robin', 'groups_knockout'));
alter table public.tournaments add column if not exists rr_legs integer not null default 1 check (rr_legs in (1, 2));

alter table public.matches
  add column if not exists stage text not null default 'knockout' check (stage in ('league', 'group', 'knockout')),
  add column if not exists group_no integer;

-- standings (league: group_no null; groups: 1..g)
create or replace function public.tournament_standings(p_tournament uuid)
returns table(group_no integer, participant_id uuid, name text, played integer, won integer, drawn integer,
              lost integer, gf integer, ga integer, gd integer, points integer, rank integer)
language sql stable set search_path = '' as $f$
  with side as (
    select m.group_no, m.home_participant_id as pid, (m.status = 'finished') as fin, m.winner_participant_id as w,
           coalesce(m.home_score, 0) as f, coalesce(m.away_score, 0) as a
      from public.matches m
     where m.tournament_id = p_tournament and m.stage in ('league', 'group') and m.home_participant_id is not null
    union all
    select m.group_no, m.away_participant_id, (m.status = 'finished'), m.winner_participant_id,
           coalesce(m.away_score, 0), coalesce(m.home_score, 0)
      from public.matches m
     where m.tournament_id = p_tournament and m.stage in ('league', 'group') and m.away_participant_id is not null
  ), agg as (
    select s.group_no, s.pid,
           count(*) filter (where s.fin) as played,
           count(*) filter (where s.fin and s.w = s.pid) as won,
           count(*) filter (where s.fin and s.w is null) as drawn,
           count(*) filter (where s.fin and s.w is not null and s.w <> s.pid) as lost,
           coalesce(sum(s.f) filter (where s.fin), 0) as gf,
           coalesce(sum(s.a) filter (where s.fin), 0) as ga
      from side s group by s.group_no, s.pid
  ), ranked as (
    select a.group_no, a.pid, coalesce(e.name, '?') as name, a.played, a.won, a.drawn, a.lost, a.gf, a.ga,
           (a.gf - a.ga) as gd, (a.won * 3 + a.drawn) as points,
           row_number() over (partition by a.group_no
                              order by (a.won * 3 + a.drawn) desc, (a.gf - a.ga) desc, a.gf desc, e.name) as rk
      from agg a left join public.tournament_entries e on e.id = a.pid
  )
  select r.group_no, r.pid, r.name, r.played::integer, r.won::integer, r.drawn::integer, r.lost::integer,
         r.gf::integer, r.ga::integer, r.gd::integer, r.points::integer, r.rk::integer
    from ranked r
   order by r.group_no nulls first, r.rk;
$f$;
revoke all on function public.tournament_standings(uuid) from public, anon;
grant execute on function public.tournament_standings(uuid) to authenticated;

-- round robin schedule (circle method). Round 1 = ready, the others wait for the previous matchday.
create or replace function public._gen_rr(p_t uuid, p_parts uuid[], p_group integer, p_stage text, p_legs integer)
returns void language plpgsql security definer set search_path = '' as $f$
declare arr uuid[] := p_parts; m int; rounds int; leg int; r int; i int; a uuid; b uuid; tmp uuid; rr int; idx int;
begin
    if coalesce(array_length(arr, 1), 0) < 2 then return; end if;
    if array_length(arr, 1) % 2 = 1 then arr := array_append(arr, null::uuid); end if;
    m := array_length(arr, 1);
    rounds := m - 1;
    for leg in 1..p_legs loop
        for r in 1..rounds loop
            for i in 1..(m / 2) loop
                a := arr[i]; b := arr[m + 1 - i];
                if a is not null and b is not null then
                    if (r + i) % 2 = 0 then tmp := a; a := b; b := tmp; end if;
                    if leg = 2 then tmp := a; a := b; b := tmp; end if;
                    rr := (leg - 1) * rounds + r;
                    select coalesce(max(match_index), 0) + 1 into idx
                      from public.matches where tournament_id = p_t and round = rr;
                    insert into public.matches (tournament_id, round, match_index, home_participant_id, away_participant_id,
                                                stage, group_no, status)
                    values (p_t, rr, idx, a, b, p_stage, p_group, case when rr = 1 then 'ready' else 'pending' end);
                end if;
            end loop;
            arr := array_cat(array_append(array[arr[1]], arr[m]), arr[2:m - 1]);
        end loop;
    end loop;
end $f$;
revoke all on function public._gen_rr(uuid, uuid[], integer, text, integer) from public, anon, authenticated;

create or replace function public._generate_league(p_t uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare t public.tournaments%rowtype; parts uuid[]; n int; g int; k int; grp uuid[];
begin
    select * into t from public.tournaments where id = p_t;
    if not found or t.status <> 'open' then raise exception 'tournament must be open' using errcode = 'P0001'; end if;
    if exists (select 1 from public.matches where tournament_id = p_t) then
        raise exception 'bracket already exists' using errcode = 'P0001'; end if;
    select coalesce(array_agg(id order by random()), '{}') into parts
      from public.tournament_participants where tournament_id = p_t;
    n := coalesce(array_length(parts, 1), 0);
    if n < 2 then raise exception 'at least 2 participants required' using errcode = 'P0001'; end if;

    if t.format = 'round_robin' then
        perform public._gen_rr(p_t, parts, null, 'league', t.rr_legs);
    else
        if n < 8 then raise exception 'groups need at least 8 participants' using errcode = 'P0001'; end if;
        g := case when n < 16 then 2 when n < 32 then 4 else 8 end;
        for k in 1..g loop
            grp := array(select parts[i] from generate_subscripts(parts, 1) as i where (i - 1) % g = k - 1 order by i);
            perform public._gen_rr(p_t, grp, k, 'group', t.rr_legs);
        end loop;
    end if;
    update public.tournaments set status = 'ongoing' where id = p_t;
end $f$;

create or replace function public._start_format(p_t uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare f text;
begin
    select format into f from public.tournaments where id = p_t;
    if f = 'knockout' then perform public._generate_bracket(p_t);
    else perform public._generate_league(p_t); end if;
end $f$;
revoke all on function public._generate_league(uuid), public._start_format(uuid) from public, anon, authenticated;

-- knockout after the groups: 2 per group, crossed (A1-B2, C1-D2 ... then B1-A2, D1-C2 ...)
create or replace function public._build_knockout(p_t uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare
    g int; base int; size int; rounds int := 0; k int; p int; i int; rr int;
    w uuid[] := '{}'; r uuid[] := '{}'; homes uuid[] := '{}'; aways uuid[] := '{}';
    prev_ids uuid[] := '{}'; cur_ids uuid[]; new_id uuid;
begin
    select max(group_no) into g from public.matches where tournament_id = p_t and stage = 'group';
    select max(round) into base from public.matches where tournament_id = p_t;
    for k in 1..g loop
        w := array_append(w, (select s.participant_id from public.tournament_standings(p_t) s where s.group_no = k and s.rank = 1));
        r := array_append(r, (select s.participant_id from public.tournament_standings(p_t) s where s.group_no = k and s.rank = 2));
    end loop;
    size := 2 * g;
    i := size; while i > 1 loop rounds := rounds + 1; i := i / 2; end loop;

    for rr in reverse rounds..1 loop
        cur_ids := '{}';
        for i in 1..(size >> rr) loop
            new_id := gen_random_uuid();
            insert into public.matches (id, tournament_id, round, match_index, next_match_id, next_slot, stage)
            values (new_id, p_t, base + rr, i,
                    case when rr = rounds then null else prev_ids[(i + 1) / 2] end,
                    case when rr = rounds then null when i % 2 = 1 then 'home' else 'away' end,
                    'knockout');
            cur_ids := cur_ids || new_id;
        end loop;
        prev_ids := cur_ids;
    end loop;

    for p in 0..(g / 2 - 1) loop
        homes := array_append(homes, w[2 * p + 1]); aways := array_append(aways, r[2 * p + 2]);
    end loop;
    for p in 0..(g / 2 - 1) loop
        homes := array_append(homes, w[2 * p + 2]); aways := array_append(aways, r[2 * p + 1]);
    end loop;
    for i in 1..g loop
        update public.matches set home_participant_id = homes[i], away_participant_id = aways[i], status = 'ready'
         where tournament_id = p_t and round = base + 1 and match_index = i and stage = 'knockout';
    end loop;
end $f$;
revoke all on function public._build_knockout(uuid) from public, anon, authenticated;

create or replace function public._after_league_match(p_t uuid, p_round integer)
returns void language plpgsql security definer set search_path = '' as $f$
declare f text;
begin
    if exists (select 1 from public.matches where tournament_id = p_t and stage in ('league', 'group')
                  and status not in ('finished', 'cancelled')) then
        if not exists (select 1 from public.matches where tournament_id = p_t and stage in ('league', 'group')
                          and round = p_round and status not in ('finished', 'cancelled')) then
            update public.matches set status = 'ready'
             where tournament_id = p_t and stage in ('league', 'group') and round = p_round + 1 and status = 'pending';
        end if;
        return;
    end if;
    select format into f from public.tournaments where id = p_t;
    if f = 'round_robin' then
        update public.tournaments set status = 'finished' where id = p_t;
    elsif not exists (select 1 from public.matches where tournament_id = p_t and stage = 'knockout') then
        perform public._build_knockout(p_t);
    end if;
end $f$;
revoke all on function public._after_league_match(uuid, integer) from public, anon, authenticated;

create or replace function public._advance_winner(p_match uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match;
    if m.stage in ('league', 'group') then
        perform public._after_league_match(m.tournament_id, m.round);
        return;
    end if;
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
end $f$;

-- draws are allowed in league / group matches
create or replace function public.publish_result(p_match uuid, p_winner uuid, p_home_score integer default null, p_away_score integer default null)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype;
begin
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if not public.can_run_tournament(m.tournament_id) then raise exception 'forbidden' using errcode = '42501'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_winner is null then
        if m.stage = 'knockout' or p_home_score is null or p_away_score is null or p_home_score <> p_away_score then
            raise exception 'winner must be a participant' using errcode = 'P0001'; end if;
    elsif p_winner is distinct from m.home_participant_id and p_winner is distinct from m.away_participant_id then
        raise exception 'winner must be a participant' using errcode = 'P0001';
    end if;
    if coalesce(p_home_score, 0) < 0 or coalesce(p_away_score, 0) < 0 then
        raise exception 'invalid score' using errcode = 'P0001'; end if;
    update public.matches
       set winner_participant_id = p_winner, home_score = p_home_score, away_score = p_away_score,
           status = 'finished', finished_at = now()
     where id = p_match;
    perform public._advance_winner(p_match);
    perform public.log_audit('publish_result', 'matches', p_match::text,
        jsonb_build_object('winner', p_winner, 'home', p_home_score, 'away', p_away_score));
end $f$;

create or replace function public.finish_match_by_goals(p_match uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare m public.matches%rowtype; h int; a int; w uuid;
begin
    if (select auth.uid()) is null or not public._can_run_match(p_match) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    h := coalesce(m.home_score, 0); a := coalesce(m.away_score, 0);
    if h = a then
        if m.stage = 'knockout' then raise exception 'tie' using errcode = 'P0001'; end if;
        perform public.publish_result(p_match, null, h, a);
        perform public.log_audit('finish_match_by_goals', 'matches', p_match::text,
            jsonb_build_object('draw', true, 'home', h, 'away', a));
        return;
    end if;
    w := case when h > a then m.home_participant_id else m.away_participant_id end;
    perform public.publish_result(p_match, w, h, a);
    perform public.log_audit('finish_match_by_goals', 'matches', p_match::text,
        jsonb_build_object('winner', w, 'home', h, 'away', a));
end $f$;

-- the "match finished" notification says "draw" when nobody won
do $$
declare d text;
begin
  select pg_get_functiondef('public._notify_match_change()'::regprocedure) into d;
  d := replace(d, 'case when r.participant_id = new.winner_participant_id',
     'case when new.winner_participant_id is null then ''Barbar: ciyaartu waa barbar'' when r.participant_id = new.winner_participant_id');
  execute d;
end $$;

-- start: any format; start every ready match at once
create or replace function public.generate_knockout_bracket(p_tournament uuid)
returns void language plpgsql security definer set search_path to '' as $f$
begin
    if not public.can_run_tournament(p_tournament) then raise exception 'forbidden' using errcode = '42501'; end if;
    perform public._start_format(p_tournament);
    perform public.log_audit('generate_bracket', 'tournaments', p_tournament::text);
end $f$;

create or replace function public.organizer_start_tournament(p_tournament uuid)
returns integer language plpgsql security definer set search_path to '' as $f$
declare t public.tournaments%rowtype; n int; v_started int;
begin
    if (select auth.uid()) is null or not public.can_run_tournament(p_tournament) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into t from public.tournaments where id = p_tournament for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    select count(*) into n from public.tournament_participants where tournament_id = p_tournament;
    if n < 2 then raise exception 'at least 2 participants required' using errcode = 'P0001'; end if;

    perform set_config('app.quick_start', 'on', true);
    perform public._start_format(p_tournament);
    update public.matches
       set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, (select auth.uid()))
     where tournament_id = p_tournament and status = 'ready' and not is_bye
       and home_participant_id is not null and away_participant_id is not null;
    get diagnostics v_started = row_count;
    perform set_config('app.quick_start', 'off', true);

    perform public.log_audit('organizer_start_tournament', 'tournaments', p_tournament::text,
        jsonb_build_object('players', n, 'live', v_started, 'format', t.format));
    return v_started;
end $f$;

create or replace function public.organizer_start_ready_matches(p_tournament uuid)
returns integer language plpgsql security definer set search_path to '' as $f$
declare v int;
begin
    if (select auth.uid()) is null or not public.can_run_tournament(p_tournament) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if not exists (select 1 from public.tournaments where id = p_tournament and status = 'ongoing') then
        raise exception 'tournament not ongoing' using errcode = 'P0001'; end if;
    update public.matches
       set status = 'live', started_at = now(), scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, (select auth.uid()))
     where tournament_id = p_tournament and status in ('ready', 'scheduled') and not is_bye
       and home_participant_id is not null and away_participant_id is not null;
    get diagnostics v = row_count;
    perform public.log_audit('organizer_start_ready_matches', 'tournaments', p_tournament::text, jsonb_build_object('live', v));
    return v;
end $f$;
revoke all on function public.organizer_start_ready_matches(uuid) from public, anon;
grant execute on function public.organizer_start_ready_matches(uuid) to authenticated;

-- organizers choose the format when creating (replaces the 12-argument version)
drop function if exists public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text);
create or replace function public.organizer_create_tournament(
    p_game text, p_name text, p_max integer, p_description text default null,
    p_match_format text default 'best_of_1', p_region text default 'open', p_rules text default null,
    p_prize_text text default null, p_sponsor_name text default null, p_sponsor_details text default null,
    p_i_am_referee boolean default true, p_visibility text default 'public',
    p_format text default 'knockout', p_legs integer default 1)
returns uuid language plpgsql security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    v_id uuid;
    v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
    v_created timestamptz;
    v_vis text := coalesce(p_visibility, 'public');
    v_fmt text := coalesce(p_format, 'knockout');
    v_legs int := coalesce(p_legs, 1);
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_at into v_created from public.profiles where id = v_uid;
    if not found then raise exception 'profile not found' using errcode = 'P0002'; end if;
    if v_vis not in ('public','private') then raise exception 'invalid visibility' using errcode = 'P0001'; end if;
    if v_fmt not in ('knockout','round_robin','groups_knockout') then raise exception 'invalid format' using errcode = 'P0001'; end if;
    if v_legs not in (1, 2) then raise exception 'invalid format' using errcode = 'P0001'; end if;

    if not public.is_staff() then
        if v_created > now() - interval '1 hour' then raise exception 'account too new' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournaments where created_by = v_uid and status in ('open', 'ongoing') and deleted_at is null) >= 3 then
            raise exception 'too many open tournaments' using errcode = 'P0001'; end if;
        if (select count(*) from public.tournaments where created_by = v_uid and created_at > now() - interval '24 hours') >= 5 then
            raise exception 'daily limit reached' using errcode = 'P0001'; end if;
        if p_max is null or p_max < 2 or p_max > 100 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    else
        if p_max is null or p_max < 1 or p_max > 1024 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    end if;
    if v_fmt = 'groups_knockout' and p_max < 8 then raise exception 'groups need at least 8 participants' using errcode = 'P0001'; end if;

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
                                    match_format, region, rules, prize_text, sponsor_name, sponsor_details,
                                    organizer_is_referee, visibility, requires_approval, format, rr_legs)
    values (p_game, btrim(p_name), nullif(btrim(coalesce(p_description, '')), ''), 'open', p_max, v_uid,
            p_match_format, v_region, nullif(btrim(coalesce(p_rules, '')), ''), nullif(btrim(coalesce(p_prize_text, '')), ''),
            nullif(btrim(coalesce(p_sponsor_name, '')), ''), nullif(btrim(coalesce(p_sponsor_details, '')), ''),
            coalesce(p_i_am_referee, true), v_vis, true, v_fmt, case when v_fmt = 'knockout' then 1 else v_legs end)
    returning id into v_id;
    if v_vis = 'private' then
        insert into public.tournament_invites (tournament_id, code) values (v_id, public._new_invite_code());
    end if;
    perform public.log_audit('organizer_create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max, 'visibility', v_vis, 'format', v_fmt, 'legs', v_legs,
                           'referee', coalesce(p_i_am_referee, true)));
    return v_id;
end $f$;
revoke all on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer) from public, anon;
grant execute on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer) to authenticated;

-- views: new columns appended (and security_invoker restored: CREATE OR REPLACE VIEW resets it)
create or replace view public.tournament_bracket as
 SELECT m.id, m.tournament_id, m.round, m.match_index, m.status, m.home_score, m.away_score,
    m.home_participant_id, m.away_participant_id, m.winner_participant_id,
    he.name AS home_name, ae.name AS away_name, m.scheduled_at, m.is_bye, m.referee_id,
    m.stage, m.group_no
   FROM ((matches m
     LEFT JOIN tournament_entries he ON ((he.id = m.home_participant_id)))
     LEFT JOIN tournament_entries ae ON ((ae.id = m.away_participant_id)));
alter view public.tournament_bracket set (security_invoker = true);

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
    rr_legs
   FROM tournaments t
  WHERE (status <> 'draft' OR is_owner())
    AND NOT EXISTS (SELECT 1 FROM tournament_hidden h WHERE h.tournament_id = t.id AND h.user_id = (SELECT auth.uid()));
alter view public.tournaments_overview set (security_invoker = true);
