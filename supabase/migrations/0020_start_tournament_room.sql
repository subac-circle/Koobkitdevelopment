-- gerony - 0020_start_tournament_room.sql
-- Phase 2: (a) one-tap "Bilow tartanka" for staff (referee/owner) when exactly 2 players joined,
--          (b) per-match room code (eFootball): the host writes it, the opponent gets it.
-- Additive: new table + 3 RPCs; 2 existing notification triggers get a guard so that a quick
-- start sends ONE clear notification instead of started + ready + live.

-- ---------------------------------------------------------------- room code table (RPC-only)
create table if not exists public.match_rooms (
    match_id     uuid primary key references public.matches (id) on delete cascade,
    host_user_id uuid not null references auth.users (id) on delete cascade,
    room_code    text not null check (char_length(room_code) between 1 and 60),
    updated_at   timestamptz not null default now()
);
alter table public.match_rooms enable row level security;
revoke all on table public.match_rooms from anon, authenticated;
-- no policies on purpose: players read/write only through the SECURITY DEFINER RPCs below.

-- ---------------------------------------------------------------- quick start (staff)
create or replace function public.start_tournament_now(p_tournament uuid)
returns uuid
language plpgsql security definer set search_path = '' as $$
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

    perform public.log_audit('start_tournament_now', 'tournaments', p_tournament::text,
        jsonb_build_object('match', v_match));
    return v_match;
end; $$;
revoke all on function public.start_tournament_now(uuid) from public, anon;
grant execute on function public.start_tournament_now(uuid) to authenticated;

-- ---------------------------------------------------------------- room code (players)
-- The first player who sends a code becomes the host; only the host can change it afterwards.
create or replace function public.set_match_room_code(p_match uuid, p_code text)
returns void
language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    m public.matches%rowtype;
    v_code text := btrim(coalesce(p_code, ''));
    r public.match_rooms%rowtype;
    v_name text; v_tname text; u record;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if not exists (select 1 from public._match_users(p_match) mu where mu.user_id = v_uid) then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if char_length(v_code) < 1 or char_length(v_code) > 60 or v_code ~ '[[:cntrl:]]' then
        raise exception 'invalid room code' using errcode = 'P0001'; end if;

    select * into r from public.match_rooms where match_id = p_match for update;
    if found then
        if r.host_user_id <> v_uid then raise exception 'host already chosen' using errcode = 'P0001'; end if;
        if r.updated_at > now() - interval '5 seconds' then
            raise exception 'too fast' using errcode = 'P0001'; end if;
        update public.match_rooms set room_code = v_code, updated_at = now() where match_id = p_match;
    else
        insert into public.match_rooms (match_id, host_user_id, room_code) values (p_match, v_uid, v_code);
    end if;

    select coalesce(username, display_name, 'Ciyaartoy') into v_name from public.profiles where id = v_uid;
    select name into v_tname from public.tournaments where id = m.tournament_id;
    for u in select mu.user_id from public._match_users(p_match) mu where mu.user_id <> v_uid loop
        insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
        values (u.user_id, 'match_live', coalesce(v_name, 'Ciyaartoy'), 'Room code-ka waa la helay',
                coalesce(v_tname, '') || ': ' || coalesce(v_name, 'Ciyaartoy') || ' wuxuu diray Room code: ' || v_code,
                p_match, m.tournament_id);
    end loop;
end; $$;
revoke all on function public.set_match_room_code(uuid, text) from public, anon;
grant execute on function public.set_match_room_code(uuid, text) to authenticated;

-- Players of the match + staff can read the room. Empty result = nobody has written a code yet.
create or replace function public.get_match_room(p_match uuid)
returns table (host_user_id uuid, host_name text, room_code text, updated_at timestamptz, i_am_host boolean)
language sql stable security definer set search_path = '' as $$
    select r.host_user_id,
           coalesce(p.username, p.display_name, 'Ciyaartoy'),
           r.room_code,
           r.updated_at,
           r.host_user_id = (select auth.uid())
      from public.match_rooms r
      left join public.profiles p on p.id = r.host_user_id
     where r.match_id = p_match
       and (public.is_staff()
            or exists (select 1 from public._match_users(p_match) mu where mu.user_id = (select auth.uid())));
