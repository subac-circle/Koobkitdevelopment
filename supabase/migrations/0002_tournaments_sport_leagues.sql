-- =====================================================================
-- egerony - 0002_tournaments_sport_leagues.sql
-- Tournaments, join/leave, knockout bracket, Sport teams, Leagues + live fixtures.
-- Run AFTER 0001_identity.sql. Run once, top to bottom.
-- Writes from the app go through RPC functions (SECURITY DEFINER) - tables are read-only to clients.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Sport teams (team -> players -> coach)
-- ---------------------------------------------------------------------
create table public.sport_teams (
    id          uuid primary key default gen_random_uuid(),
    owner_id    uuid not null references auth.users (id) on delete cascade,
    name        text not null check (char_length(name) between 2 and 60),
    coach_name  text not null check (char_length(coach_name) between 2 and 60),
    coach_phone text not null check (char_length(coach_phone) between 5 and 20),
    created_at  timestamptz not null default now()
);
create unique index sport_teams_owner_name_uq on public.sport_teams (owner_id, lower(name));

create table public.sport_players (
    id              uuid primary key default gen_random_uuid(),
    team_id         uuid not null references public.sport_teams (id) on delete cascade,
    full_name       text not null check (char_length(full_name) between 2 and 60),
    player_position text not null check (player_position in
                        ('GK','CB','LB','RB','CDM','CM','CAM','LM','RM','LW','RW','CF','ST')),
    is_captain      boolean not null default false,
    sort_order      int not null default 0
);
create index sport_players_team_idx on public.sport_players (team_id);
create unique index sport_players_one_captain_uq on public.sport_players (team_id) where is_captain;

-- ---------------------------------------------------------------------
-- 2. Tournaments, participants, matches (lean; 2.4 extends matches)
-- ---------------------------------------------------------------------
create table public.tournaments (
    id               uuid primary key default gen_random_uuid(),
    game             text not null check (game in ('efootball','pubg','fcmobile','sport')),
    name             text not null check (char_length(name) between 2 and 80),
    description      text,
    format           text not null default 'knockout' check (format in ('knockout')),
    status           text not null default 'open'
                       check (status in ('draft','open','ongoing','finished','cancelled')),
    starts_at        timestamptz,
    max_participants int check (max_participants is null or max_participants >= 2),
    created_by       uuid references auth.users (id) on delete set null,
    created_at       timestamptz not null default now()
);
create index tournaments_game_status_idx on public.tournaments (game, status);

create table public.tournament_participants (
    id            uuid primary key default gen_random_uuid(),
    tournament_id uuid not null references public.tournaments (id) on delete cascade,
    user_id       uuid references auth.users (id) on delete cascade,
    team_id       uuid references public.sport_teams (id) on delete restrict,
    joined_at     timestamptz not null default now(),
    constraint participant_is_user_or_team
        check ((user_id is not null)::int + (team_id is not null)::int = 1)
);
create unique index tp_unique_user on public.tournament_participants (tournament_id, user_id) where user_id is not null;
create unique index tp_unique_team on public.tournament_participants (tournament_id, team_id) where team_id is not null;

create table public.matches (
    id                    uuid primary key default gen_random_uuid(),
    tournament_id         uuid not null references public.tournaments (id) on delete cascade,
    round                 int not null check (round >= 1),
    match_index           int not null check (match_index >= 1),
    home_participant_id   uuid references public.tournament_participants (id) on delete set null,
    away_participant_id   uuid references public.tournament_participants (id) on delete set null,
    home_score            int,
    away_score            int,
    winner_participant_id uuid references public.tournament_participants (id) on delete set null,
    status                text not null default 'pending'
                            check (status in ('pending','ready','live','finished','cancelled')),
    next_match_id         uuid references public.matches (id) on delete set null,
    next_slot             text check (next_slot in ('home','away')),
    created_at            timestamptz not null default now(),
    unique (tournament_id, round, match_index)
);

-- ---------------------------------------------------------------------
-- 3. Leagues (data entered by staff; separate from user tournaments)
-- ---------------------------------------------------------------------
create table public.leagues (
    id         uuid primary key default gen_random_uuid(),
    name       text not null check (char_length(name) between 2 and 80),
    country    text,
    season     text,
    is_active  boolean not null default true,
    sort_order int not null default 0,
    created_at timestamptz not null default now()
);

