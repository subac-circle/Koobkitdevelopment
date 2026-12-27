-- 0016: mark a chat as read up to now (server clock, so the client clock cannot skew read receipts).
create function public.chat_mark_read(p_conv uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  update public.chat_members set last_read_at = clock_timestamp()
   where conversation_id = p_conv and user_id = me;
end $$;
revoke execute on function public.chat_mark_read(uuid) from public, anon;
grant execute on function public.chat_mark_read(uuid) to authenticated;
