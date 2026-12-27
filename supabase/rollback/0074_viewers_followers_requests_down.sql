drop trigger if exists chat_requests_notify on public.chat_requests;
drop function if exists chat_private.notify_request();
drop trigger if exists matches_notify_followers on public.matches;
drop function if exists public._notify_followers_result();
drop trigger if exists tournaments_notify_followers on public.tournaments;
drop function if exists public._notify_followers_new_tournament();
drop trigger if exists tournaments_notify_organizer_finished on public.tournaments;
drop function if exists public._notify_organizer_finished();
drop function if exists public.tournament_people(uuid);
drop function if exists public.live_viewer_ping(uuid);
drop table if exists public.live_viewer_sessions;
-- enforce_request and tournament_cards: re-apply 0062 / 0071 to restore the previous bodies
