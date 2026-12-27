-- 0074 (Koobkit 1.11.2): real watch time, followers' notifications, 5 messages before a request is accepted, player list.

-- 1) REAL watch time: the viewer's app pings every ~30 s while it is connected to a LIVE match.
create table if not exists public.live_viewer_sessions (
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  tournament_id uuid not null references public.tournaments(id) on delete cascade,
  first_seen timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  seconds integer not null default 0,
  primary key (match_id, user_id)
);
create index if not exists live_viewer_sessions_t_idx on public.live_viewer_sessions(tournament_id);
alter table public.live_viewer_sessions enable row level security;
revoke all on public.live_viewer_sessions from anon, authenticated;

create or replace function public.live_viewer_ping(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_t uuid;
begin
  if v_uid is null then return; end if;
  -- only people who really got a viewer token for this match count
  select u.tournament_id into v_t from public.livekit_usage u
   where u.match_id = p_match and u.user_id = v_uid and u.role = 'viewer' limit 1;
  if v_t is null then return; end if;
  insert into public.live_viewer_sessions(match_id, user_id, tournament_id) values (p_match, v_uid, v_t)
  on conflict (match_id, user_id) do update
    set seconds = public.live_viewer_sessions.seconds
                  + case when now() - public.live_viewer_sessions.last_seen <= interval '90 seconds'
                         then least(90, extract(epoch from (now() - public.live_viewer_sessions.last_seen))::int) else 0 end,
        last_seen = now();
end $$;
revoke all on function public.live_viewer_ping(uuid) from public, anon;
grant execute on function public.live_viewer_ping(uuid) to authenticated;

-- watch_minutes of the cards: the REAL pings when there are any, else the old upper-bound estimate
create or replace function public.tournament_cards(p_ids uuid[])
returns table(tournament_id uuid, final_match_id uuid,
  home_name text, home_username text, home_photo text, away_name text, away_username text, away_photo text,
  home_score integer, away_score integer, winner_name text, winner_username text, winner_photo text,
  duration_min integer, viewers_total integer, watch_minutes integer, follows_gained integer, joined integer,
  prize_cents integer, finished_at timestamptz)
language sql stable security definer set search_path = '' as $$
  with ts as (
    select * from public.tournaments where id = any(p_ids) and deleted_at is null limit 60
  ),
  fin as (
    select distinct on (m.tournament_id) m.*
      from public.matches m join ts on ts.id = m.tournament_id
     where m.status = 'finished' and not m.is_bye
     order by m.tournament_id, m.round desc, m.match_index desc
  )
  select ts.id, fin.id,
    coalesce(hp.display_name, ht.name), hp.username, hp.avatar_url,
    coalesce(ap.display_name, at.name), ap.username, ap.avatar_url,
    fin.home_score, fin.away_score,
    coalesce(wp.display_name, wt.name), wp.username, wp.avatar_url,
    case when fin.started_at is not null and fin.finished_at is not null
         then greatest(0, round(extract(epoch from (fin.finished_at - fin.started_at)) / 60))::int end,
    (select count(distinct u.user_id)::int from public.livekit_usage u where u.tournament_id = ts.id and u.role = 'viewer'),
    case when exists (select 1 from public.live_viewer_sessions s where s.tournament_id = ts.id)
      then (select round(coalesce(sum(s.seconds), 0) / 60.0)::int from public.live_viewer_sessions s where s.tournament_id = ts.id)
      else (select coalesce(round(sum(x.mins)), 0)::int from (
        select least(120, greatest(0, extract(epoch from (coalesce(max(m2.finished_at), now()) - min(u.issued_at))) / 60)) as mins
          from public.livekit_usage u join public.matches m2 on m2.id = u.match_id
         where u.tournament_id = ts.id and u.role = 'viewer'
         group by u.match_id, u.user_id) x) end,
    (select count(*)::int from public.user_follows f
      where f.followed_id = ts.created_by and f.created_at >= ts.created_at
        and f.created_at <= coalesce((select max(m3.finished_at) from public.matches m3 where m3.tournament_id = ts.id), now())),
    (select count(*)::int from public.tournament_participants tp where tp.tournament_id = ts.id),
    case ts.prize_kind
      when 'fixed' then ts.prize_value
      when 'percent' then round(ts.entry_fee_cents::numeric * (select count(*) from public.tournament_participants tp where tp.tournament_id = ts.id) * ts.prize_value / 10000)::int
      else 0 end,
    (select max(m4.finished_at) from public.matches m4 where m4.tournament_id = ts.id)
  from ts
  left join fin on fin.tournament_id = ts.id
  left join public.tournament_participants hpt on hpt.id = fin.home_participant_id
  left join public.public_profiles hp on hp.id = hpt.user_id
  left join public.sport_teams ht on ht.id = hpt.team_id
  left join public.tournament_participants apt on apt.id = fin.away_participant_id
  left join public.public_profiles ap on ap.id = apt.user_id
  left join public.sport_teams at on at.id = apt.team_id
  left join public.tournament_participants wpt on wpt.id = fin.winner_participant_id
  left join public.public_profiles wp on wp.id = wpt.user_id
  left join public.sport_teams wt on wt.id = wpt.team_id;
$$;
revoke all on function public.tournament_cards(uuid[]) from public, anon;
grant execute on function public.tournament_cards(uuid[]) to authenticated;

-- 2) A person who is not yet accepted may send up to 5 messages; the 6th is refused.
create or replace function chat_private.enforce_request() returns trigger
language plpgsql security definer set search_path = '' as $$
declare k text; other uuid; r public.chat_requests%rowtype; friends boolean; sent integer;
begin
  select kind into k from public.chat_conversations where id = new.conversation_id;
  if k is distinct from 'dm' then return new; end if;
  select user_id into other from public.chat_members
   where conversation_id = new.conversation_id and user_id <> new.sender_id limit 1;
  if other is null then return new; end if;
  select * into r from public.chat_requests where conversation_id = new.conversation_id;
  if found then
    if r.status = 'accepted' then return new; end if;
    if new.sender_id = r.recipient_id then
      update public.chat_requests set status = 'accepted' where conversation_id = r.conversation_id;
      return new;
    end if;
    if r.status = 'pending' then
      select count(*) into sent from public.chat_messages m
       where m.conversation_id = new.conversation_id and m.sender_id = new.sender_id and m.deleted_at is null;
      if sent >= 5 then raise exception 'request limit' using errcode = 'P0001'; end if;
      return new;
    end if;
    raise exception 'request pending' using errcode = 'P0001';
  end if;
  select exists (select 1 from public.user_follows a join public.user_follows b
                   on a.follower_id = b.followed_id and a.followed_id = b.follower_id
                  where a.follower_id = new.sender_id and a.followed_id = other) into friends;
  if friends or exists (select 1 from public.chat_messages m
                         where m.conversation_id = new.conversation_id and m.sender_id = other) then
    insert into public.chat_requests(conversation_id, sender_id, recipient_id, status)
    values (new.conversation_id, new.sender_id, other, 'accepted');
  else
    insert into public.chat_requests(conversation_id, sender_id, recipient_id, status)
    values (new.conversation_id, new.sender_id, other, 'pending');
  end if;
  return new;
