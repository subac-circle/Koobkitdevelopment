-- 0051 Z2: public/private tournaments, join requests (accept/reject), invite codes,
-- hide for me, delete for everyone, max 100 players for organizers.

alter table public.tournaments
  add column if not exists visibility text not null default 'public' check (visibility in ('public','private')),
  add column if not exists requires_approval boolean not null default false,
  add column if not exists deleted_at timestamptz;

create table if not exists public.tournament_invites (
  tournament_id uuid primary key references public.tournaments(id) on delete cascade,
  code text not null unique
);
alter table public.tournament_invites enable row level security;
revoke all on public.tournament_invites from anon, authenticated;

create table if not exists public.tournament_hidden (
  user_id uuid not null references auth.users(id) on delete cascade,
  tournament_id uuid not null references public.tournaments(id) on delete cascade,
  primary key (user_id, tournament_id)
);
alter table public.tournament_hidden enable row level security;
drop policy if exists tournament_hidden_own on public.tournament_hidden;
create policy tournament_hidden_own on public.tournament_hidden for select to authenticated
  using (user_id = (select auth.uid()));
revoke all on public.tournament_hidden from anon, authenticated;
grant select on public.tournament_hidden to authenticated;

create table if not exists public.tournament_join_requests (
  id uuid primary key default gen_random_uuid(),
  tournament_id uuid not null references public.tournaments(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  team_id uuid references public.sport_teams(id) on delete set null,
  status text not null default 'pending' check (status in ('pending','accepted','rejected')),
  created_at timestamptz not null default now(),
  responded_at timestamptz,
  unique (tournament_id, user_id)
);
alter table public.tournament_join_requests enable row level security;
drop policy if exists tjr_select on public.tournament_join_requests;
create policy tjr_select on public.tournament_join_requests for select to authenticated
  using (user_id = (select auth.uid())
         or exists (select 1 from public.tournaments t
                     where t.id = tournament_id and t.created_by = (select auth.uid())));
revoke all on public.tournament_join_requests from anon, authenticated;
grant select on public.tournament_join_requests to authenticated;

-- notification kinds
do $$
declare c record;
begin
  for c in select conname from pg_constraint
            where conrelid = 'public.notifications'::regclass and contype = 'c'
              and pg_get_constraintdef(oid) like '%match_ready%' loop
    execute format('alter table public.notifications drop constraint %I', c.conname);
  end loop;
end $$;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
  'chat_message','tournament_join_admin','tournament_full','tournament_blocked',
  'tournament_join_request','tournament_request_accepted','tournament_request_rejected']));

-- who may SEE a tournament row
drop policy if exists tournaments_select on public.tournaments;
create policy tournaments_select on public.tournaments for select using (
  (deleted_at is null or public.is_owner())
  and (status <> 'draft' or public.is_owner())
  and (visibility = 'public'
       or created_by = (select auth.uid())
       or public.is_staff()
       or exists (select 1 from public.tournament_participants tp
                    left join public.sport_teams st on st.id = tp.team_id
                   where tp.tournament_id = tournaments.id
                     and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))))
);

