-- 0076 (Koobkit 1.12.0, phase E1): ELO rating, rank tiers, XP + level, win streak, monthly seasons, leaderboard.
-- RULES (all enforced here, the app only shows the numbers):
--  * A match is RATED when it is finished, not a bye, has a winner, both sides are USERS (not teams) and its tournament has >= 4 players.
--  * The same two people give rated matches at most 3 times per 24 h (anti farming).
--  * ELO: start 1000, K = 32 for the first 30 rated matches then 24, floor 100. Winner gains at least 1.
--  * XP: win 30, loss 10, max 300 per day from matches; winning a tournament (the final) +100.
--  * Level n starts at 50*(n-1)^2 XP. Win streak = consecutive rated wins; a rated loss resets it to 0 (nothing else does).
--  * Season = calendar month. Season points = sum of the rating changes of that month. The rating itself is never reset.

create table if not exists public.seasons (
  id serial primary key,
  name text not null,
  starts_at timestamptz not null unique,
  ends_at timestamptz not null
);
alter table public.seasons enable row level security;
revoke all on public.seasons from anon, authenticated;

create table if not exists public.player_ratings (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  rating integer not null default 1000,
  matches integer not null default 0,
  wins integer not null default 0,
  losses integer not null default 0,
  streak integer not null default 0,
  best_streak integer not null default 0,
  xp integer not null default 0,
  updated_at timestamptz not null default now()
);
create index if not exists player_ratings_rating_idx on public.player_ratings(rating desc);
alter table public.player_ratings enable row level security;
revoke all on public.player_ratings from anon, authenticated;

create table if not exists public.rating_events (
  id bigserial primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  match_id uuid not null references public.matches(id) on delete cascade,
  tournament_id uuid,
  season_id integer references public.seasons(id),
  kind text not null check (kind in ('match', 'tournament')),
  opponent_id uuid,
  won boolean,
  rating_before integer,
  rating_after integer,
  delta integer not null default 0,
  xp integer not null default 0,
  created_at timestamptz not null default now(),
  unique (user_id, match_id, kind)
);
create index if not exists rating_events_user_idx on public.rating_events(user_id, created_at desc);
create index if not exists rating_events_season_idx on public.rating_events(season_id, user_id);
alter table public.rating_events enable row level security;
revoke all on public.rating_events from anon, authenticated;

create or replace function public._season_for(p_ts timestamptz) returns integer
language plpgsql security definer set search_path = '' as $$
declare st timestamptz := date_trunc('month', p_ts); sid integer;
begin
  select id into sid from public.seasons where starts_at = st;
  if sid is null then
    insert into public.seasons(name, starts_at, ends_at) values (to_char(st, 'FMMonth YYYY'), st, st + interval '1 month')
    on conflict (starts_at) do nothing;
    select id into sid from public.seasons where starts_at = st;
  end if;
  return sid;
end $$;
revoke all on function public._season_for(timestamptz) from public, anon, authenticated;

create or replace function public.rating_tier(p_rating integer) returns text language sql immutable as $$
  select case when p_rating >= 2100 then 'Champion' when p_rating >= 1900 then 'Elite' when p_rating >= 1700 then 'Diamond'
              when p_rating >= 1500 then 'Platinum' when p_rating >= 1300 then 'Gold' when p_rating >= 1100 then 'Silver'
              else 'Bronze' end;
$$;
create or replace function public.player_level(p_xp integer) returns integer language sql immutable as $$
  select floor(sqrt(greatest(p_xp, 0) / 50.0))::int + 1;
$$;
create or replace function public.level_title(p_level integer) returns text language sql immutable as $$
  select case when p_level >= 50 then 'Legend' when p_level >= 35 then 'Master' when p_level >= 20 then 'Veteran'
              when p_level >= 10 then 'Competitor' when p_level >= 5 then 'Challenger' else 'Rookie' end;
$$;

