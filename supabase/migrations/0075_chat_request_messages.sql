-- 0075 (1.11.2): the recipient of a message request reads the sender's first (max 5) messages before accepting.
create or replace function public.chat_request_messages(p_conv uuid)
returns table(body text, kind text, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select m.body, m.kind, m.created_at
    from public.chat_requests q
    join public.chat_messages m on m.conversation_id = q.conversation_id and m.sender_id = q.sender_id and m.deleted_at is null
   where q.conversation_id = p_conv and q.recipient_id = (select auth.uid()) and q.status <> 'accepted'
   order by m.id asc
   limit 5;
$$;
revoke all on function public.chat_request_messages(uuid) from public, anon;
grant execute on function public.chat_request_messages(uuid) to authenticated;