-- join checks / join
create or replace function public._check_join(p_uid uuid, p_tournament uuid, p_team uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare v_t public.tournaments%rowtype; v_count int;
begin
    select * into v_t from public.tournaments where id = p_tournament and deleted_at is null;
    if not found or v_t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if exists (select 1 from public.tournament_blocks b where b.tournament_id = p_tournament and b.user_id = p_uid) then
        raise exception 'blocked' using errcode = '42501'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_tournament;
    if v_t.max_participants is not null and v_count >= v_t.max_participants then
        raise exception 'tournament is full' using errcode = 'P0001'; end if;
    if v_t.game = 'sport' then
        if p_team is null then raise exception 'team required' using errcode = 'P0001'; end if;
        if not exists (select 1 from public.sport_teams where id = p_team and owner_id = p_uid) then
            raise exception 'not your team' using errcode = '42501'; end if;
        if exists (select 1 from public.tournament_participants tp
                     join public.sport_teams st on st.id = tp.team_id
                    where tp.tournament_id = p_tournament and st.owner_id = p_uid) then
            raise exception 'already joined' using errcode = 'P0001'; end if;
    else
        if not exists (select 1 from public.game_accounts where user_id = p_uid and game = v_t.game) then
            raise exception 'game account required' using errcode = 'P0001'; end if;
        if exists (select 1 from public.tournament_participants where tournament_id = p_tournament and user_id = p_uid) then
            raise exception 'already joined' using errcode = 'P0001'; end if;
    end if;
end $f$;

create or replace function public._do_join(p_uid uuid, p_tournament uuid, p_team uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare v_t public.tournaments%rowtype;
begin
    select * into v_t from public.tournaments where id = p_tournament for update;
    perform public._check_join(p_uid, p_tournament, p_team);
    if v_t.game = 'sport' then
        insert into public.tournament_participants (tournament_id, team_id) values (p_tournament, p_team);
    else
        insert into public.tournament_participants (tournament_id, user_id) values (p_tournament, p_uid);
    end if;
end $f$;
revoke all on function public._check_join(uuid, uuid, uuid), public._do_join(uuid, uuid, uuid) from public, anon, authenticated;

create or replace function public.join_tournament(p_tournament uuid, p_team uuid default null)
returns void language plpgsql security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    v_t public.tournaments%rowtype; v_name text; v_req uuid; v_status text;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into v_t from public.tournaments where id = p_tournament and deleted_at is null;
    if not found or v_t.status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if v_t.visibility = 'private' and v_t.created_by is distinct from v_uid and not public.is_staff() then
        raise exception 'private tournament' using errcode = '42501'; end if;

    if not v_t.requires_approval or v_t.created_by is not distinct from v_uid then
        perform public._do_join(v_uid, p_tournament, p_team);
        return;
    end if;

    -- public tournament with approval: send a request
    perform public._check_join(v_uid, p_tournament, p_team);
    select status into v_status from public.tournament_join_requests where tournament_id = p_tournament and user_id = v_uid;
    if v_status = 'pending' then raise exception 'request pending' using errcode = 'P0001'; end if;
    if (select count(*) from public.tournament_join_requests where tournament_id = p_tournament and status = 'pending') >= 200 then
        raise exception 'too many requests' using errcode = 'P0001'; end if;

    insert into public.tournament_join_requests (tournament_id, user_id, team_id, status)
    values (p_tournament, v_uid, p_team, 'pending')
    on conflict (tournament_id, user_id) do update
       set status = 'pending', team_id = excluded.team_id, created_at = now(), responded_at = null
    returning id into v_req;

    if v_t.game = 'sport' then
        select name into v_name from public.sport_teams where id = p_team;
    else
        select in_game_name into v_name from public.game_accounts where user_id = v_uid and game = v_t.game limit 1;
    end if;
    v_name := coalesce(nullif(btrim(v_name), ''), (select coalesce(username, display_name, 'Ciyaartoy') from public.profiles where id = v_uid));
    insert into public.notifications (user_id, kind, sender, title, body, tournament_id, ref)
    values (v_t.created_by, 'tournament_join_request', 'System', 'Codsi cusub oo tartan',
            v_name || ' wuxuu rabaa inuu ku soo biiro ' || v_t.name, p_tournament, v_req::text);
end $f$;

create or replace function public.cancel_join_request(p_tournament uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid()); v_id uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    delete from public.tournament_join_requests
     where tournament_id = p_tournament and user_id = v_uid and status = 'pending' returning id into v_id;
    if v_id is not null then
        update public.notifications set ref = 'done:' || v_id::text
         where kind = 'tournament_join_request' and ref = v_id::text;
    end if;
end $f$;

create or replace function public.respond_join_request(p_request uuid, p_accept boolean)
returns void language plpgsql security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    r public.tournament_join_requests%rowtype; t public.tournaments%rowtype;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into r from public.tournament_join_requests where id = p_request for update;
    if not found then raise exception 'request not found' using errcode = 'P0002'; end if;
    select * into t from public.tournaments where id = r.tournament_id;
    if t.created_by is distinct from v_uid and not public.is_staff() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if r.status <> 'pending' then raise exception 'already answered' using errcode = 'P0001'; end if;

    if p_accept then
        perform public._do_join(r.user_id, r.tournament_id, r.team_id);
    end if;
    update public.tournament_join_requests
       set status = case when p_accept then 'accepted' else 'rejected' end, responded_at = now()
     where id = p_request;
    update public.notifications set ref = 'done:' || p_request::text
     where kind = 'tournament_join_request' and ref = p_request::text;

    if p_accept then
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (r.user_id, 'tournament_request_accepted', 'System', 'Waa lagu aqbalay',
                'Codsigaaga waa la aqbalay: ' || t.name || '. Waad ku jirtaa tartanka.', t.id);
    else
        insert into public.notifications (user_id, kind, sender, title, body, tournament_id)
        values (r.user_id, 'tournament_request_rejected', 'System', 'Waa lagu diiday',
                'Codsigaaga ' || t.name || ' waa la diiday.', t.id);
    end if;
    perform public.log_audit('respond_join_request', 'tournaments', t.id::text,
        jsonb_build_object('request', p_request, 'accepted', p_accept));
end $f$;

create or replace function public.organizer_join_requests(p_tournament uuid)
returns table(id uuid, user_id uuid, display text, username text, status text, created_at timestamptz)
language plpgsql stable security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
    select * into t from public.tournaments where tournaments.id = p_tournament;
    if not found or (t.created_by is distinct from v_uid and not public.is_staff()) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    return query
      select r.id, r.user_id,
             coalesce(case when t.game = 'sport' then (select st.name from public.sport_teams st where st.id = r.team_id)
                           else (select ga.in_game_name from public.game_accounts ga where ga.user_id = r.user_id and ga.game = t.game limit 1) end,
                      p.display_name, p.username, 'Ciyaartoy'),
             p.username, r.status, r.created_at
        from public.tournament_join_requests r
        left join public.profiles p on p.id = r.user_id
       where r.tournament_id = p_tournament
       order by (r.status = 'pending') desc, r.created_at desc limit 200;
end $f$;

-- invite codes
create or replace function public._new_invite_code() returns text
language plpgsql security definer set search_path to '' as $f$
declare c text;
begin
    loop
        c := upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8));
        exit when not exists (select 1 from public.tournament_invites where code = c);
    end loop;
    return c;
