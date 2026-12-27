-- 0077 (Koobkit 1.13.0, phase E2): Quick Match + Challenge + open challenge.
-- A 1v1 match outside a real tournament = a hidden private "duel" tournament with 2 players and 1 live match,
-- so the match room, screen sharing (LiveKit), result notifications and ELO all work unchanged.
-- Games: efootball, fcmobile (1v1). Rollback: supabase/rollback/0077_quick_match_challenge_down.sql

alter table public.tournaments add column if not exists is_duel boolean not null default false;

create table if not exists public.duels (
  id uuid primary key default gen_random_uuid(),
  kind text not null check (kind in ('quick', 'challenge', 'open')),
  game text not null check (game in ('efootball', 'fcmobile')),
  match_format text not null default 'best_of_1' check (match_format in ('best_of_1', 'best_of_3')),
  user_a uuid not null references public.profiles(id) on delete cascade,
  user_b uuid references public.profiles(id) on delete cascade,
  a_ok boolean not null default false,
  b_ok boolean not null default false,
  status text not null default 'pending' check (status in ('pending', 'ready', 'finished', 'declined', 'expired', 'cancelled')),
  match_id uuid references public.matches(id) on delete set null,
  tournament_id uuid references public.tournaments(id) on delete set null,
  mismatches integer not null default 0,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  finished_at timestamptz
);
create index if not exists duels_user_a_idx on public.duels (user_a, status);
create index if not exists duels_user_b_idx on public.duels (user_b, status);
create index if not exists duels_match_idx on public.duels (match_id);
create table if not exists public.duel_queue (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  game text not null, match_format text not null, rating integer not null, joined_at timestamptz not null default now());
create table if not exists public.duel_reports (
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  my_score integer not null, opp_score integer not null, created_at timestamptz not null default now(),
  primary key (match_id, user_id));
alter table public.duels enable row level security;
alter table public.duel_queue enable row level security;
alter table public.duel_reports enable row level security;
revoke all on public.duels, public.duel_queue, public.duel_reports from anon, authenticated;

-- ---------- patches of existing functions (duels must not spam notifications / need no 4 players for ELO) ----------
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
  if n_part < 4 and not coalesce((select t.is_duel from public.tournaments t where t.id = m.tournament_id), false) then return; end if;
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
create or replace function public._notify_tournament_joined() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    v_user uuid; v_t public.tournaments%rowtype; v_who text; v_count int; r record;
begin
    select * into v_t from public.tournaments where id = new.tournament_id;
    if v_t.is_duel then return new; end if;
    v_user := coalesce(new.user_id, (select owner_id from public.sport_teams where id = new.team_id));

    if v_user is not null then
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (v_user, 'tournament_joined', 'System', 'Waad ku biirtay tartanka',
                coalesce(v_t.name, 'Tartanka') || ': diiwaangelintaada waa la aqbalay. Waxaan ku ogeysiin doonaa marka ciyaartaada la qorsheeyo.',
                new.tournament_id);
    end if;

    begin
        if new.team_id is not null then
            select st.name into v_who from public.sport_teams st where st.id = new.team_id;
        else
            select coalesce(nullif(btrim(p.display_name), ''), p.username, 'Ciyaartoy') into v_who
              from public.profiles p where p.id = new.user_id;
        end if;
        v_who := coalesce(v_who, 'Ciyaartoy');

        for r in select p.id from public.profiles p where p.role = 'owner' and p.id is distinct from v_user loop
            insert into public.notifications (user_id, kind, sender, title, body, tournament_id, ref)
            values (r.id, 'tournament_join_admin', 'System', v_who || ' wuu ku biiray',
                    v_who || ' waxa uu ku biiray ' || coalesce(v_t.name, 'tartanka') || '. Haddii aadan rabin, xannib.',
                    new.tournament_id, new.id::text);
        end loop;

        select count(*) into v_count from public.tournament_participants where tournament_id = new.tournament_id;
        if v_t.max_participants is not null and v_count >= v_t.max_participants then
            for r in select p.id from public.profiles p where p.role in ('owner', 'referee') loop
                insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
                values (r.id, 'tournament_full', 'System', 'Tartanku wuu buuxsamay',
                        coalesce(v_t.name, 'Tartanka') || ' wuu buuxsamay (' || v_count || '). Bilow hadda ama jadwal samee.',
                        new.tournament_id);
            end loop;
        end if;
    exception when others then
        null;
    end;
    return new;
