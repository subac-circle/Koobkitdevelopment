-- 0082 Head-to-head, achievements / streaks (computed, no new tables) and the match result card (+ MVP).

-- every finished 1v1 match of a user (tournament, league or Quick Match), seen from that user
create or replace function public._user_matches(p_user uuid)
returns table(match_id uuid, tournament_id uuid, finished_at timestamptz, opp_user uuid, my_score int, opp_score int,
              won boolean, is_duel boolean, is_final boolean, was_live boolean)
language sql stable security definer set search_path = '' as $$
  select m.id, m.tournament_id, m.finished_at, o.user_id,
         case when mine.id = m.home_participant_id then m.home_score else m.away_score end,
         case when mine.id = m.home_participant_id then m.away_score else m.home_score end,
         m.winner_participant_id = mine.id, t.is_duel,
         (m.next_match_id is null and m.stage = 'knockout'), coalesce(m.sharing, false)
    from public.matches m
    join public.tournaments t on t.id = m.tournament_id and t.deleted_at is null
    join public.tournament_participants mine on mine.id in (m.home_participant_id, m.away_participant_id) and mine.user_id = p_user
    join public.tournament_participants o on o.id in (m.home_participant_id, m.away_participant_id) and o.id <> mine.id
   where m.status = 'finished' and not coalesce(m.is_bye, false) and m.winner_participant_id is not null;
$$;
revoke all on function public._user_matches(uuid) from public, anon, authenticated;

