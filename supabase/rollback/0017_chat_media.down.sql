alter table public.chat_messages drop constraint if exists chat_messages_voice_secs_chk, drop constraint if exists chat_messages_media_path_chk;
drop policy if exists chat_media_insert on storage.objects;
drop policy if exists chat_media_select on storage.objects;
drop function if exists chat_private.can_access_media(text);
-- Remove the bucket from the dashboard (Storage) after deleting its files; SQL cannot delete storage objects safely.