end $f$;
revoke all on function public._new_invite_code() from public, anon, authenticated;

create or replace function public.organizer_set_visibility(p_id uuid, p_visibility text)
returns text language plpgsql security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype; v_code text;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_visibility not in ('public','private') then raise exception 'invalid visibility' using errcode = 'P0001'; end if;
    select * into t from public.tournaments where id = p_id and deleted_at is null for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.tournaments set visibility = p_visibility where id = p_id;
    if p_visibility = 'private' then
        select code into v_code from public.tournament_invites where tournament_id = p_id;
        if v_code is null then
            v_code := public._new_invite_code();
            insert into public.tournament_invites (tournament_id, code) values (p_id, v_code);
        end if;
    else
        delete from public.tournament_invites where tournament_id = p_id;
        v_code := null;
    end if;
    perform public.log_audit('organizer_set_visibility', 'tournaments', p_id::text, jsonb_build_object('visibility', p_visibility));
    return v_code;
end $f$;

create or replace function public.get_invite_code(p_id uuid)
returns text language plpgsql stable security definer set search_path to '' as $f$
declare t public.tournaments%rowtype;
begin
    select * into t from public.tournaments where id = p_id and deleted_at is null;
    if not found or (t.created_by is distinct from (select auth.uid()) and not public.is_staff()) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    return (select code from public.tournament_invites where tournament_id = p_id);
end $f$;

create or replace function public.preview_invite(p_code text)
returns table(id uuid, name text, game text, status text, participant_count integer, max_participants integer, organizer text, joined boolean)
language plpgsql stable security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    return query
      select t.id, t.name, t.game, t.status,
             (select count(*)::integer from public.tournament_participants tp where tp.tournament_id = t.id),
             t.max_participants,
             (select coalesce(p.username, p.display_name, 'Abaabule') from public.profiles p where p.id = t.created_by),
             exists (select 1 from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id
                      where tp.tournament_id = t.id and (tp.user_id = v_uid or st.owner_id = v_uid))
        from public.tournament_invites i
        join public.tournaments t on t.id = i.tournament_id
       where i.code = upper(btrim(p_code)) and t.deleted_at is null and t.visibility = 'private';
end $f$;

create or replace function public.join_by_code(p_code text, p_team uuid default null)
returns uuid language plpgsql security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid()); v_id uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select t.id into v_id from public.tournament_invites i join public.tournaments t on t.id = i.tournament_id
     where i.code = upper(btrim(coalesce(p_code, ''))) and t.deleted_at is null and t.visibility = 'private';
    if v_id is null then raise exception 'invalid invite' using errcode = 'P0002'; end if;
    if exists (select 1 from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id
                where tp.tournament_id = v_id and (tp.user_id = v_uid or st.owner_id = v_uid)) then
        return v_id;
    end if;
    perform public._do_join(v_uid, v_id, p_team);
    return v_id;
end $f$;