create table public.league_teams (
    id         uuid primary key default gen_random_uuid(),
    league_id  uuid not null references public.leagues (id) on delete cascade,
    name       text not null check (char_length(name) between 2 and 60),
    short_name text check (short_name is null or char_length(short_name) <= 6),
    unique (league_id, name)
);

create table public.league_fixtures (
    id           uuid primary key default gen_random_uuid(),
    league_id    uuid not null references public.leagues (id) on delete cascade,
    home_team_id uuid not null references public.league_teams (id) on delete cascade,
    away_team_id uuid not null references public.league_teams (id) on delete cascade,
    kickoff_at   timestamptz not null,
    status       text not null default 'scheduled'
                   check (status in ('scheduled','live','finished','postponed')),
    home_score   int not null default 0 check (home_score >= 0),
    away_score   int not null default 0 check (away_score >= 0),
    minute       int check (minute is null or minute between 0 and 150),
    constraint fixture_different_teams check (home_team_id <> away_team_id)
);
create index league_fixtures_league_kickoff_idx on public.league_fixtures (league_id, kickoff_at);
create index league_fixtures_status_idx on public.league_fixtures (status);

create table public.league_events (
    id          bigint generated always as identity primary key,
    fixture_id  uuid not null references public.league_fixtures (id) on delete cascade,
    minute      int not null check (minute between 0 and 150),
    event_type  text not null check (event_type in ('goal','yellow','red','sub','note')),
    team_id     uuid references public.league_teams (id) on delete set null,
    player_name text,
    detail      text,
    created_at  timestamptz not null default now()
);
create index league_events_fixture_idx on public.league_events (fixture_id, minute);

-- ---------------------------------------------------------------------
-- 4. Read views (run with owner rights; expose only what clients need)
-- ---------------------------------------------------------------------
create or replace view public.tournaments_overview as
select
    t.id, t.game, t.name, t.description, t.format, t.status,
    t.starts_at, t.max_participants, t.created_at,
    (select count(*) from public.tournament_participants tp
      where tp.tournament_id = t.id)::int as participant_count,
    exists (
        select 1
        from public.tournament_participants tp
        left join public.sport_teams st on st.id = tp.team_id
        where tp.tournament_id = t.id
          and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
    ) as joined_by_me
from public.tournaments t
where t.status <> 'draft' or public.is_owner();

create or replace view public.tournament_entries as
select
    tp.id, tp.tournament_id, tp.user_id, tp.team_id, tp.joined_at,
    coalesce(st.name, nullif(pr.display_name, ''), 'Player') as name
from public.tournament_participants tp
left join public.sport_teams st on st.id = tp.team_id
left join public.profiles pr on pr.id = tp.user_id;

create or replace view public.tournament_bracket as
select
    m.id, m.tournament_id, m.round, m.match_index, m.status,
    m.home_score, m.away_score,
    m.home_participant_id, m.away_participant_id, m.winner_participant_id,
    he.name as home_name, ae.name as away_name
from public.matches m
left join public.tournament_entries he on he.id = m.home_participant_id
left join public.tournament_entries ae on ae.id = m.away_participant_id;

create or replace view public.league_fixtures_view as
select
    f.id, f.league_id, l.name as league_name,
    f.home_team_id, ht.name as home_name, ht.short_name as home_short,
    f.away_team_id, atm.name as away_name, atm.short_name as away_short,
    f.kickoff_at, f.status, f.home_score, f.away_score, f.minute
from public.league_fixtures f
join public.leagues l on l.id = f.league_id
join public.league_teams ht on ht.id = f.home_team_id
join public.league_teams atm on atm.id = f.away_team_id;

