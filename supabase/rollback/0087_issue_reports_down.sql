drop policy if exists issue_reports_insert on storage.objects;
drop policy if exists issue_reports_select on storage.objects;
drop function if exists public.issue_report_set_status(uuid, boolean);
drop function if exists public.issue_reports_list(text, int);
drop function if exists public.issue_report_submit(text, text, jsonb, text, text);
drop table if exists public.issue_reports;
-- bucket 'issue-reports': empty it in the dashboard first, then delete it there
