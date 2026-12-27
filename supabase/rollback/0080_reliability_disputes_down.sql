do $$ begin perform cron.unschedule('duel-cleanup'); exception when others then null; end $$;
drop function if exists public.dispute_resolve(uuid, text, uuid, text), public._duel_replay(uuid), public._set_match_winner(uuid, uuid),
  public.dispute_detail(uuid), public.dispute_queue(), public.dispute_mine(), public._dispute_card(uuid), public.dispute_evidence_add(uuid, text),
  public.dispute_open(uuid, text, text), public.match_claim_noshow(uuid), public._dispute_create(uuid, uuid, text, text), public.my_checkins(),
  public.match_checkin(uuid), public._rating_revert(uuid);
drop policy if exists evidence_insert on storage.objects;
drop function if exists public._can_evidence(text), public._match_deadline(uuid), public._dispute_reviewers(uuid), public._can_review(uuid), public._is_player(uuid, uuid);
drop table if exists public.dispute_evidence, public.match_disputes, public.match_checkins;
-- the "evidence" bucket must be emptied and removed from Storage > Buckets by hand.
-- duel_report / duel_forfeit / _duel_cleanup / _duel_json keep their new definitions: re-run 0077 / 0078 to restore the old ones.