create or replace view public.league_standings as
with results as (
    select league_id, home_team_id as team_id, home_score as gf, away_score as ga
    from public.league_fixtures where status = 'finished'
    union all
    select league_id, away_team_id, away_score, home_score
    from public.league_fixtures where status = 'finished'
)
select
    lt.league_id,
    lt.id as team_id,
    lt.name as team_name,
    lt.short_name,
    count(r.team_id)::int as played,
    (count(*) filter (where r.gf > r.ga))::int as won,
    (count(*) filter (where r.gf = r.ga))::int as drawn,
    (count(*) filter (where r.gf < r.ga))::int as lost,
    coalesce(sum(r.gf), 0)::int as goals_for,
    coalesce(sum(r.ga), 0)::int as goals_against,
    (coalesce(sum(r.gf), 0) - coalesce(sum(r.ga), 0))::int as goal_diff,
    ((count(*) filter (where r.gf > r.ga)) * 3
      + (count(*) filter (where r.gf = r.ga)))::int as points
from public.league_teams lt
left join results r on r.team_id = lt.id and r.league_id = lt.league_id
group by lt.league_id, lt.id, lt.name, lt.short_name;

create or replace view public.league_top_scorers as
select
    f.league_id,
    e.player_name,
    lt.name as team_name,
    count(*)::int as goals
from public.league_events e
join public.league_fixtures f on f.id = e.fixture_id
left join public.league_teams lt on lt.id = e.team_id
where e.event_type = 'goal' and e.player_name is not null
group by f.league_id, e.player_name, lt.name;

