-- 0034: chat "delete for me" + realtime nudge for "delete for everyone"
--  * chat_message_hidden: which messages a person hid for themselves (only that person is affected)
--  * chat_hide_message(p_message): any member of the conversation hides one message for themselves
--  * chat_messages_select: hidden messages are no longer returned to the person who hid them
--  * chat_list(): last message + unread ignore messages I hid
--  * chat_delete_message(): unchanged rules (sender, or team-chat owner) + "touches" chat_members so the
--    other members' open chat gets a realtime event and drops the message at once (a soft-deleted row
--    no longer passes the select policy, so Realtime would not deliver the message update itself)

create table if not exists public.chat_message_hidden (
  user_id    uuid   not null default auth.uid() references auth.users (id) on delete cascade,
  message_id bigint not null references public.chat_messages (id) on delete cascade,
  hidden_at  timestamptz not null default now(),
  primary key (user_id, message_id)
);
create index if not exists chat_message_hidden_message_idx on public.chat_message_hidden (message_id);

alter table public.chat_message_hidden enable row level security;
revoke all on public.chat_message_hidden from anon, authenticated;
grant select on public.chat_message_hidden to authenticated;
create policy chat_hidden_select on public.chat_message_hidden
  for select to authenticated using (user_id = (select auth.uid()));
-- no insert/update/delete policy: rows are written only by chat_hide_message()

alter policy chat_messages_select on public.chat_messages using (
  chat_private.is_member(conversation_id)
  and deleted_at is null
  and not exists (select 1 from public.chat_blocks b
                   where b.blocker_id = (select auth.uid()) and b.blocked_id = chat_messages.sender_id)
  and not exists (select 1 from public.chat_message_hidden h
                   where h.message_id = chat_messages.id and h.user_id = (select auth.uid()))
);

create or replace function public.chat_hide_message(p_message bigint)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare me uuid := (select auth.uid()); cid uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select conversation_id into cid from public.chat_messages where id = p_message;
  if cid is null or not exists (select 1 from public.chat_members cm where cm.conversation_id = cid and cm.user_id = me) then
    raise exception 'message not found' using errcode = 'P0002';
  end if;
  insert into public.chat_message_hidden (user_id, message_id) values (me, p_message) on conflict do nothing;
end $$;
revoke all on function public.chat_hide_message(bigint) from public, anon;
grant execute on function public.chat_hide_message(bigint) to authenticated;

create or replace function public.chat_delete_message(p_message bigint)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare me uuid := (select auth.uid()); m public.chat_messages%rowtype;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into m from public.chat_messages where id = p_message and deleted_at is null;
  if m.id is null then raise exception 'message not found' using errcode = 'P0002'; end if;
  if m.sender_id <> me and not exists (
       select 1 from public.chat_members cm
        where cm.conversation_id = m.conversation_id and cm.user_id = me and cm.role = 'owner') then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  update public.chat_messages set deleted_at = now() where id = p_message;
  -- realtime nudge for everyone in the chat (no values change)
  update public.chat_members set muted = muted where conversation_id = m.conversation_id;
end $$;

create or replace function public.chat_list()
returns table (conv_id uuid, kind text, title text, avatar_url text, team_id uuid,
               last_body text, last_kind text, last_at timestamptz, unread integer)
language sql
stable
security definer
set search_path = ''
as $$
    select c.id, c.kind,
           case when c.kind = 'dm' then coalesce(nullif(btrim(op.display_name), ''), op.username, '?')
                else coalesce(c.title, 'Chat') end,
           case when c.kind = 'dm' then op.avatar_url else c.avatar_url end,
           c.team_id,
           lm.body, lm.kind, coalesce(lm.created_at, c.last_message_at),
           coalesce((select count(*)::int from public.chat_messages m
                      where m.conversation_id = c.id and m.deleted_at is null
                        and m.sender_id <> me.user_id and m.created_at > me.last_read_at
                        and not exists (select 1 from public.chat_blocks b
                                         where b.blocker_id = me.user_id and b.blocked_id = m.sender_id)
                        and not exists (select 1 from public.chat_message_hidden h
                                         where h.message_id = m.id and h.user_id = me.user_id)), 0)
      from public.chat_members me
      join public.chat_conversations c on c.id = me.conversation_id
      left join public.chat_members om on om.conversation_id = c.id and om.user_id <> me.user_id and c.kind = 'dm'
      left join public.profiles op on op.id = om.user_id
      left join lateral (select m.body, m.kind, m.created_at from public.chat_messages m
                          where m.conversation_id = c.id and m.deleted_at is null
                            and not exists (select 1 from public.chat_message_hidden h
                                             where h.message_id = m.id and h.user_id = me.user_id)
                          order by m.id desc limit 1) lm on true
     where me.user_id = (select auth.uid())
       and (c.kind <> 'dm' or lm.created_at is not null)
     order by coalesce(lm.created_at, c.last_message_at) desc;
$$;
