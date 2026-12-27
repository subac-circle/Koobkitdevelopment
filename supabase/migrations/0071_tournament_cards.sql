-- 0071_tournament_cards (Koobkit 1.5.0, part C1): the numbers on the "Dhamaaday" (finished) tournament card.
-- Final match A vs B (profiles), winner, how long the final lasted, how many people watched (distinct viewers), watch time
-- (minutes, every viewer counted once per match: first token -> end of the match), follows the organizer gained from the
-- start of the tournament until its last match ended, how many joined, and the prize ($ in cents: fixed, or % of all fees).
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
    (select coalesce(round(sum(x.mins)), 0)::int from (
        select least(120, greatest(0, extract(epoch from (coalesce(max(m2.finished_at), now()) - min(u.issued_at))) / 60)) as mins
          from public.livekit_usage u join public.matches m2 on m2.id = u.match_id
         where u.tournament_id = ts.id and u.role = 'viewer'
         group by u.match_id, u.user_id) x),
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
