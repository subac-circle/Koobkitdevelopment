drop index if exists public.notifications_user_unread_idx;
alter publication supabase_realtime drop table public.notifications;
