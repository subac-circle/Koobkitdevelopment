drop function if exists public.chat_delete_message(bigint);
drop function if exists public.report_chat_message(bigint, text, text);
drop function if exists public.chat_unblock_user(uuid);
drop function if exists public.chat_block_user(uuid);
drop table if exists public.chat_reports;
drop policy if exists chat_messages_select on public.chat_messages;
create policy chat_messages_select on public.chat_messages for select to authenticated
  using (chat_private.is_member(conversation_id));
drop table if exists public.chat_blocks;
drop trigger if exists chat_messages_rate_limit on public.chat_messages;
drop function if exists chat_private.rate_limit();
drop index if exists public.chat_messages_sender_idx;
