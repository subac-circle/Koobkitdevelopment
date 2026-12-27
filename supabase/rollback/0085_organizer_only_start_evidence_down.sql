-- start functions: re-run 0080-era definitions manually if needed (can_run_tournament instead of _can_start_tournament)
drop policy if exists match_evidence_insert on storage.objects;
drop policy if exists match_evidence_select on storage.objects;
drop function if exists public.match_evidence_list(uuid);
drop function if exists public.match_evidence_add(uuid, uuid, text, text);
drop table if exists public.match_evidence;
drop function if exists public.staff_stop_live(uuid, text);