end $$;

-- the recipient is told once about a new request (tap = the Requests page)
create or replace function chat_private.notify_request() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_name text;
begin
  if new.status <> 'pending' then return new; end if;
  if exists (select 1 from public.chat_blocks b where b.blocker_id = new.recipient_id and b.blocked_id = new.sender_id) then return new; end if;
  select coalesce(nullif(btrim(display_name), ''), username, 'Qof') into v_name from public.profiles where id = new.sender_id;
  insert into public.notifications (user_id, kind, sender, title, body, ref)
  values (new.recipient_id, 'info', v_name, 'Fariin codsi ah', v_name || ' ayaa kuu soo diray fariin. Fur Chat > Codsiyada.', 'requests');
  return new;
exception when others then
  return new;
end $$;
drop trigger if exists chat_requests_notify on public.chat_requests;
create trigger chat_requests_notify after insert on public.chat_requests
  for each row execute function chat_private.notify_request();

-- 3) FOLLOWERS: everybody who follows a player is told how his match ended (follow both ways = friends, same rule)
create or replace function public._notify_followers_result() returns trigger
language plpgsql security definer set search_path = '' as $$
declare hu uuid; au uuid; wu uuid; lu uuid; hn text; an text; wn text; ln text; tn text; r record; subj uuid; body text; score text;
begin
  if new.is_bye or new.home_participant_id is null or new.away_participant_id is null then return new; end if;
  select user_id into hu from public.tournament_participants where id = new.home_participant_id;
  select user_id into au from public.tournament_participants where id = new.away_participant_id;
  if hu is null or au is null then return new; end if;
  if new.winner_participant_id = new.home_participant_id then wu := hu; lu := au;
  elsif new.winner_participant_id = new.away_participant_id then wu := au; lu := hu;
  else return new; end if;
  select coalesce(nullif(btrim(display_name), ''), username, '?') into wn from public.profiles where id = wu;
  select coalesce(nullif(btrim(display_name), ''), username, '?') into ln from public.profiles where id = lu;
  select name into tn from public.tournaments where id = new.tournament_id;
  score := case when new.home_score is not null and new.away_score is not null
                then ' (' || new.home_score || '-' || new.away_score || ')' else '' end;
  for r in select distinct f.follower_id from public.user_follows f
            where f.followed_id in (wu, lu) and f.follower_id not in (hu, au) loop
    if exists (select 1 from public.user_follows x where x.follower_id = r.follower_id and x.followed_id = wu)
      then body := wn || ' ayaa badiyay ' || ln || score || ' tartanka ' || tn || '.';
      else body := ln || ' ayaa looga badiyay ' || wn || score || ' tartanka ' || tn || '.'; end if;
    insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
    values (r.follower_id, 'match_result', 'System', 'Natiijo: qof aad follow-garaysid', body, new.id, new.tournament_id);
  end loop;
  return new;
