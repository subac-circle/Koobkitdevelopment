-- 0080 (Koobkit 1.14.0, phase E3): match reliability (check-in, countdown, no-show claim) + disputes with evidence.
-- Rollback: supabase/rollback/0080_reliability_disputes_down.sql

create table if not exists public.match_checkins (
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  at timestamptz not null default now(),
  primary key (match_id, user_id)
);
create table if not exists public.match_disputes (
  id uuid primary key default gen_random_uuid(),
  match_id uuid not null references public.matches(id) on delete cascade,
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  reason text not null check (reason in ('cheating', 'wrong_result', 'disconnect', 'fake_evidence', 'referee_problem', 'no_show')),
  details text check (details is null or char_length(details) <= 1000),
  status text not null default 'open' check (status in ('open', 'resolved', 'dismissed')),
  decision text check (decision is null or decision in ('dismiss', 'winner', 'replay', 'warn')),
  note text check (note is null or char_length(note) <= 500),
  decided_by uuid references public.profiles(id) on delete set null,
  decided_at timestamptz,
  created_at timestamptz not null default now()
);
create unique index if not exists match_disputes_open_uq on public.match_disputes (match_id, reporter_id) where status = 'open';
create index if not exists match_disputes_match_idx on public.match_disputes (match_id, status);
create table if not exists public.dispute_evidence (
  id uuid primary key default gen_random_uuid(),
  dispute_id uuid not null references public.match_disputes(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  path text not null,
  created_at timestamptz not null default now()
);
alter table public.match_checkins enable row level security;
alter table public.match_disputes enable row level security;
alter table public.dispute_evidence enable row level security;
revoke all on public.match_checkins, public.match_disputes, public.dispute_evidence from anon, authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('evidence', 'evidence', true, 1500000, array['image/jpeg'])
on conflict (id) do nothing;

-- ---------- helpers ----------
create or replace function public._is_player(p_match uuid, p_user uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public._match_users(p_match) mu where mu.user_id = p_user);
$$;
revoke all on function public._is_player(uuid, uuid) from public, anon, authenticated;

-- who may decide a dispute of this match: staff, the organizer, the assigned referee, a moderator of the tournament
create or replace function public._can_review(p_match uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select public.is_staff() or exists (
    select 1 from public.matches m join public.tournaments t on t.id = m.tournament_id
     where m.id = p_match
       and (t.created_by = (select auth.uid()) or m.referee_id = (select auth.uid())
            or exists (select 1 from public.tournament_moderators tm where tm.tournament_id = t.id and tm.user_id = (select auth.uid()))));
$$;
revoke all on function public._can_review(uuid) from public, anon, authenticated;

create or replace function public._dispute_reviewers(p_match uuid) returns setof uuid
language sql stable security definer set search_path = '' as $$
  select x from (
    select t.created_by as x from public.matches m join public.tournaments t on t.id = m.tournament_id where m.id = p_match
    union select m.referee_id from public.matches m where m.id = p_match
    union select tm.user_id from public.matches m join public.tournament_moderators tm on tm.tournament_id = m.tournament_id where m.id = p_match
    union select p.id from public.profiles p
           where p.role in ('owner', 'referee')
             and exists (select 1 from public.matches m join public.tournaments t on t.id = m.tournament_id
                          where m.id = p_match and (t.is_duel or t.created_by is null))
  ) q where x is not null and not public._is_player(p_match, x);
$$;
revoke all on function public._dispute_reviewers(uuid) from public, anon, authenticated;

-- 10 minutes after the start / the scheduled time
create or replace function public._match_deadline(p_match uuid) returns timestamptz
language sql stable security definer set search_path = '' as $$
  select case when m.status = 'live' then coalesce(m.started_at, m.scheduled_at) else m.scheduled_at end + interval '10 minutes'
    from public.matches m where m.id = p_match;
$$;
revoke all on function public._match_deadline(uuid) from public, anon, authenticated;

create or replace function public._can_evidence(p_name text) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_d uuid; v_m uuid;
begin
  if v_uid is null then return false; end if;
  if split_part(p_name, '/', 1) !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then return false; end if;
  v_d := split_part(p_name, '/', 1)::uuid;
  if split_part(p_name, '/', 2) not like (v_uid::text || '\_%') then return false; end if;
  select match_id into v_m from public.match_disputes where id = v_d and status = 'open';
  return v_m is not null and public._is_player(v_m, v_uid);
end $$;
revoke all on function public._can_evidence(text) from public, anon;
grant execute on function public._can_evidence(text) to authenticated;
drop policy if exists evidence_insert on storage.objects;
create policy evidence_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'evidence' and public._can_evidence(name));

create or replace function public._rating_revert(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare e record;
begin
  for e in select * from public.rating_events where match_id = p_match and kind = 'match' loop
    update public.player_ratings
       set rating = rating - e.delta, matches = greatest(matches - 1, 0),
           wins = greatest(wins - case when e.won then 1 else 0 end, 0),
           losses = greatest(losses - case when e.won then 0 else 1 end, 0),
           streak = 0, xp = greatest(xp - e.xp, 0), updated_at = now()
     where user_id = e.user_id;
  end loop;
  delete from public.rating_events where match_id = p_match and kind = 'match';
end $$;
revoke all on function public._rating_revert(uuid) from public, anon, authenticated;

-- ---------- check-in / countdown / no-show ----------
create or replace function public.match_checkin(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into m from public.matches where id = p_match;
  if not found or m.is_bye or m.status not in ('ready', 'scheduled', 'live') then raise exception 'match not live' using errcode = 'P0001'; end if;
  if not public._is_player(p_match, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  insert into public.match_checkins (match_id, user_id) values (p_match, v_uid) on conflict do nothing;
end $$;
revoke all on function public.match_checkin(uuid) from public, anon;
grant execute on function public.match_checkin(uuid) to authenticated;

create or replace function public.my_checkins()
returns table(match_id uuid, tournament_name text, game text, is_duel boolean, opponent_id uuid, opponent_name text, opponent_photo text,
  status text, scheduled_at timestamptz, deadline timestamptz, i_checked_in boolean, opp_checked_in boolean, can_claim boolean, disputed boolean)
language sql stable security definer set search_path = '' as $$
  with mine as (
    select m.id as mid, t.name as tname, t.game as g, t.is_duel as duel, m.status as st, m.scheduled_at as sch,
           public._match_deadline(m.id) as dl,
           coalesce(opu.user_id, opst.owner_id) as opp
      from public.tournament_participants me
      left join public.sport_teams mst on mst.id = me.team_id
      join public.matches m on me.id in (m.home_participant_id, m.away_participant_id) and not m.is_bye
      join public.tournaments t on t.id = m.tournament_id
      left join public.tournament_participants op on op.id = case when me.id = m.home_participant_id then m.away_participant_id else m.home_participant_id end
      left join public.sport_teams opst on opst.id = op.team_id
      left join public.tournament_participants opu on opu.id = op.id
     where coalesce(me.user_id, mst.owner_id) = (select auth.uid())
       and m.status in ('ready', 'scheduled', 'live')
       and (t.is_duel or m.status = 'live' or m.scheduled_at <= now() + interval '60 minutes')
  )
  select mine.mid, mine.tname, mine.g, mine.duel, mine.opp, coalesce(nullif(btrim(p.display_name), ''), p.username, 'Ciyaartoy'), p.avatar_url,
         mine.st, mine.sch, mine.dl,
         exists (select 1 from public.match_checkins c where c.match_id = mine.mid and c.user_id = (select auth.uid())),
         exists (select 1 from public.match_checkins c where c.match_id = mine.mid and c.user_id = mine.opp),
         (exists (select 1 from public.match_checkins c where c.match_id = mine.mid and c.user_id = (select auth.uid()))
          and not exists (select 1 from public.match_checkins c where c.match_id = mine.mid and c.user_id = mine.opp)
          and mine.dl is not null and now() >= mine.dl
          and not exists (select 1 from public.match_disputes dd where dd.match_id = mine.mid and dd.status = 'open')),
         exists (select 1 from public.match_disputes dd where dd.match_id = mine.mid and dd.status = 'open')
    from mine left join public.profiles p on p.id = mine.opp
   order by coalesce(mine.sch, mine.dl) nulls last;
$$;
revoke all on function public.my_checkins() from public, anon;
grant execute on function public.my_checkins() to authenticated;

-- creates an open dispute and tells the reviewers + the other player (internal: used by dispute_open, no-show and duel mismatches)
create or replace function public._dispute_create(p_match uuid, p_reporter uuid, p_reason text, p_details text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_id uuid; r uuid; v_name text := public._duel_name(p_reporter); v_label text; mu record;
begin
  insert into public.match_disputes (match_id, reporter_id, reason, details)
  values (p_match, p_reporter, p_reason, nullif(btrim(coalesce(p_details, '')), '')) returning id into v_id;
  v_label := case p_reason when 'cheating' then 'khiyaano' when 'wrong_result' then 'natiijo khaldan' when 'disconnect' then 'goynta xiriirka'
    when 'fake_evidence' then 'caddayn been ah' when 'referee_problem' then 'dhibaato referee' else 'opponent ma iman (no-show)' end;
  for r in select * from public._dispute_reviewers(p_match) loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, ref)
    values (r, 'info', 'System', 'Cabasho cusub', v_name || ' ayaa cabasho ka furay ciyaar: ' || v_label || '. Dib u eeg.', p_match, 'dispute');
  end loop;
  for mu in select user_id from public._match_users(p_match) where user_id <> p_reporter loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, ref)
    values (mu.user_id, 'info', 'System', 'Cabasho ciyaartaada ku saabsan', v_name || ' ayaa cabasho ka furay ciyaartiinna (' || v_label || '). Waad ku dari kartaa caddayn.', p_match, 'dispute');
  end loop;
  return v_id;
end $$;
revoke all on function public._dispute_create(uuid, uuid, text, text) from public, anon, authenticated;

create or replace function public.match_claim_noshow(p_match uuid) returns text
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); ok boolean; d public.duels%rowtype; v_opp uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select c.can_claim into ok from public.my_checkins() c where c.match_id = p_match;
  if not coalesce(ok, false) then raise exception 'no-show not yet' using errcode = 'P0001'; end if;
  select * into d from public.duels where match_id = p_match and status = 'ready';
  if found then
    v_opp := case when v_uid = d.user_a then d.user_b else d.user_a end;
    perform public._duel_finish(d.id, v_uid, null, null);
    perform public._duel_notify(v_opp, 'Ciyaarta waad lumisay', public._duel_name(v_uid) || ' ayaa guuleystay: ma aadan imaan (no-show).', p_match);
    return 'won';
  end if;
  perform public._dispute_create(p_match, v_uid, 'no_show', 'Waan diyaar ahaa (check-in), opponent-ku ma iman 10 daqiiqo gudahood.');
  return 'dispute';
end $$;
revoke all on function public.match_claim_noshow(uuid) from public, anon;
grant execute on function public.match_claim_noshow(uuid) to authenticated;

-- ---------- disputes ----------
create or replace function public.dispute_open(p_match uuid, p_reason text, p_details text default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_reason not in ('cheating', 'wrong_result', 'disconnect', 'fake_evidence', 'referee_problem', 'no_show') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into m from public.matches where id = p_match;
  if not found or not public._is_player(p_match, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  if not (m.status in ('live', 'ready', 'scheduled', 'cancelled') or (m.status = 'finished' and m.finished_at > now() - interval '48 hours')) then
    raise exception 'dispute too late' using errcode = 'P0001'; end if;
  if exists (select 1 from public.match_disputes x where x.match_id = p_match and x.reporter_id = v_uid and x.status = 'open') then
    raise exception 'dispute exists' using errcode = 'P0001'; end if;
  return public._dispute_create(p_match, v_uid, p_reason, p_details);
end $$;
revoke all on function public.dispute_open(uuid, text, text) from public, anon;
grant execute on function public.dispute_open(uuid, text, text) to authenticated;

create or replace function public.dispute_evidence_add(p_dispute uuid, p_path text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); x public.match_disputes%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into x from public.match_disputes where id = p_dispute;
  if not found or x.status <> 'open' or not public._is_player(x.match_id, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  if p_path is null or left(p_path, length(p_dispute::text || '/' || v_uid::text || '_')) <> (p_dispute::text || '/' || v_uid::text || '_') then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  if (select count(*) from public.dispute_evidence e where e.dispute_id = p_dispute and e.user_id = v_uid) >= 5 then
    raise exception 'evidence limit' using errcode = 'P0001'; end if;
  insert into public.dispute_evidence (dispute_id, user_id, path) values (p_dispute, v_uid, p_path);
end $$;
revoke all on function public.dispute_evidence_add(uuid, text) from public, anon;
grant execute on function public.dispute_evidence_add(uuid, text) to authenticated;

create or replace function public._dispute_card(p_id uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'id', x.id, 'match_id', x.match_id, 'reason', x.reason, 'details', x.details, 'status', x.status, 'decision', x.decision,
    'note', x.note, 'created_at', x.created_at, 'decided_at', x.decided_at,
    'reporter_id', x.reporter_id, 'reporter_name', public._duel_name(x.reporter_id),
    'tournament_name', t.name, 'game', t.game, 'is_duel', t.is_duel,
    'evidence_count', (select count(*) from public.dispute_evidence e where e.dispute_id = x.id),
    'players', (select coalesce(jsonb_agg(jsonb_build_object('id', mu.user_id, 'name', public._duel_name(mu.user_id))), '[]'::jsonb) from public._match_users(x.match_id) mu)
  ) from public.match_disputes x join public.matches m on m.id = x.match_id join public.tournaments t on t.id = m.tournament_id where x.id = p_id;
$$;
revoke all on function public._dispute_card(uuid) from public, anon, authenticated;

create or replace function public.dispute_mine() returns jsonb
language sql stable security definer set search_path = '' as $$
  select coalesce(jsonb_agg(public._dispute_card(x.id) order by x.created_at desc), '[]'::jsonb)
    from (select d.id, d.created_at from public.match_disputes d
           where d.reporter_id = (select auth.uid()) or public._is_player(d.match_id, (select auth.uid()))
           order by d.created_at desc limit 30) x;
$$;
revoke all on function public.dispute_mine() from public, anon;
grant execute on function public.dispute_mine() to authenticated;

create or replace function public.dispute_queue() returns jsonb
language sql stable security definer set search_path = '' as $$
  select coalesce(jsonb_agg(public._dispute_card(x.id) order by (x.status = 'open') desc, x.created_at desc), '[]'::jsonb)
    from (select d.id, d.status, d.created_at from public.match_disputes d
           where public._can_review(d.match_id) and not public._is_player(d.match_id, (select auth.uid()))
             and (d.status = 'open' or d.created_at > now() - interval '30 days')
           order by (d.status = 'open') desc, d.created_at desc limit 40) x;
$$;
revoke all on function public.dispute_queue() from public, anon;
grant execute on function public.dispute_queue() to authenticated;

create or replace function public.dispute_detail(p_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); x public.match_disputes%rowtype; m public.matches%rowtype; v_rev boolean; v_card jsonb;
begin
  select * into x from public.match_disputes where id = p_id;
  if not found then raise exception 'dispute not found' using errcode = 'P0002'; end if;
  v_rev := public._can_review(x.match_id) and not public._is_player(x.match_id, v_uid);
  if not v_rev and not public._is_player(x.match_id, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  select * into m from public.matches where id = x.match_id;
  v_card := public._dispute_card(p_id);
  return v_card || jsonb_build_object(
    'can_review', v_rev and x.status = 'open',
    'match_status', m.status, 'home_user', (select coalesce(tp.user_id, st.owner_id) from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id where tp.id = m.home_participant_id),
    'home_score', m.home_score, 'away_score', m.away_score,
    'reports', case when v_rev then coalesce((select jsonb_agg(jsonb_build_object('user_id', r.user_id, 'name', public._duel_name(r.user_id), 'my', r.my_score, 'opp', r.opp_score)) from public.duel_reports r where r.match_id = x.match_id), '[]'::jsonb) else '[]'::jsonb end,
    'checkins', coalesce((select jsonb_agg(jsonb_build_object('user_id', c.user_id, 'name', public._duel_name(c.user_id), 'at', c.at)) from public.match_checkins c where c.match_id = x.match_id), '[]'::jsonb),
    'shots', coalesce((select jsonb_agg(jsonb_build_object('bucket', 'duel-shots', 'path', s.path, 'user_id', s.user_id, 'name', public._duel_name(s.user_id)) order by s.created_at) from public.duel_shots s where s.match_id = x.match_id), '[]'::jsonb),
    'evidence', coalesce((select jsonb_agg(jsonb_build_object('bucket', 'evidence', 'path', e.path, 'user_id', e.user_id, 'name', public._duel_name(e.user_id)) order by e.created_at) from public.dispute_evidence e where e.dispute_id = x.id), '[]'::jsonb)
  );
end $$;
revoke all on function public.dispute_detail(uuid) from public, anon;
grant execute on function public.dispute_detail(uuid) to authenticated;

-- changes (or sets) the winner of a knockout match; fixes the bracket and the rating
create or replace function public._set_match_winner(p_match uuid, p_winner_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; t public.tournaments%rowtype; pw uuid; keep boolean;
begin
  select * into m from public.matches where id = p_match for update;
  select * into t from public.tournaments where id = m.tournament_id;
  select tp.id into pw from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id
   where tp.id in (m.home_participant_id, m.away_participant_id) and coalesce(tp.user_id, st.owner_id) = p_winner_user;
  if pw is null then raise exception 'winner must be a participant' using errcode = 'P0001'; end if;
  if m.stage <> 'knockout' then raise exception 'cannot change' using errcode = 'P0001'; end if;
  perform set_config('app.quick_start', 'on', true);
  if m.status = 'finished' then
    if m.winner_participant_id = pw then return; end if;
    if exists (select 1 from public.rating_events where match_id = p_match and kind = 'tournament') then
      raise exception 'cannot change' using errcode = 'P0001'; end if;
    if m.next_match_id is not null then
      if (select status from public.matches where id = m.next_match_id) not in ('pending', 'ready', 'scheduled') then
        raise exception 'cannot change' using errcode = 'P0001'; end if;
      update public.matches set
        home_participant_id = case when m.next_slot = 'home' then pw else home_participant_id end,
        away_participant_id = case when m.next_slot = 'away' then pw else away_participant_id end
       where id = m.next_match_id;
    end if;
    perform public._rating_revert(p_match);
    keep := m.home_score is not null and m.away_score is not null and m.home_score <> m.away_score
            and ((m.home_score > m.away_score) = (pw = m.home_participant_id));
    update public.matches set winner_participant_id = pw,
           home_score = case when keep then home_score end, away_score = case when keep then away_score end where id = p_match;
    perform public._apply_match_rating(p_match);
  elsif m.status = 'live' or (t.is_duel and m.status = 'cancelled') then
    update public.matches set winner_participant_id = pw, home_score = null, away_score = null, status = 'finished', finished_at = now() where id = p_match;
    perform public._advance_winner(p_match);
  else
    raise exception 'cannot change' using errcode = 'P0001';
  end if;
  if t.is_duel then
    update public.duels set status = 'finished', finished_at = coalesce(finished_at, now()) where match_id = p_match;
  end if;
end $$;
revoke all on function public._set_match_winner(uuid, uuid) from public, anon, authenticated;

create or replace function public._duel_replay(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype; d public.duels%rowtype;
begin
  select * into m from public.matches where id = p_match for update;
  select * into d from public.duels where match_id = p_match;
  if not found then raise exception 'cannot change' using errcode = 'P0001'; end if;
  perform set_config('app.quick_start', 'on', true);
  if m.status = 'finished' then perform public._rating_revert(p_match); end if;
  update public.matches set status = 'live', winner_participant_id = null, home_score = null, away_score = null, finished_at = null, started_at = now() where id = p_match;
  update public.tournaments set status = 'ongoing' where id = m.tournament_id;
  update public.duels set status = 'ready', finished_at = null, mismatches = 0 where id = d.id;
  delete from public.duel_reports where match_id = p_match;
  delete from public.match_checkins where match_id = p_match;
end $$;
revoke all on function public._duel_replay(uuid) from public, anon, authenticated;

create or replace function public.dispute_resolve(p_id uuid, p_decision text, p_user uuid default null, p_note text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); x public.match_disputes%rowtype; mu record; v_text text; v_note text := nullif(btrim(coalesce(p_note, '')), '');
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_decision not in ('dismiss', 'winner', 'replay', 'warn') then raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into x from public.match_disputes where id = p_id for update;
  if not found or x.status <> 'open' then raise exception 'dispute closed' using errcode = 'P0001'; end if;
  if not public._can_review(x.match_id) or public._is_player(x.match_id, v_uid) then raise exception 'forbidden' using errcode = '42501'; end if;
  if p_decision in ('winner', 'warn') and (p_user is null or not public._is_player(x.match_id, p_user)) then
    raise exception 'bad argument' using errcode = 'P0001'; end if;
  if p_decision = 'winner' then perform public._set_match_winner(x.match_id, p_user); end if;
  if p_decision = 'replay' then perform public._duel_replay(x.match_id); end if;
  update public.match_disputes set status = case when p_decision = 'dismiss' then 'dismissed' else 'resolved' end,
         decision = p_decision, note = v_note, decided_by = v_uid, decided_at = now()
   where match_id = x.match_id and status = 'open';
  v_text := case p_decision
    when 'dismiss' then 'Cabashada waa la diiday: natiijadii way sii taagan tahay.'
    when 'winner' then 'Go''aan: ' || public._duel_name(p_user) || ' ayaa guuleystay.'
    when 'replay' then 'Go''aan: ciyaarta dib u ciyaara.'
    else 'Go''aan: ' || public._duel_name(p_user) || ' waa la ogaysiiyay (digniin).' end;
  for mu in select user_id from public._match_users(x.match_id) loop
    insert into public.notifications (user_id, kind, sender, title, body, match_id, ref)
    values (mu.user_id, 'info', 'System', 'Cabashada waa la xaliyay', v_text || coalesce(' Sabab: ' || v_note, ''), x.match_id, 'dispute');
  end loop;
  if p_decision = 'warn' then
    insert into public.notifications (user_id, kind, sender, title, body, match_id, ref)
    values (p_user, 'info', 'System', 'Digniin', 'Waxaa lagugu digay ciyaar ku saabsan cabasho.' || coalesce(' Sabab: ' || v_note, ''), x.match_id, 'dispute');
  end if;
  perform public.log_audit('dispute_resolve', 'match_disputes', p_id::text, jsonb_build_object('decision', p_decision, 'user', p_user, 'note', v_note));
end $$;
revoke all on function public.dispute_resolve(uuid, text, uuid, text) from public, anon;
grant execute on function public.dispute_resolve(uuid, text, uuid, text) to authenticated;

-- ---------- Quick Match integration ----------
create or replace function public._duel_cleanup() returns void
language plpgsql security definer set search_path = '' as $$
declare d record;
begin
  update public.duels set status = 'expired' where status = 'pending' and expires_at < now();
  delete from public.duel_queue where joined_at < now() - interval '3 minutes';
  for d in select du.* from public.duels du join public.matches m on m.id = du.match_id
            where du.status = 'ready' and m.status = 'live'
              and not exists (select 1 from public.match_disputes x where x.match_id = du.match_id and x.status = 'open')
              and (m.started_at < now() - interval '6 hours'
                   -- nobody came: no check-in, no result, no screenshot after 30 minutes
                   or (m.started_at < now() - interval '30 minutes'
                       and not exists (select 1 from public.match_checkins c where c.match_id = du.match_id)
                       and not exists (select 1 from public.duel_reports r where r.match_id = du.match_id)
                       and not exists (select 1 from public.duel_shots s where s.match_id = du.match_id))) loop
    update public.matches set status = 'cancelled' where id = d.match_id;
    update public.tournaments set status = 'cancelled' where id = d.tournament_id;
    update public.duels set status = 'cancelled', finished_at = now() where id = d.id;
  end loop;
end $$;
revoke all on function public._duel_cleanup() from public, anon, authenticated;

create or replace function public.duel_report(p_match uuid, p_my integer, p_opp integer) returns text
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); d public.duels%rowtype; o public.duel_reports%rowtype; v_opp uuid;
        v_mine integer; v_theirs integer; v_win uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into d from public.duels where match_id = p_match for update;
  if not found or d.status <> 'ready' or v_uid not in (d.user_a, d.user_b) then
    raise exception 'duel not found' using errcode = 'P0002'; end if;
  if exists (select 1 from public.match_disputes x where x.match_id = p_match and x.status = 'open') then
    raise exception 'duel disputed' using errcode = 'P0001'; end if;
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
    if v_uid = d.user_a then v_mine := p_my; v_theirs := p_opp; else v_mine := p_opp; v_theirs := p_my; end if;
    perform public._duel_finish(d.id, v_win, v_mine, v_theirs);
    return 'finished';
  end if;
  update public.duels set mismatches = mismatches + 1 where id = d.id;
  if d.mismatches + 1 >= 3 then
    -- 3 different results: a reviewer decides (the reports stay as evidence)
    perform public._dispute_create(p_match, d.user_a, 'wrong_result', 'Auto: natiijooyinka labada ciyaartoy saddex jeer isma waafaqin.');
    return 'disputed';
  end if;
  delete from public.duel_reports where match_id = p_match;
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
  if exists (select 1 from public.match_disputes x where x.match_id = p_match and x.status = 'open') then
    raise exception 'duel disputed' using errcode = 'P0001'; end if;
  perform public._duel_finish(d.id, case when v_uid = d.user_a then d.user_b else d.user_a end, null, null);
end $$;
revoke all on function public.duel_forfeit(uuid) from public, anon;
grant execute on function public.duel_forfeit(uuid) to authenticated;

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
    'my_shots', (select count(*) from public.duel_shots s where s.match_id = d.match_id and s.user_id = p_uid),
    'opp_shots', (select count(*) from public.duel_shots s where s.match_id = d.match_id and s.user_id <> p_uid),
    'disputed', exists (select 1 from public.match_disputes x where x.match_id = d.match_id and x.status = 'open'),
    'opponent', (select jsonb_build_object('id', o.id, 'name', coalesce(nullif(btrim(o.display_name), ''), o.username, 'Ciyaartoy'),
                   'username', o.username, 'avatar_url', o.avatar_url,
                   'in_game_name', (select g.in_game_name from public.game_accounts g where g.user_id = o.id and g.game = d.game),
                   'rating', coalesce(pr.rating, 1000), 'tier', public.rating_tier(coalesce(pr.rating, 1000)))
                  from public.profiles o left join public.player_ratings pr on pr.user_id = o.id
                 where o.id = case when p_uid = d.user_a then d.user_b else d.user_a end)
  ) from public.duels d where d.id = p_duel;
$$;
revoke all on function public._duel_json(uuid, uuid) from public, anon, authenticated;

-- stale duels are cleaned every 5 minutes even if nobody opens the app
do $$
begin
  perform cron.schedule('duel-cleanup', '*/5 * * * *', 'select public._duel_cleanup()');
exception when others then
  raise notice 'pg_cron not available: %', sqlerrm;
end $$;