$$;
revoke all on function public.get_match_room(uuid) from public, anon;
grant execute on function public.get_match_room(uuid) to authenticated;

-- ---------------------------------------------------------------- notification guards
create or replace function public._notify_tournament_change()
returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; v_kind text; v_title text; v_body text;
begin
  if new.status = 'ongoing' and coalesce(current_setting('app.quick_start', true), '') = 'on' then
    return new;  -- quick start: the players get the "match is live" notification instead
  end if;
  if new.status = 'ongoing' then
    v_kind := 'tournament_started'; v_title := 'Tartanku wuu bilaabmay';
    v_body := new.name || ': bracket-ka waa diyaar. Fur Matches si aad u aragto ciyaartaada.';
  elsif new.status = 'finished' then
    v_kind := 'tournament_finished'; v_title := 'Tartanku wuu dhammaaday';
    v_body := new.name || ' waa dhammaaday. Mahadsanid ka qaybgalka!';
  elsif new.status = 'cancelled' then
    v_kind := 'tournament_cancelled'; v_title := 'Tartanka waa la joojiyay';
    v_body := new.name || ' waa la joojiyay.';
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

create or replace function public._notify_match_change()
returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    r record; t_name text; home_n text; away_n text; ref_name text; txt text; when_txt text;
    v_quick boolean := coalesce(current_setting('app.quick_start', true), '') = 'on';
begin
    if new.is_bye then return new; end if;
    select name into t_name from public.tournaments where id = new.tournament_id;
    select name into home_n from public.tournament_entries where id = new.home_participant_id;
    select name into away_n from public.tournament_entries where id = new.away_participant_id;
    txt := coalesce(t_name, '') || ': ' || coalesce(home_n, '?') || ' vs ' || coalesce(away_n, '?');

    if new.status = 'ready' and old.status is distinct from 'ready' and not v_quick then
        for r in select * from public._match_users(new.id) loop
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (r.user_id, 'match_ready', 'System', 'Ciyaartaada way diyaar tahay',
                    txt || '. Sug in admin-ku qorsheeyo waqtiga iyo referee-ga.', new.id, new.tournament_id);
        end loop;
    end if;

    if new.status = 'scheduled' and new.scheduled_at is not null
       and new.scheduled_at is distinct from old.scheduled_at then
        when_txt := to_char(new.scheduled_at at time zone 'Africa/Mogadishu', 'DD Mon HH24:MI');
        for r in select * from public._match_users(new.id) loop
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (r.user_id,
                    case when old.scheduled_at is null then 'match_scheduled' else 'match_rescheduled' end,
                    'Admin',
                    case when old.scheduled_at is null then 'Ciyaartaada waa la qorshaystay'
                         else 'Waqtiga ciyaartaada waa la beddelay' end,
                    txt || '. Waqtiga: ' || when_txt || '.', new.id, new.tournament_id);
        end loop;
        if new.referee_id is not null then
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (new.referee_id, 'match_scheduled', 'Admin', 'Ciyaar laguu qoondeeyay',
                    txt || '. Waqtiga: ' || when_txt || '.', new.id, new.tournament_id);
        end if;
    end if;

    if new.status = 'live' and old.status is distinct from 'live' then
        select display_name into ref_name from public.profiles where id = new.referee_id;
        for r in select * from public._match_users(new.id) loop
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (r.user_id, 'match_live', coalesce('Referee ' || ref_name, 'Referee'),
                    case when v_quick then 'Tartanka waa uu bilowday'
                         else 'Ciyaarta waa LIVE hadda' end,
                    case when v_quick then txt || '. Shaashadda la wadaag.'
                         else txt || '. Gal Matches > Gal LIVE si aad u bilowdo wadaagista shaashadda.' end,
                    new.id, new.tournament_id);
        end loop;
    end if;

    if new.status = 'finished' and old.status is distinct from 'finished' then
        for r in select * from public._match_users(new.id) loop
            insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
            values (r.user_id, 'match_result', 'Referee',
                    case when r.participant_id = new.winner_participant_id
                         then 'Finished: waad guuleysatay' else 'Failed: waad lumisay' end,
                    txt || coalesce('. Natiijo: ' || new.home_score || ' - ' || new.away_score, '') || '.',
                    new.id, new.tournament_id);
        end loop;
    end if;
    return new;
end; $$;
