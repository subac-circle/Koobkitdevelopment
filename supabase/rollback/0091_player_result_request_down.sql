drop function if exists public.match_result_request(uuid, text);
drop function if exists public.match_result_resume(uuid);
drop trigger if exists matches_clear_result_request on public.matches;
drop function if exists public._matches_clear_result_request();
alter table public.matches drop column if exists result_requested_at, drop column if exists result_requested_by;
drop policy if exists match_evidence_insert on storage.objects;
create policy match_evidence_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'match-evidence' and public._can_review(((storage.foldername(name))[1])::uuid));
-- match_details: re-apply 0086-era definition manually if the 'result_requested' key must go (harmless to keep).
