-- Rollback of 0020: restores the two trigger functions exactly as they were before and drops the new objects.
drop function if exists public.get_match_room(uuid);
drop function if exists public.set_match_room_code(uuid, text);
drop function if exists public.start_tournament_now(uuid);
drop table if exists public.match_rooms;

create or replace function public._notify_tournament_change()
returns trigger
language plpgsql security definer set search_path = '' as $$
declare r record; v_kind text; v_title text; v_body text;
begin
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
begin
    if new.is_bye then return new; end if;
    select name into t_name from public.tournaments where id = new.tournament_id;
    select name into home_n from public.tournament_entries where id = new.home_participant_id;
    select name into away_n from public.tournament_entries where id = new.away_participant_id;
    txt := coalesce(t_name, '') || ': ' || coalesce(home_n, '?') || ' vs ' || coalesce(away_n, '?');

    if new.status = 'ready' and old.status is distinct from 'ready' then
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
                    'Ciyaarta waa LIVE hadda',
                    txt || '. Gal Matches > Gal LIVE si aad u bilowdo wadaagista shaashadda.',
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