-- hide / delete
create or replace function public.hide_tournament_for_me(p_id uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    insert into public.tournament_hidden (user_id, tournament_id) values (v_uid, p_id) on conflict do nothing;
end $f$;

create or replace function public.organizer_delete_tournament(p_id uuid)
returns void language plpgsql security definer set search_path to '' as $f$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into t from public.tournaments where id = p_id and deleted_at is null for update;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if t.status in ('open', 'ongoing') then
        update public.matches set status = 'cancelled' where tournament_id = p_id and status in ('pending','ready','scheduled','live');
        update public.tournaments set status = 'cancelled' where id = p_id;
    end if;
    update public.tournaments set deleted_at = now() where id = p_id;
    delete from public.tournament_invites where tournament_id = p_id;
    update public.notifications set ref = 'done:' || ref
     where kind = 'tournament_join_request' and tournament_id = p_id and ref not like 'done:%';
    perform public.log_audit('organizer_delete_tournament', 'tournaments', p_id::text);
end $f$;

-- create with visibility (replaces the old signature), size 2..100
drop function if exists public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean);
create or replace function public.organizer_create_tournament(
    p_game text, p_name text, p_max integer, p_description text default null,
    p_match_format text default 'best_of_1', p_region text default 'open', p_rules text default null,
    p_prize_text text default null, p_sponsor_name text default null, p_sponsor_details text default null,
    p_i_am_referee boolean default true, p_visibility text default 'public')
returns uuid language plpgsql security definer set search_path to '' as $f$
declare
    v_uid uuid := (select auth.uid());
    v_id uuid;
    v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
    v_created timestamptz;
    v_vis text := coalesce(p_visibility, 'public');
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select created_at into v_created from public.profiles where id = v_uid;
    if not found then raise exception 'profile not found' using errcode = 'P0002'; end if;
    if v_vis not in ('public','private') then raise exception 'invalid visibility' using errcode = 'P0001'; end if;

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
                                    organizer_is_referee, visibility, requires_approval)
    values (p_game, btrim(p_name), nullif(btrim(coalesce(p_description, '')), ''), 'open', p_max, v_uid,
            p_match_format, v_region, nullif(btrim(coalesce(p_rules, '')), ''), nullif(btrim(coalesce(p_prize_text, '')), ''),
            nullif(btrim(coalesce(p_sponsor_name, '')), ''), nullif(btrim(coalesce(p_sponsor_details, '')), ''),
            coalesce(p_i_am_referee, true), v_vis, true)
    returning id into v_id;
    if v_vis = 'private' then
        insert into public.tournament_invites (tournament_id, code) values (v_id, public._new_invite_code());
    end if;
    perform public.log_audit('organizer_create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max, 'visibility', v_vis, 'referee', coalesce(p_i_am_referee, true)));
    return v_id;
end $f$;
revoke all on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text) from public, anon;
grant execute on function public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text) to authenticated;

-- update: same rules, cap 100 for non-staff
do $$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d from pg_proc p
   where p.proname = 'organizer_update_tournament' and p.pronamespace = 'public'::regnamespace;
  d := replace(d, '128', '100');
  execute d;
end $$;

-- grants of the new RPCs
revoke all on function public.cancel_join_request(uuid), public.respond_join_request(uuid, boolean),
  public.organizer_join_requests(uuid), public.organizer_set_visibility(uuid, text), public.get_invite_code(uuid),
  public.preview_invite(text), public.join_by_code(text, uuid), public.hide_tournament_for_me(uuid),
  public.organizer_delete_tournament(uuid) from public, anon;
grant execute on function public.cancel_join_request(uuid), public.respond_join_request(uuid, boolean),
  public.organizer_join_requests(uuid), public.organizer_set_visibility(uuid, text), public.get_invite_code(uuid),
  public.preview_invite(text), public.join_by_code(text, uuid), public.hide_tournament_for_me(uuid),
  public.organizer_delete_tournament(uuid) to authenticated;

-- overview: new columns appended, hidden-for-me filtered out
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
          ELSE 0 END)::integer AS pending_requests
   FROM tournaments t
  WHERE (status <> 'draft' OR is_owner())
    AND NOT EXISTS (SELECT 1 FROM tournament_hidden h WHERE h.tournament_id = t.id AND h.user_id = (SELECT auth.uid()));

-- IMPORTANT: CREATE OR REPLACE VIEW resets reloptions; keep the view security_invoker
alter view public.tournaments_overview set (security_invoker = true);
