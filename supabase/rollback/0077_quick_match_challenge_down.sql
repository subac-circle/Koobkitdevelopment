-- Rollback of 0077. (The patched functions _apply_match_rating / _notify_tournament_joined / _notify_tournament_change keep
-- their duel branches; they are harmless without duels. Re-run 0076 / earlier definitions if you want the originals.)
drop function if exists public.duel_overview(), public._duel_json(uuid, uuid), public.duel_forfeit(uuid), public.duel_report(uuid, integer, integer),
  public.duel_open_join(uuid), public.duel_open_list(text), public.duel_open_create(text, text), public.duel_cancel(uuid),
  public.duel_respond(uuid, boolean), public.duel_challenge(uuid, text, text), public.quick_match_cancel(), public.quick_match_join(text, text),
  public._quick_try_match(uuid), public._duel_finish(uuid, uuid, integer, integer), public._duel_start(uuid), public._duel_cleanup(),
  public._duel_notify(uuid, text, text, uuid), public._duel_busy(uuid), public._duel_has_account(uuid, text), public._duel_name(uuid);
drop table if exists public.duel_reports, public.duel_queue, public.duels;
delete from public.tournaments where is_duel;
alter table public.tournaments drop column if exists is_duel;