create or replace function public.head_to_head(p_other uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_me uuid := (select auth.uid()); v_total int; v_mine int; v_last jsonb; v_best jsonb; v_recent jsonb;
begin
  if v_me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select count(*), count(*) filter (where won) into v_total, v_mine from public._user_matches(v_me) where opp_user = p_other;
  select jsonb_build_object('at', finished_at, 'my', my_score, 'opp', opp_score, 'won', won, 'duel', is_duel) into v_last
    from public._user_matches(v_me) where opp_user = p_other order by finished_at desc nulls last limit 1;
  select jsonb_build_object('at', finished_at, 'my', my_score, 'opp', opp_score, 'duel', is_duel) into v_best
    from public._user_matches(v_me) where opp_user = p_other and won and my_score is not null and opp_score is not null
   order by (my_score - opp_score) desc, finished_at desc nulls last limit 1;
  select coalesce(jsonb_agg(x), '[]'::jsonb) into v_recent from (
    select jsonb_build_object('at', finished_at, 'my', my_score, 'opp', opp_score, 'won', won, 'duel', is_duel) x
      from public._user_matches(v_me) where opp_user = p_other order by finished_at desc nulls last limit 5) r;
  return jsonb_build_object('matches', v_total, 'my_wins', v_mine, 'opp_wins', v_total - v_mine,
                            'last', v_last, 'best', v_best, 'recent', v_recent,
                            'me_name', public._duel_name(v_me), 'opp_name', public._duel_name(p_other));
end $$;
revoke all on function public.head_to_head(uuid) from public, anon;
grant execute on function public.head_to_head(uuid) to authenticated;

create or replace function public.player_achievements(p_user uuid default null) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_user uuid := coalesce(p_user, (select auth.uid()));
        v_matches int; v_wins int; v_duel_wins int; v_live int; v_titles int; v_perfect int; v_streak int := 0; v_best int := 0; v_items jsonb;
begin
  if v_user is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select count(*), count(*) filter (where won), count(*) filter (where won and is_duel), count(*) filter (where was_live)
    into v_matches, v_wins, v_duel_wins, v_live from public._user_matches(v_user);
  select count(*) into v_titles from public._user_matches(v_user) um join public.tournaments t on t.id = um.tournament_id
   where um.is_final and um.won and not um.is_duel and t.status = 'finished';
  select count(*) into v_perfect from (
    select um.tournament_id from public._user_matches(v_user) um join public.tournaments t on t.id = um.tournament_id
     where not um.is_duel and t.status = 'finished'
     group by um.tournament_id
    having bool_and(um.won) and count(*) >= 2 and bool_or(um.is_final and um.won)) p;
  select coalesce(streak, 0), coalesce(best_streak, 0) into v_streak, v_best from public.player_ratings where user_id = v_user;
  v_streak := coalesce(v_streak, 0); v_best := coalesce(v_best, 0);
  select jsonb_agg(jsonb_build_object('key', k, 'title', ti, 'emoji', em, 'desc', de, 'progress', least(pr, tg), 'target', tg, 'earned', pr >= tg) order by ord)
    into v_items
    from (values
      (1, 'first_win', 'First Win', E'\U0001F947', 'Guuleyso ciyaar 1', v_wins, 1),
      (2, 'wins_10', '10 Wins', E'\U0001F51F', 'Guuleyso 10 ciyaar', v_wins, 10),
      (3, 'matches_100', '100 Matches', E'\U0001F4AF', 'Ciyaar 100 ciyaar', v_matches, 100),
      (4, 'duel_master', '1v1 Master', E'\u2694\uFE0F', 'Guuleyso 10 Quick Match / Challenge', v_duel_wins, 10),
      (5, 'first_champion', 'First Champion', E'\U0001F3C6', 'Guuleyso tartan 1 (final)', v_titles, 1),
      (6, 'tournament_king', 'Tournament King', E'\U0001F451', 'Guuleyso 3 tartan', v_titles, 3),
      (7, 'perfect_run', 'Perfect Run', E'\u2728', 'Guuleyso tartan adigoo aan ciyaar lumin', v_perfect, 1),
      (8, 'live_star', 'Live Star', E'\U0001F4E1', 'Ciyaar 5 oo LIVE lagu daawaday', v_live, 5),
      (9, 'streak_3', '3 Win Streak', E'\U0001F525', '3 guul oo isku xigta', v_best, 3),
      (10, 'streak_5', '5 Win Streak', E'\U0001F525', '5 guul oo isku xigta', v_best, 5),
      (11, 'streak_10', '10 Win Streak', E'\U0001F525', '10 guul oo isku xigta', v_best, 10)
    ) as x(ord, k, ti, em, de, pr, tg);
  return jsonb_build_object('matches', v_matches, 'wins', v_wins, 'titles', v_titles, 'streak', v_streak, 'best_streak', v_best, 'items', coalesce(v_items, '[]'::jsonb));
end $$;
revoke all on function public.player_achievements(uuid) from public, anon;
grant execute on function public.player_achievements(uuid) to authenticated;

create or replace function public.match_result_card(p_match uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype; t public.tournaments%rowtype;
        pw uuid; pl uuid; w uuid; l uuid; ws int; ls int; v_sport boolean; wname text; lname text;
        wd int; ld int; wr int; lr int; wstreak int; v_mvp jsonb;
begin
  select * into m from public.matches where id = p_match;
  if not found or m.status <> 'finished' or m.winner_participant_id is null then return null; end if;
  select * into t from public.tournaments where id = m.tournament_id;
  if not (t.visibility = 'public' or public._is_player(p_match, v_uid) or public.can_run_tournament(t.id) or public.is_staff()) then
    raise exception 'forbidden' using errcode = '42501'; end if;
  v_sport := t.game = 'sport';
  pw := m.winner_participant_id;
  pl := case when pw = m.home_participant_id then m.away_participant_id else m.home_participant_id end;
  select coalesce(tp.user_id, st.owner_id), case when v_sport then st.name end into w, wname
    from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id where tp.id = pw;
  select coalesce(tp.user_id, st.owner_id), case when v_sport then st.name end into l, lname
    from public.tournament_participants tp left join public.sport_teams st on st.id = tp.team_id where tp.id = pl;
  ws := case when pw = m.home_participant_id then m.home_score else m.away_score end;
  ls := case when pw = m.home_participant_id then m.away_score else m.home_score end;
  wname := coalesce(wname, public._duel_name(w)); lname := coalesce(lname, public._duel_name(l));
  select e.delta, e.rating_after into wd, wr from public.rating_events e where e.match_id = p_match and e.user_id = w and e.kind = 'match';
  select e.delta, e.rating_after into ld, lr from public.rating_events e where e.match_id = p_match and e.user_id = l and e.kind = 'match';
  select streak into wstreak from public.player_ratings where user_id = w;
  -- MVP rule: in a 1v1 football match (eFootball / FC Mobile) the MVP is the winner; Battle Royale and sports have no
  -- per-player stats we can trust, so there is no MVP there.
  if t.game in ('efootball', 'fcmobile') then
    v_mvp := jsonb_build_object('user_id', w, 'name', wname, 'avatar_url', (select avatar_url from public.profiles where id = w),
                                'reason', 'Guuleystaha ciyaarta', 'score', case when ws is not null and ls is not null then ws || '-' || ls end, 'delta', wd);
  end if;
  return jsonb_build_object(
    'match_id', p_match, 'game', t.game, 'tournament_name', case when t.is_duel then null else t.name end, 'is_duel', t.is_duel,
    'finished_at', m.finished_at, 'forfeit', ws is null or ls is null,
    'winner', jsonb_build_object('user_id', w, 'name', wname, 'score', ws, 'delta', wd, 'rating', wr, 'streak', coalesce(wstreak, 0),
                                 'avatar_url', (select avatar_url from public.profiles where id = w)),
    'loser', jsonb_build_object('user_id', l, 'name', lname, 'score', ls, 'delta', ld, 'rating', lr,
                                'avatar_url', (select avatar_url from public.profiles where id = l)),
    'mvp', v_mvp);
end $$;
revoke all on function public.match_result_card(uuid) from public, anon;
grant execute on function public.match_result_card(uuid) to authenticated;