exception when others then
  return new;
end $$;
revoke all on function public._notify_followers_result() from public, anon, authenticated;
drop trigger if exists matches_notify_followers on public.matches;
create trigger matches_notify_followers after update of status on public.matches
  for each row when (new.status = 'finished' and old.status is distinct from 'finished')
  execute function public._notify_followers_result();

-- a followed organizer opens a new public tournament -> his followers hear about it
create or replace function public._notify_followers_new_tournament() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_name text; r record;
begin
  if new.created_by is null or new.status <> 'open' or coalesce(new.visibility, 'public') <> 'public' then return new; end if;
  select coalesce(nullif(btrim(display_name), ''), username, '?') into v_name from public.profiles where id = new.created_by;
  for r in select f.follower_id from public.user_follows f where f.followed_id = new.created_by loop
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
    values (r.follower_id, 'info', 'System', 'Tartan cusub', v_name || ' ayaa sameeyay tartanka ' || new.name || '.', new.id);
  end loop;
  return new;
exception when others then
  return new;
end $$;
revoke all on function public._notify_followers_new_tournament() from public, anon, authenticated;
drop trigger if exists tournaments_notify_followers on public.tournaments;
create trigger tournaments_notify_followers after insert on public.tournaments
  for each row execute function public._notify_followers_new_tournament();

-- the ORGANIZER also hears that his tournament finished (the players already did)
create or replace function public._notify_organizer_finished() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.created_by is not null and not exists (select 1 from public._tournament_users(new.id) u where u.user_id = new.created_by) then
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
    values (new.created_by, 'tournament_finished', 'System', 'Tartanku wuu dhammaaday', new.name || ' waa dhammaaday.', new.id);
  end if;
  return new;
exception when others then
  return new;
end $$;
revoke all on function public._notify_organizer_finished() from public, anon, authenticated;
drop trigger if exists tournaments_notify_organizer_finished on public.tournaments;
create trigger tournaments_notify_organizer_finished after update of status on public.tournaments
  for each row when (new.status = 'finished' and old.status is distinct from 'finished')
  execute function public._notify_organizer_finished();

-- 4) Player + referee list of ONE tournament (picture, game account name) for the "Aan bilaaban" and "Dhamaaday" cards
create or replace function public.tournament_people(p_tournament uuid)
returns table(user_id uuid, role text, display_name text, username text, avatar_url text, in_game_name text)
language sql stable security definer set search_path = '' as $$
  with t as (select * from public.tournaments tt where tt.id = p_tournament and tt.deleted_at is null
              and (tt.visibility = 'public' or tt.created_by = (select auth.uid()) or public.is_staff()
                   or exists (select 1 from public.tournament_participants x where x.tournament_id = p_tournament and x.user_id = (select auth.uid())))),
  ppl as (
    select tp.user_id as uid, 'player'::text as r from public.tournament_participants tp join t on t.id = tp.tournament_id where tp.user_id is not null
    union all
    select m.user_id, 'referee' from public.tournament_moderators m join t on t.id = m.tournament_id
    union all
    select mm.referee_id, 'referee' from public.matches mm join t on t.id = mm.tournament_id where mm.referee_id is not null
    union all
    select t.created_by, 'organizer' from t where t.created_by is not null
  )
  select p.uid, (array_agg(p.r order by case p.r when 'organizer' then 0 when 'referee' then 1 else 2 end))[1], pr.display_name, pr.username, pr.avatar_url, ga.in_game_name
    from ppl p
    join public.public_profiles pr on pr.id = p.uid
    left join t on true
    left join public.game_accounts ga on ga.user_id = p.uid and ga.game = t.game
   group by p.uid, pr.display_name, pr.username, pr.avatar_url, ga.in_game_name
   order by min(case p.r when 'organizer' then 0 when 'referee' then 1 else 2 end), pr.display_name;
$$;
revoke all on function public.tournament_people(uuid) from public, anon;
grant execute on function public.tournament_people(uuid) to authenticated;