-- ---------------------------------------------------------------------
-- 5. RPC: register a Sport team (atomic: team + players + coach)
-- ---------------------------------------------------------------------
create or replace function public.register_sport_team(
    p_name text,
    p_coach_name text,
    p_coach_phone text,
    p_players jsonb
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid     uuid := (select auth.uid());
    v_team    uuid;
    v_count   int;
    v_caps    int;
    v_owned   int;
    v_player  jsonb;
    v_i       int := 0;
begin
    if v_uid is null then
        raise exception 'not authenticated' using errcode = '28000';
    end if;
    if p_players is null or jsonb_typeof(p_players) <> 'array' then
        raise exception 'players must be a list' using errcode = 'P0001';
    end if;

    v_count := jsonb_array_length(p_players);
    if v_count < 11 or v_count > 18 then
        raise exception 'team needs 11 to 18 players' using errcode = 'P0001';
    end if;

    select count(*) into v_caps
    from jsonb_array_elements(p_players) e
    where coalesce((e ->> 'is_captain')::boolean, false);
    if v_caps <> 1 then
        raise exception 'exactly one captain required' using errcode = 'P0001';
    end if;

    select count(*) into v_owned from public.sport_teams where owner_id = v_uid;
    if v_owned >= 5 then
        raise exception 'team limit reached (5)' using errcode = 'P0001';
    end if;

    insert into public.sport_teams (owner_id, name, coach_name, coach_phone)
    values (v_uid, trim(p_name), trim(p_coach_name), trim(p_coach_phone))
    returning id into v_team;

    for v_player in select value from jsonb_array_elements(p_players) loop
        v_i := v_i + 1;
        insert into public.sport_players (team_id, full_name, player_position, is_captain, sort_order)
        values (
            v_team,
            trim(v_player ->> 'full_name'),
            upper(trim(v_player ->> 'player_position')),
            coalesce((v_player ->> 'is_captain')::boolean, false),
            v_i
        );
    end loop;

    perform public.log_audit('register_sport_team', 'sport_teams', v_team::text);
    return v_team;
end;
$$;

-- ---------------------------------------------------------------------
-- 6. RPC: join / leave a tournament
-- ---------------------------------------------------------------------
create or replace function public.join_tournament(p_tournament uuid, p_team uuid default null)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid   uuid := (select auth.uid());
    v_t     public.tournaments%rowtype;
    v_count int;
begin
    if v_uid is null then
        raise exception 'not authenticated' using errcode = '28000';
    end if;

    -- Lock the tournament row so concurrent joins cannot exceed capacity.
    select * into v_t from public.tournaments where id = p_tournament for update;
    if not found or v_t.status <> 'open' then
        raise exception 'tournament not open' using errcode = 'P0001';
    end if;

    select count(*) into v_count
    from public.tournament_participants where tournament_id = p_tournament;
    if v_t.max_participants is not null and v_count >= v_t.max_participants then
        raise exception 'tournament is full' using errcode = 'P0001';
    end if;

    if v_t.game = 'sport' then
        if p_team is null then
            raise exception 'team required' using errcode = 'P0001';
        end if;
        if not exists (select 1 from public.sport_teams where id = p_team and owner_id = v_uid) then
            raise exception 'not your team' using errcode = '42501';
        end if;
        if exists (
            select 1 from public.tournament_participants tp
            join public.sport_teams st on st.id = tp.team_id
            where tp.tournament_id = p_tournament and st.owner_id = v_uid
        ) then
            raise exception 'already joined' using errcode = 'P0001';
        end if;
        insert into public.tournament_participants (tournament_id, team_id)
        values (p_tournament, p_team);
    else
        if exists (
            select 1 from public.tournament_participants
            where tournament_id = p_tournament and user_id = v_uid
        ) then
            raise exception 'already joined' using errcode = 'P0001';
        end if;
        insert into public.tournament_participants (tournament_id, user_id)
        values (p_tournament, v_uid);
    end if;
end;
$$;

create or replace function public.leave_tournament(p_tournament uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'not authenticated' using errcode = '28000';
    end if;
    if not exists (select 1 from public.tournaments where id = p_tournament and status = 'open') then
        raise exception 'tournament not open' using errcode = 'P0001';
    end if;

    delete from public.tournament_participants tp
    where tp.tournament_id = p_tournament
      and (
        tp.user_id = v_uid
        or tp.team_id in (select st.id from public.sport_teams st where st.owner_id = v_uid)
      );
end;
$$;

-- ---------------------------------------------------------------------
-- 7. Knockout bracket generator (participants must be 2,4,8,16,32,...)
--    _generate_bracket is internal; generate_knockout_bracket is Owner-only.
-- ---------------------------------------------------------------------
create or replace function public._generate_bracket(p_tournament uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    parts    uuid[];
    n        int;
    rounds   int := 0;
    tmp      int;
    prev_ids uuid[] := '{}';
    cur_ids  uuid[];
    new_id   uuid;
begin
    if not exists (select 1 from public.tournaments where id = p_tournament and status = 'open') then
        raise exception 'tournament must be open' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.matches where tournament_id = p_tournament) then
        raise exception 'bracket already exists' using errcode = 'P0001';
    end if;

    select coalesce(array_agg(id order by random()), '{}')
      into parts
      from public.tournament_participants
     where tournament_id = p_tournament;

    n := coalesce(array_length(parts, 1), 0);
    if n < 2 or (n & (n - 1)) <> 0 then
        raise exception 'participants must be a power of two (2,4,8,16,32)' using errcode = 'P0001';
    end if;

    tmp := n;
    while tmp > 1 loop
        tmp := tmp / 2;
        rounds := rounds + 1;
    end loop;

    -- Build from the final backwards so every match knows where its winner goes.
    for r in reverse rounds..1 loop
        cur_ids := '{}';
        for i in 1..(n >> r) loop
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

    for i in 1..(n / 2) loop
        update public.matches
           set home_participant_id = parts[2 * i - 1],
               away_participant_id = parts[2 * i],
               status = 'ready'
         where tournament_id = p_tournament and round = 1 and match_index = i;
    end loop;

    update public.tournaments set status = 'ongoing' where id = p_tournament;
end;
$$;

create or replace function public.generate_knockout_bracket(p_tournament uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501';
    end if;
    perform public._generate_bracket(p_tournament);
    perform public.log_audit('generate_bracket', 'tournaments', p_tournament::text);
end;
$$;

-- ---------------------------------------------------------------------
-- 8. Row Level Security
-- ---------------------------------------------------------------------
alter table public.sport_teams             enable row level security;
alter table public.sport_players           enable row level security;
alter table public.tournaments             enable row level security;
alter table public.tournament_participants enable row level security;
alter table public.matches                 enable row level security;
alter table public.leagues                 enable row level security;
alter table public.league_teams            enable row level security;
alter table public.league_fixtures         enable row level security;
alter table public.league_events           enable row level security;

-- Sport teams: private to owner (staff can read for match duty). Delete own (blocked by FK if joined).
create policy "sport_teams_select" on public.sport_teams for select to authenticated
    using (owner_id = (select auth.uid()) or public.is_staff());
create policy "sport_teams_delete_own" on public.sport_teams for delete to authenticated
    using (owner_id = (select auth.uid()));

create policy "sport_players_select" on public.sport_players for select to authenticated
    using (
        public.is_staff()
        or exists (select 1 from public.sport_teams t
                   where t.id = team_id and t.owner_id = (select auth.uid()))
    );

-- Tournaments: readable (drafts only for owner); only Owner writes.
create policy "tournaments_select" on public.tournaments for select to authenticated
    using (status <> 'draft' or public.is_owner());
create policy "tournaments_insert_owner" on public.tournaments for insert to authenticated
    with check (public.is_owner());
create policy "tournaments_update_owner" on public.tournaments for update to authenticated
    using (public.is_owner()) with check (public.is_owner());
create policy "tournaments_delete_owner" on public.tournaments for delete to authenticated
    using (public.is_owner());

-- Participants & matches: no direct client access (RPC + views only).
create policy "matches_select" on public.matches for select to authenticated using (true);

-- Leagues: everyone reads; Owner manages leagues/teams; staff run fixtures and events.
create policy "leagues_select" on public.leagues for select to authenticated using (true);
create policy "leagues_write_owner" on public.leagues for all to authenticated
    using (public.is_owner()) with check (public.is_owner());

create policy "league_teams_select" on public.league_teams for select to authenticated using (true);
create policy "league_teams_write_owner" on public.league_teams for all to authenticated
    using (public.is_owner()) with check (public.is_owner());

create policy "league_fixtures_select" on public.league_fixtures for select to authenticated using (true);
create policy "league_fixtures_insert_owner" on public.league_fixtures for insert to authenticated
    with check (public.is_owner());
create policy "league_fixtures_update_staff" on public.league_fixtures for update to authenticated
    using (public.is_staff()) with check (public.is_staff());
create policy "league_fixtures_delete_owner" on public.league_fixtures for delete to authenticated
    using (public.is_owner());

create policy "league_events_select" on public.league_events for select to authenticated using (true);
create policy "league_events_write_staff" on public.league_events for all to authenticated
    using (public.is_staff()) with check (public.is_staff());

-- ---------------------------------------------------------------------
-- 9. Privileges (least privilege; Supabase grants broad defaults, so reset)
-- ---------------------------------------------------------------------
revoke all on public.sport_teams, public.sport_players, public.tournaments,
              public.tournament_participants, public.matches, public.leagues,
              public.league_teams, public.league_fixtures, public.league_events
    from anon, authenticated;

grant select, delete on public.sport_teams   to authenticated;
grant select         on public.sport_players to authenticated;
grant select, insert, update, delete on public.tournaments to authenticated;
grant select         on public.matches       to authenticated;
grant select, insert, update, delete on public.leagues       to authenticated;
grant select, insert, update, delete on public.league_teams  to authenticated;
grant select, insert, update, delete on public.league_fixtures to authenticated;
grant select, insert, update, delete on public.league_events to authenticated;
grant usage, select on sequence public.league_events_id_seq to authenticated;

revoke all on public.tournaments_overview, public.tournament_entries, public.tournament_bracket,
              public.league_fixtures_view, public.league_standings, public.league_top_scorers
    from anon, authenticated;
grant select on public.tournaments_overview, public.tournament_entries, public.tournament_bracket,
                public.league_fixtures_view, public.league_standings, public.league_top_scorers
    to authenticated;

revoke all on function public.register_sport_team(text, text, text, jsonb) from public, anon;
revoke all on function public.join_tournament(uuid, uuid) from public, anon;
revoke all on function public.leave_tournament(uuid) from public, anon;
revoke all on function public.generate_knockout_bracket(uuid) from public, anon;
revoke all on function public._generate_bracket(uuid) from public, anon, authenticated;
grant execute on function public.register_sport_team(text, text, text, jsonb) to authenticated;
grant execute on function public.join_tournament(uuid, uuid) to authenticated;
grant execute on function public.leave_tournament(uuid) to authenticated;
grant execute on function public.generate_knockout_bracket(uuid) to authenticated;
