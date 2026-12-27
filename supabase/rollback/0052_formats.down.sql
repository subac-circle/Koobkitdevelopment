-- Z4 rollback: only safe while no round_robin / groups_knockout tournament exists.
alter table public.tournaments drop constraint if exists tournaments_format_check;
alter table public.tournaments add constraint tournaments_format_check check (format = 'knockout');
-- restore publish_result / finish_match_by_goals / _advance_winner / start functions from 0050 and the older migrations,
-- drop functions tournament_standings, _gen_rr, _generate_league, _start_format, _build_knockout, _after_league_match, organizer_start_ready_matches.
