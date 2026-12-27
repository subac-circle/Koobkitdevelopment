-- Rollback 0081: the old join functions (no waitlist) must be restored from migration 0052/0053 sources.
drop trigger if exists tp_promote_waitlist on public.tournament_participants;
drop trigger if exists t_promote_waitlist on public.tournaments;
drop function if exists public._tg_promote_waitlist();
drop function if exists public._promote_waitlist(uuid);
drop function if exists public.my_waitlist_position(uuid);
update public.tournament_join_requests set status = 'rejected' where status = 'waitlisted';
alter table public.tournament_join_requests drop constraint if exists tournament_join_requests_status_check;
alter table public.tournament_join_requests add constraint tournament_join_requests_status_check
  check (status = any (array['pending', 'accepted', 'rejected']));
drop function if exists public.organizer_create_tournament(text, text, integer, text, text, text, text, text, text, text, boolean, text, text, integer, boolean);