-- one finished match -> both players' rating, streak and XP (idempotent)
create or replace function public._apply_match_rating(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; hu uuid; au uuid; wu uuid; lu uuid; n_part integer; ts timestamptz; sid integer;
  rw integer; rl integer; mw integer; ml integer; kw integer; kl integer; ew numeric; dw integer; dl integer;
  dayw integer; dayl integer; xpw integer; xpl integer;
begin
  select * into m from public.matches where id = p_match;
  if not found or m.status <> 'finished' or m.is_bye or m.winner_participant_id is null then return; end if;
  select user_id into hu from public.tournament_participants where id = m.home_participant_id;
  select user_id into au from public.tournament_participants where id = m.away_participant_id;
  if hu is null or au is null or hu = au then return; end if;
  select count(*) into n_part from public.tournament_participants where tournament_id = m.tournament_id;
  if n_part < 4 then return; end if;
  if exists (select 1 from public.rating_events where match_id = p_match and kind = 'match') then return; end if;
  ts := coalesce(m.finished_at, now());
  if (select count(*) from public.rating_events e
       where e.kind = 'match' and e.user_id = hu and e.opponent_id = au and e.created_at > ts - interval '24 hours') >= 3 then return; end if;
  if m.winner_participant_id = m.home_participant_id then wu := hu; lu := au; else wu := au; lu := hu; end if;
  sid := public._season_for(ts);
  insert into public.player_ratings(user_id) values (wu), (lu) on conflict do nothing;
  perform 1 from public.player_ratings where user_id in (wu, lu) order by user_id for update;
  select rating, matches into rw, mw from public.player_ratings where user_id = wu;
  select rating, matches into rl, ml from public.player_ratings where user_id = lu;
  kw := case when mw < 30 then 32 else 24 end;
  kl := case when ml < 30 then 32 else 24 end;
  ew := 1.0 / (1.0 + power(10.0, (rl - rw) / 400.0));
  dw := greatest(1, round(kw * (1 - ew))::int);
  dl := -round(kl * (1 - ew))::int;
  if rl + dl < 100 then dl := 100 - rl; end if;
  select coalesce(sum(xp), 0) into dayw from public.rating_events where user_id = wu and kind = 'match' and created_at >= date_trunc('day', ts) and created_at < date_trunc('day', ts) + interval '1 day';
  select coalesce(sum(xp), 0) into dayl from public.rating_events where user_id = lu and kind = 'match' and created_at >= date_trunc('day', ts) and created_at < date_trunc('day', ts) + interval '1 day';
  xpw := least(30, greatest(0, 300 - dayw));
  xpl := least(10, greatest(0, 300 - dayl));
  update public.player_ratings set rating = rating + dw, matches = matches + 1, wins = wins + 1, streak = streak + 1,
         best_streak = greatest(best_streak, streak + 1), xp = xp + xpw, updated_at = now() where user_id = wu;
  update public.player_ratings set rating = rating + dl, matches = matches + 1, losses = losses + 1, streak = 0,
         xp = xp + xpl, updated_at = now() where user_id = lu;
  insert into public.rating_events(user_id, match_id, tournament_id, season_id, kind, opponent_id, won, rating_before, rating_after, delta, xp, created_at)
  values (wu, p_match, m.tournament_id, sid, 'match', lu, true, rw, rw + dw, dw, xpw, ts),
         (lu, p_match, m.tournament_id, sid, 'match', wu, false, rl, rl + dl, dl, xpl, ts);
end $$;
revoke all on function public._apply_match_rating(uuid) from public, anon, authenticated;

create or replace function public._rating_on_match_finished() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform public._apply_match_rating(new.id);
  return new;
exception when others then
  return new; -- a rating problem must never block a result
end $$;
revoke all on function public._rating_on_match_finished() from public, anon, authenticated;
drop trigger if exists matches_rating on public.matches;
create trigger matches_rating after update of status on public.matches
  for each row when (new.status = 'finished' and old.status is distinct from 'finished')
  execute function public._rating_on_match_finished();

-- winner of the final = tournament winner: +100 XP (tournaments with >= 4 players)
create or replace function public._apply_tournament_win(p_tournament uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare fin public.matches%rowtype; wu uuid; n_part integer; ts timestamptz;
begin
  select count(*) into n_part from public.tournament_participants where tournament_id = p_tournament;
  if n_part < 4 then return; end if;
  select * into fin from public.matches where tournament_id = p_tournament and status = 'finished' and not is_bye and winner_participant_id is not null
   order by round desc, match_index desc limit 1;
  if not found then return; end if;
  select user_id into wu from public.tournament_participants where id = fin.winner_participant_id;
  if wu is null then return; end if;
  if exists (select 1 from public.rating_events where user_id = wu and match_id = fin.id and kind = 'tournament') then return; end if;
  ts := coalesce(fin.finished_at, now());
  insert into public.player_ratings(user_id) values (wu) on conflict do nothing;
  update public.player_ratings set xp = xp + 100, updated_at = now() where user_id = wu;
  insert into public.rating_events(user_id, match_id, tournament_id, season_id, kind, won, delta, xp, created_at)
  values (wu, fin.id, p_tournament, public._season_for(ts), 'tournament', true, 0, 100, ts);
end $$;
revoke all on function public._apply_tournament_win(uuid) from public, anon, authenticated;

create or replace function public._rating_on_tournament_finished() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform public._apply_tournament_win(new.id);
  return new;
exception when others then
  return new;
end $$;
revoke all on function public._rating_on_tournament_finished() from public, anon, authenticated;
drop trigger if exists tournaments_rating on public.tournaments;
create trigger tournaments_rating after update of status on public.tournaments
  for each row when (new.status = 'finished' and old.status is distinct from 'finished')
  execute function public._rating_on_tournament_finished();

-- ---------------- what the app reads ----------------
create or replace function public.player_progress(p_user uuid default null)
returns table(user_id uuid, rating integer, tier text, matches integer, wins integer, losses integer, win_rate integer,
  streak integer, best_streak integer, xp integer, level integer, level_title text, xp_level_start integer, xp_next_level integer,
  rank_position integer, season_name text, season_ends_at timestamptz, season_points integer, season_matches integer)
language sql stable security definer set search_path = '' as $$
  with me as (select coalesce(p_user, (select auth.uid())) as uid),
  r as (select pr.* from public.player_ratings pr join me on me.uid = pr.user_id),
  s as (select * from public.seasons where starts_at = date_trunc('month', now()))
  select me.uid,
    coalesce(r.rating, 1000), public.rating_tier(coalesce(r.rating, 1000)),
    coalesce(r.matches, 0), coalesce(r.wins, 0), coalesce(r.losses, 0),
    case when coalesce(r.matches, 0) = 0 then 0 else round(100.0 * r.wins / r.matches)::int end,
    coalesce(r.streak, 0), coalesce(r.best_streak, 0), coalesce(r.xp, 0),
    public.player_level(coalesce(r.xp, 0)), public.level_title(public.player_level(coalesce(r.xp, 0))),
    50 * (public.player_level(coalesce(r.xp, 0)) - 1) * (public.player_level(coalesce(r.xp, 0)) - 1),
    50 * public.player_level(coalesce(r.xp, 0)) * public.player_level(coalesce(r.xp, 0)),
    case when coalesce(r.matches, 0) = 0 then null
         else 1 + (select count(*)::int from public.player_ratings o where o.matches > 0 and o.rating > r.rating) end,
    coalesce(s.name, to_char(date_trunc('month', now()), 'FMMonth YYYY')),
    coalesce(s.ends_at, date_trunc('month', now()) + interval '1 month'),
    coalesce((select sum(e.delta)::int from public.rating_events e where e.user_id = me.uid and e.kind = 'match' and e.season_id = s.id), 0),
    coalesce((select count(*)::int from public.rating_events e where e.user_id = me.uid and e.kind = 'match' and e.season_id = s.id), 0)
  from me left join r on true left join s on true;
$$;
revoke all on function public.player_progress(uuid) from public, anon;
grant execute on function public.player_progress(uuid) to authenticated;

-- the last rated matches of a person: opponent, result, rating change (the "rank history")
create or replace function public.rating_history(p_user uuid default null, p_limit integer default 20)
returns table(match_id uuid, tournament_name text, opponent_name text, opponent_username text, won boolean, delta integer,
  rating_after integer, my_score integer, opp_score integer, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select e.match_id, t.name, op.display_name, op.username, e.won, e.delta, e.rating_after,
         case when hp.user_id = e.user_id then m.home_score else m.away_score end,
         case when hp.user_id = e.user_id then m.away_score else m.home_score end,
         e.created_at
    from public.rating_events e
    join public.matches m on m.id = e.match_id
    join public.tournaments t on t.id = e.tournament_id
    left join public.tournament_participants hp on hp.id = m.home_participant_id
    left join public.public_profiles op on op.id = e.opponent_id
   where e.kind = 'match' and e.user_id = coalesce(p_user, (select auth.uid()))
   order by e.created_at desc, e.id desc
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$$;
revoke all on function public.rating_history(uuid, integer) from public, anon;
grant execute on function public.rating_history(uuid, integer) to authenticated;

-- 'all' = best ratings of all time, 'season' = most rating gained this month
create or replace function public.leaderboard(p_scope text default 'all', p_limit integer default 50)
returns table(pos integer, user_id uuid, display_name text, username text, avatar_url text, value integer, tier text, wins integer, matches integer)
language sql stable security definer set search_path = '' as $$
  with base as (
    select pr.user_id as uid, pr.rating, pr.wins, pr.matches,
           case when p_scope = 'season'
                then coalesce((select sum(e.delta)::int from public.rating_events e
                                where e.user_id = pr.user_id and e.kind = 'match'
                                  and e.season_id = (select id from public.seasons where starts_at = date_trunc('month', now()))), 0)
                else pr.rating end as v
      from public.player_ratings pr
     where pr.matches > 0
       and (p_scope <> 'season' or exists (select 1 from public.rating_events e
              where e.user_id = pr.user_id and e.kind = 'match'
                and e.season_id = (select id from public.seasons where starts_at = date_trunc('month', now()))))
  )
  select (row_number() over (order by b.v desc, b.rating desc, b.uid))::int, b.uid, p.display_name, p.username, p.avatar_url,
         b.v, public.rating_tier(b.rating), b.wins, b.matches
    from base b join public.public_profiles p on p.id = b.uid
   order by 1
   limit least(greatest(coalesce(p_limit, 50), 1), 100);
$$;
revoke all on function public.leaderboard(text, integer) from public, anon;
grant execute on function public.leaderboard(text, integer) to authenticated;

-- rating change of both players of ONE finished match (for the result screen / share card)
create or replace function public.match_rating_changes(p_match uuid)
returns table(user_id uuid, display_name text, delta integer, rating_after integer, won boolean)
language sql stable security definer set search_path = '' as $$
  select e.user_id, p.display_name, e.delta, e.rating_after, e.won
    from public.rating_events e join public.public_profiles p on p.id = e.user_id
   where e.match_id = p_match and e.kind = 'match';
$$;
revoke all on function public.match_rating_changes(uuid) from public, anon;
grant execute on function public.match_rating_changes(uuid) to authenticated;

-- history that already exists is rated once, oldest first
do $$ declare r record; begin
  for r in select id from public.matches where status = 'finished' order by finished_at nulls last, id loop
    perform public._apply_match_rating(r.id);
  end loop;
  for r in select id from public.tournaments where status = 'finished' order by created_at loop
    perform public._apply_tournament_win(r.id);
  end loop;
end $$;
