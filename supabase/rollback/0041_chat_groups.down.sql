-- rollback of 0041_chat_groups.sql (groups that exist stay as rows but nobody can manage them; delete them first if you want)
drop function if exists public.chat_group_leave(uuid);
drop function if exists public.chat_group_rename(uuid, text);
drop function if exists public.chat_group_remove(uuid, uuid);
drop function if exists public.chat_group_add(uuid, uuid[]);
drop function if exists public.chat_create_group(text, uuid[]);
-- then re-run the _chat_push_notify of 0038 (kind = 'dm' only) from supabase/migrations/0038_calls.sql
