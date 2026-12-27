-- gerony - rollback of 0045_status.sql
drop function if exists public.status_delete(uuid);
drop function if exists public.status_mark_seen(uuid);
drop function if exists public.status_feed();
drop function if exists public.status_post(text, text, text, text, jsonb);
drop policy if exists status_media_select on storage.objects;
drop policy if exists status_media_insert on storage.objects;
delete from storage.objects where bucket_id = 'status-media';
delete from storage.buckets where id = 'status-media';
drop function if exists chat_private.status_can_view_path(text);
drop function if exists chat_private.status_can_view(uuid);
drop table if exists public.status_views;
drop table if exists public.statuses;
