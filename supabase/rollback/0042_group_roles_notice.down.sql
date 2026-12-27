drop trigger if exists chat_messages_send_mode on public.chat_messages;
drop function if exists chat_private.enforce_send_mode();
drop function if exists public.chat_group_set_send_mode(uuid, text);
drop function if exists public.chat_group_set_admin(uuid, uuid, boolean);
drop function if exists public._group_notify_added(uuid, uuid, uuid[]);
drop function if exists public.chat_contacts();
drop function if exists public.chat_create_group(text, uuid[], boolean);
alter table public.chat_conversations drop column if exists send_mode;
-- then re-run chat_create_group(text, uuid[]) and chat_group_add from supabase/migrations/0041_chat_groups.sql
