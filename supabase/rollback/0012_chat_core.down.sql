alter publication supabase_realtime drop table public.chat_messages, public.chat_members;
drop function if exists public.chat_open_team_chat(uuid);
drop table if exists public.chat_messages;
drop table if exists public.chat_members;
drop table if exists public.chat_conversations;
drop function if exists chat_private.on_message();
drop function if exists chat_private.is_member(uuid);
drop schema if exists chat_private;
