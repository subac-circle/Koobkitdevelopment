-- Phase 1a: realtime for notifications + unread index (additive, idempotent).
-- NOTE: the `notifications` and `device_tokens` tables already exist in the live project
-- (created outside the 0001-0006 files); this migration only adds what Alerts needs.
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'notifications'
  ) then
    alter publication supabase_realtime add table public.notifications;
  end if;
end $$;

create index if not exists notifications_user_unread_idx
  on public.notifications (user_id, created_at desc)
  where read_at is null and not archived;