exception when others then
    return new;
end $$;

create or replace function public._notify_tournament_change() returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; v_kind text; v_title text; v_body text;
begin
  if new.is_duel then return new; end if;
  if new.status = 'ongoing' and coalesce(current_setting('app.quick_start', true), '') = 'on' then
    return new;
  end if;
  if new.status = 'ongoing' then
    v_kind := 'tournament_started'; v_title := 'Tartanku wuu bilaabmay';
    v_body := new.name || ': bracket-ka waa diyaar. Fur Matches si aad u aragto ciyaartaada.';
  elsif new.status = 'finished' then
    v_kind := 'tournament_finished'; v_title := 'Tartanku wuu dhammaaday';
    v_body := new.name || ' waa dhammaaday. Mahadsanid ka qaybgalka!';
  elsif new.status = 'cancelled' then
    v_kind := 'tournament_cancelled'; v_title := 'Tartanka waa la joojiyay';
    v_body := new.name || ' waa la joojiyay.'
              || coalesce(' Sabab: ' || nullif(btrim(current_setting('app.cancel_reason', true)), ''), '');
  else
    return new;
  end if;
  for r in select * from public._tournament_users(new.id) loop
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
    values (r.user_id, v_kind, 'System', v_title, v_body, new.id);
  end loop;
  return new;
exception when others then
  return new;
end $$;

-- ---------- helpers ----------
create or replace function public._duel_name(p_user uuid) returns text
language sql stable security definer set search_path = '' as $$
  select coalesce(nullif(btrim(p.display_name), ''), p.username, 'Ciyaartoy') from public.profiles p where p.id = p_user;
$$;
revoke all on function public._duel_name(uuid) from public, anon, authenticated;

create or replace function public._duel_has_account(p_user uuid, p_game text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.game_accounts g where g.user_id = p_user and g.game = p_game and btrim(g.in_game_name) <> '');
$$;
revoke all on function public._duel_has_account(uuid, text) from public, anon, authenticated;

create or replace function public._duel_busy(p_user uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.duel_queue q where q.user_id = p_user)
      or exists (select 1 from public.duels d where d.status = 'ready' and p_user in (d.user_a, d.user_b))
      or exists (select 1 from public.duels d where d.status = 'pending' and d.kind = 'quick' and p_user in (d.user_a, d.user_b));
$$;
revoke all on function public._duel_busy(uuid) from public, anon, authenticated;

create or replace function public._duel_notify(p_user uuid, p_title text, p_body text, p_match uuid default null) returns void
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.notifications (user_id, kind, sender, title, body, match_id, ref)
  values (p_user, 'info', 'System', p_title, p_body, p_match, 'duel');
exception when others then null;
end $$;
revoke all on function public._duel_notify(uuid, text, text, uuid) from public, anon, authenticated;

create or replace function public._duel_cleanup() returns void
language plpgsql security definer set search_path = '' as $$
declare d record;
begin
  update public.duels set status = 'expired' where status = 'pending' and expires_at < now();
  delete from public.duel_queue where joined_at < now() - interval '3 minutes';
  for d in select du.* from public.duels du join public.matches m on m.id = du.match_id
            where du.status = 'ready' and m.status = 'live' and m.started_at < now() - interval '6 hours' loop
    update public.matches set status = 'cancelled' where id = d.match_id;
    update public.tournaments set status = 'cancelled' where id = d.tournament_id;
    update public.duels set status = 'cancelled', finished_at = now() where id = d.id;
  end loop;
end $$;
revoke all on function public._duel_cleanup() from public, anon, authenticated;

-- creates the hidden tournament + the live match and marks the duel ready
create or replace function public._duel_start(p_duel uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare d public.duels%rowtype; tid uuid; pa uuid; pb uuid; mid uuid; gname text;
begin
  select * into d from public.duels where id = p_duel for update;
  if not found or d.status <> 'pending' or d.user_b is null then return; end if;
  perform set_config('app.quick_start', 'on', true);
  gname := case d.game when 'efootball' then 'eFootball' else 'FC Mobile' end;
  insert into public.tournaments (game, name, format, status, max_participants, visibility, match_format, is_duel, created_by, starts_at)
  values (d.game, left(gname || ': ' || public._duel_name(d.user_a) || ' vs ' || public._duel_name(d.user_b), 80),
          'knockout', 'ongoing', 2, 'private', d.match_format, true, null, now())
  returning id into tid;
  insert into public.tournament_participants (tournament_id, user_id) values (tid, d.user_a) returning id into pa;
  insert into public.tournament_participants (tournament_id, user_id) values (tid, d.user_b) returning id into pb;
  insert into public.matches (tournament_id, round, match_index, home_participant_id, away_participant_id, status, stage, started_at)
  values (tid, 1, 1, pa, pb, 'live', 'knockout', now()) returning id into mid;
  update public.duels set status = 'ready', match_id = mid, tournament_id = tid, a_ok = true, b_ok = true where id = p_duel;
end $$;
revoke all on function public._duel_start(uuid) from public, anon, authenticated;

create or replace function public._duel_finish(p_duel uuid, p_winner uuid, p_hs integer, p_as integer) returns void
language plpgsql security definer set search_path = '' as $$
declare d public.duels%rowtype; pw uuid;
begin
  select * into d from public.duels where id = p_duel for update;
  if not found or d.status <> 'ready' then return; end if;
  select tp.id into pw from public.tournament_participants tp where tp.tournament_id = d.tournament_id and tp.user_id = p_winner;
  update public.matches set winner_participant_id = pw, home_score = p_hs, away_score = p_as,
         status = 'finished', finished_at = now() where id = d.match_id and status = 'live';
  perform public._advance_winner(d.match_id);
  update public.duels set status = 'finished', finished_at = now() where id = p_duel;
end $$;
revoke all on function public._duel_finish(uuid, uuid, integer, integer) from public, anon, authenticated;

-- ---------- Quick Match ----------
create or replace function public._quick_try_match(p_user uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare q public.duel_queue%rowtype; o public.duel_queue%rowtype; v_id uuid; a uuid; b uuid;
begin
  select * into q from public.duel_queue where user_id = p_user;
  if not found then return null; end if;
  perform pg_advisory_xact_lock(hashtext('quick:' || q.game || ':' || q.match_format));
  select * into q from public.duel_queue where user_id = p_user;
  if not found then return null; end if;
  select * into o from public.duel_queue c
   where c.game = q.game and c.match_format = q.match_format and c.user_id <> p_user
     and abs(c.rating - q.rating) <= 150 + 30 * greatest(extract(epoch from now() - q.joined_at), extract(epoch from now() - c.joined_at))
     and not exists (select 1 from public.duels x where x.kind = 'quick' and x.status in ('declined', 'expired')
                      and x.created_at > now() - interval '2 minutes'
                      and ((x.user_a = p_user and x.user_b = c.user_id) or (x.user_a = c.user_id and x.user_b = p_user)))
   order by abs(c.rating - q.rating), c.joined_at limit 1;
  if not found then return null; end if;
  if q.joined_at <= o.joined_at then a := q.user_id; b := o.user_id; else a := o.user_id; b := q.user_id; end if;
  delete from public.duel_queue where user_id in (p_user, o.user_id);
  insert into public.duels (kind, game, match_format, user_a, user_b, expires_at)
  values ('quick', q.game, q.match_format, a, b, now() + interval '45 seconds') returning id into v_id;
  perform public._duel_notify(a, 'Opponent la helay', public._duel_name(b) || ' ayaa diyaar u ah. Aqbal ciyaarta.');
  perform public._duel_notify(b, 'Opponent la helay', public._duel_name(a) || ' ayaa diyaar u ah. Aqbal ciyaarta.');
  return v_id;
end $$;
revoke all on function public._quick_try_match(uuid) from public, anon, authenticated;

create or replace function public.quick_match_join(p_game text, p_format text default 'best_of_1') returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_rating integer;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_game not in ('efootball', 'fcmobile') or p_format not in ('best_of_1', 'best_of_3') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  perform public._duel_cleanup();
  if not public._duel_has_account(v_uid, p_game) then raise exception 'game account required' using errcode = 'P0001'; end if;
  if public._duel_busy(v_uid) then raise exception 'duel busy' using errcode = 'P0001'; end if;
  select coalesce((select rating from public.player_ratings where user_id = v_uid), 1000) into v_rating;
  insert into public.duel_queue (user_id, game, match_format, rating) values (v_uid, p_game, p_format, v_rating);
  perform public._quick_try_match(v_uid);
end $$;
revoke all on function public.quick_match_join(text, text) from public, anon;
grant execute on function public.quick_match_join(text, text) to authenticated;

create or replace function public.quick_match_cancel() returns void
language sql security definer set search_path = '' as $$
  delete from public.duel_queue where user_id = (select auth.uid());
$$;
revoke all on function public.quick_match_cancel() from public, anon;
grant execute on function public.quick_match_cancel() to authenticated;

-- ---------- Challenge ----------
create or replace function public.duel_challenge(p_user uuid, p_game text, p_format text default 'best_of_1') returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_id uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_user is null or p_user = v_uid or not exists (select 1 from public.profiles where id = p_user) then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  if p_game not in ('efootball', 'fcmobile') or p_format not in ('best_of_1', 'best_of_3') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  perform public._duel_cleanup();
  if not public._duel_has_account(v_uid, p_game) then raise exception 'game account required' using errcode = 'P0001'; end if;
  if exists (select 1 from public.duels d where d.status = 'pending' and d.kind = 'challenge'
              and ((d.user_a = v_uid and d.user_b = p_user) or (d.user_a = p_user and d.user_b = v_uid))) then
    raise exception 'duel exists' using errcode = 'P0001'; end if;
  if (select count(*) from public.duels d where d.status = 'pending' and d.kind in ('challenge', 'open') and d.user_a = v_uid) >= 5 then
    raise exception 'duel limit' using errcode = 'P0001'; end if;
  insert into public.duels (kind, game, match_format, user_a, user_b, a_ok, expires_at)
  values ('challenge', p_game, p_format, v_uid, p_user, true, now() + interval '2 hours') returning id into v_id;
  perform public._duel_notify(p_user, 'Challenge cusub',
    public._duel_name(v_uid) || ' ayaa ku challenge-gareeyay ' || case p_game when 'efootball' then 'eFootball' else 'FC Mobile' end
    || ' (' || case p_format when 'best_of_3' then 'Best of 3' else 'Best of 1' end || ').');
  return v_id;
end $$;
revoke all on function public.duel_challenge(uuid, text, text) from public, anon;
grant execute on function public.duel_challenge(uuid, text, text) to authenticated;

create or replace function public.duel_respond(p_duel uuid, p_accept boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype; v_other uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where id = p_duel for update;
  if not found or v_uid not in (d.user_a, coalesce(d.user_b, v_uid)) or d.user_b is null then
    raise exception 'duel not found' using errcode = 'P0002'; end if;
  if d.status <> 'pending' or d.expires_at < now() then
    update public.duels set status = 'expired' where id = p_duel and status = 'pending';
    raise exception 'duel expired' using errcode = 'P0001'; end if;
  v_other := case when v_uid = d.user_a then d.user_b else d.user_a end;
  if not p_accept then
    update public.duels set status = 'declined', finished_at = now() where id = p_duel;
    perform public._duel_notify(v_other, case when d.kind = 'quick' then 'Opponent-ku wuu diiday' else 'Challenge waa la diiday' end,
      public._duel_name(v_uid) || case when d.kind = 'quick' then ' ma aqbalin ciyaarta.' else ' ma aqbalin challenge-kaaga.' end);
    return;
  end if;
  if not public._duel_has_account(v_uid, d.game) then raise exception 'game account required' using errcode = 'P0001'; end if;
  if v_uid = d.user_a then update public.duels set a_ok = true where id = p_duel; d.a_ok := true;
  else update public.duels set b_ok = true where id = p_duel; d.b_ok := true; end if;
  if d.a_ok and d.b_ok then
    if exists (select 1 from public.duels x where x.status = 'ready' and x.id <> p_duel and (d.user_a in (x.user_a, x.user_b) or d.user_b in (x.user_a, x.user_b))) then
      raise exception 'duel busy' using errcode = 'P0001'; end if;
    perform public._duel_start(p_duel);
    perform public._duel_notify(v_other, 'Ciyaarta waa diyaar', public._duel_name(v_uid) || ' ayaa aqbalay. Gal Match Room.',
      (select match_id from public.duels where id = p_duel));
  end if;
end $$;
revoke all on function public.duel_respond(uuid, boolean) from public, anon;
grant execute on function public.duel_respond(uuid, boolean) to authenticated;

create or replace function public.duel_cancel(p_duel uuid) returns void
language sql security definer set search_path = '' as $$
  update public.duels set status = 'cancelled', finished_at = now()
   where id = p_duel and user_a = (select auth.uid()) and status = 'pending' and kind in ('challenge', 'open');
$$;
revoke all on function public.duel_cancel(uuid) from public, anon;
grant execute on function public.duel_cancel(uuid) to authenticated;

-- ---------- Open challenge ----------
create or replace function public.duel_open_create(p_game text, p_format text default 'best_of_1') returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_id uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_game not in ('efootball', 'fcmobile') or p_format not in ('best_of_1', 'best_of_3') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  perform public._duel_cleanup();
  if not public._duel_has_account(v_uid, p_game) then raise exception 'game account required' using errcode = 'P0001'; end if;
  if (select count(*) from public.duels d where d.status = 'pending' and d.kind in ('challenge', 'open') and d.user_a = v_uid) >= 5 then
    raise exception 'duel limit' using errcode = 'P0001'; end if;
  insert into public.duels (kind, game, match_format, user_a, a_ok, expires_at)
  values ('open', p_game, p_format, v_uid, true, now() + interval '2 hours') returning id into v_id;
  return v_id;
end $$;
revoke all on function public.duel_open_create(text, text) from public, anon;
grant execute on function public.duel_open_create(text, text) to authenticated;

create or replace function public.duel_open_list(p_game text default null)
returns table(duel_id uuid, user_id uuid, name text, username text, avatar_url text, rating integer, tier text, game text, match_format text, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select d.id, d.user_a, coalesce(nullif(btrim(p.display_name), ''), p.username, 'Ciyaartoy'), p.username, p.avatar_url,
         coalesce(r.rating, 1000), public.rating_tier(coalesce(r.rating, 1000)), d.game, d.match_format, d.created_at
    from public.duels d join public.profiles p on p.id = d.user_a
    left join public.player_ratings r on r.user_id = d.user_a
   where d.kind = 'open' and d.status = 'pending' and d.expires_at > now() and d.user_b is null
     and d.user_a <> (select auth.uid()) and (p_game is null or d.game = p_game)
   order by d.created_at desc limit 50;
$$;
revoke all on function public.duel_open_list(text) from public, anon;
grant execute on function public.duel_open_list(text) to authenticated;

create or replace function public.duel_open_join(p_duel uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where id = p_duel for update;
  if not found or d.kind <> 'open' or d.status <> 'pending' or d.user_b is not null or d.expires_at < now() or d.user_a = v_uid then
    raise exception 'duel expired' using errcode = 'P0001'; end if;
  if not public._duel_has_account(v_uid, d.game) then raise exception 'game account required' using errcode = 'P0001'; end if;
  if public._duel_busy(v_uid) or public._duel_busy(d.user_a) then raise exception 'duel busy' using errcode = 'P0001'; end if;
  update public.duels set user_b = v_uid, b_ok = true where id = p_duel;
  perform public._duel_start(p_duel);
  perform public._duel_notify(d.user_a, 'Challenge-kaaga waa la aqbalay', public._duel_name(v_uid) || ' ayaa ku biiray. Gal Match Room.',
    (select match_id from public.duels where id = p_duel));
end $$;
revoke all on function public.duel_open_join(uuid) from public, anon;
grant execute on function public.duel_open_join(uuid) to authenticated;

-- ---------- result ----------
create or replace function public.duel_report(p_match uuid, p_my integer, p_opp integer) returns text
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype; o public.duel_reports%rowtype; v_opp uuid;
        v_mine integer; v_theirs integer; v_win uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where match_id = p_match for update;
  if not found or d.status <> 'ready' or v_uid not in (d.user_a, d.user_b) then
    raise exception 'duel not found' using errcode = 'P0002'; end if;
  if p_my is null or p_opp is null or p_my < 0 or p_opp < 0 or p_my > 99 or p_opp > 99 then
    raise exception 'invalid score' using errcode = 'P0001'; end if;
  if p_my = p_opp then raise exception 'tie' using errcode = 'P0001'; end if;
  v_opp := case when v_uid = d.user_a then d.user_b else d.user_a end;
  insert into public.duel_reports (match_id, user_id, my_score, opp_score) values (p_match, v_uid, p_my, p_opp)
  on conflict (match_id, user_id) do update set my_score = excluded.my_score, opp_score = excluded.opp_score, created_at = now();
  select * into o from public.duel_reports where match_id = p_match and user_id = v_opp;
  if not found then
    perform public._duel_notify(v_opp, 'Natiijo la gudbiyay', public._duel_name(v_uid) || ' ayaa gudbiyay natiijada. Hubi oo gudbi taada.', p_match);
    return 'waiting';
  end if;
  if o.my_score = p_opp and o.opp_score = p_my then
    v_win := case when p_my > p_opp then v_uid else v_opp end;
    -- home = user_a
    if v_uid = d.user_a then v_mine := p_my; v_theirs := p_opp; else v_mine := p_opp; v_theirs := p_my; end if;
    perform public._duel_finish(d.id, v_win, v_mine, v_theirs);
    return 'finished';
  end if;
  delete from public.duel_reports where match_id = p_match;
  update public.duels set mismatches = mismatches + 1 where id = d.id;
  if d.mismatches + 1 >= 3 then
    update public.matches set status = 'cancelled' where id = p_match;
    update public.tournaments set status = 'cancelled' where id = d.tournament_id;
    update public.duels set status = 'cancelled', finished_at = now() where id = d.id;
    return 'cancelled';
  end if;
  return 'mismatch';
end $$;
revoke all on function public.duel_report(uuid, integer, integer) from public, anon;
grant execute on function public.duel_report(uuid, integer, integer) to authenticated;

create or replace function public.duel_forfeit(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where match_id = p_match for update;
  if not found or d.status <> 'ready' or v_uid not in (d.user_a, d.user_b) then
    raise exception 'duel not found' using errcode = 'P0002'; end if;
  perform public._duel_finish(d.id, case when v_uid = d.user_a then d.user_b else d.user_a end, null, null);
end $$;
revoke all on function public.duel_forfeit(uuid) from public, anon;
grant execute on function public.duel_forfeit(uuid) to authenticated;

-- ---------- what the app reads ----------
create or replace function public._duel_json(p_duel uuid, p_uid uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'id', d.id, 'kind', d.kind, 'game', d.game, 'match_format', d.match_format, 'status', d.status,
    'match_id', d.match_id, 'mismatches', d.mismatches,
    'expires_in', greatest(0, extract(epoch from d.expires_at - now())::int),
    'me_ok', case when p_uid = d.user_a then d.a_ok else d.b_ok end,
    'opp_ok', case when p_uid = d.user_a then d.b_ok else d.a_ok end,
    'i_started', p_uid = d.user_a,
    'my_report', (select jsonb_build_object('my', r.my_score, 'opp', r.opp_score) from public.duel_reports r where r.match_id = d.match_id and r.user_id = p_uid),
    'opp_reported', exists (select 1 from public.duel_reports r where r.match_id = d.match_id and r.user_id <> p_uid),
    'opponent', (select jsonb_build_object('id', o.id, 'name', coalesce(nullif(btrim(o.display_name), ''), o.username, 'Ciyaartoy'),
                   'username', o.username, 'avatar_url', o.avatar_url,
                   'in_game_name', (select g.in_game_name from public.game_accounts g where g.user_id = o.id and g.game = d.game),
                   'rating', coalesce(pr.rating, 1000), 'tier', public.rating_tier(coalesce(pr.rating, 1000)))
                  from public.profiles o left join public.player_ratings pr on pr.user_id = o.id
                 where o.id = case when p_uid = d.user_a then d.user_b else d.user_a end)
  ) from public.duels d where d.id = p_duel;
$$;
revoke all on function public._duel_json(uuid, uuid) from public, anon, authenticated;

create or replace function public.duel_overview() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); q public.duel_queue%rowtype; v_duel uuid; v_last jsonb; ld public.duels%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  perform public._duel_cleanup();
  perform public._quick_try_match(v_uid);
  select * into q from public.duel_queue where user_id = v_uid;
  select d.id into v_duel from public.duels d
   where v_uid in (d.user_a, d.user_b) and (d.status = 'ready' or (d.status = 'pending' and d.kind = 'quick'))
   order by d.created_at desc limit 1;
  select * into ld from public.duels d
   where v_uid in (d.user_a, d.user_b)
     and ((d.status = 'finished' and d.finished_at > now() - interval '10 minutes')
          or (d.kind = 'quick' and d.status in ('declined', 'expired', 'cancelled')
              and coalesce(d.finished_at, d.expires_at) > now() - interval '2 minutes'))
   order by coalesce(d.finished_at, d.expires_at) desc limit 1;
  if found then
    v_last := public._duel_json(ld.id, v_uid) || jsonb_build_object(
      'won', (select e.won from public.rating_events e where e.match_id = ld.match_id and e.user_id = v_uid and e.kind = 'match'),
      'delta', (select e.delta from public.rating_events e where e.match_id = ld.match_id and e.user_id = v_uid and e.kind = 'match'),
      'rating_after', (select e.rating_after from public.rating_events e where e.match_id = ld.match_id and e.user_id = v_uid and e.kind = 'match'),
      'xp', (select e.xp from public.rating_events e where e.match_id = ld.match_id and e.user_id = v_uid and e.kind = 'match'),
      'my_score', (select case when v_uid = ld.user_a then m.home_score else m.away_score end from public.matches m where m.id = ld.match_id),
      'opp_score', (select case when v_uid = ld.user_a then m.away_score else m.home_score end from public.matches m where m.id = ld.match_id),
      'i_won', (select tp.user_id = v_uid from public.matches m join public.tournament_participants tp on tp.id = m.winner_participant_id where m.id = ld.match_id));
  end if;
  return jsonb_build_object(
    'queue', case when q.user_id is null then null
                  else jsonb_build_object('game', q.game, 'match_format', q.match_format, 'waited', extract(epoch from now() - q.joined_at)::int) end,
    'duel', case when v_duel is null then null else public._duel_json(v_duel, v_uid) end,
    'incoming', coalesce((select jsonb_agg(public._duel_json(d.id, v_uid) order by d.created_at desc) from public.duels d
                           where d.status = 'pending' and d.kind = 'challenge' and d.user_b = v_uid and d.expires_at > now()), '[]'::jsonb),
    'outgoing', coalesce((select jsonb_agg(public._duel_json(d.id, v_uid) order by d.created_at desc) from public.duels d
                           where d.status = 'pending' and d.kind in ('challenge', 'open') and d.user_a = v_uid and d.expires_at > now()), '[]'::jsonb),
    'last', v_last);
end $$;
revoke all on function public.duel_overview() from public, anon;
grant execute on function public.duel_overview() to authenticated;
