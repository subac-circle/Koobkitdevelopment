-- Z9: message requests. First DM from a non-friend (no mutual follow) = pending request for the recipient.
create table if not exists public.chat_requests (
  conversation_id uuid primary key references public.chat_conversations(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  recipient_id uuid not null references public.profiles(id) on delete cascade,
  status text not null default 'pending' check (status in ('pending','accepted','ignored','blocked')),
  created_at timestamptz not null default now()
);
create index if not exists chat_requests_recipient_idx on public.chat_requests(recipient_id, status);
alter table public.chat_requests enable row level security;
-- no policies: only the security-definer functions below touch it

-- existing DMs stay normal
insert into public.chat_requests(conversation_id, sender_id, recipient_id, status)
select c.id, c.created_by, m.user_id, 'accepted'
  from public.chat_conversations c
  join public.chat_members m on m.conversation_id = c.id and m.user_id <> c.created_by
 where c.kind = 'dm' and c.created_by is not null
on conflict do nothing;

create or replace function chat_private.enforce_request() returns trigger
language plpgsql security definer set search_path = '' as $$
declare k text; other uuid; r public.chat_requests%rowtype; friends boolean;
begin
  select kind into k from public.chat_conversations where id = new.conversation_id;
  if k is distinct from 'dm' then return new; end if;
  select user_id into other from public.chat_members
   where conversation_id = new.conversation_id and user_id <> new.sender_id limit 1;
  if other is null then return new; end if;
  select * into r from public.chat_requests where conversation_id = new.conversation_id;
  if found then
    if r.status = 'accepted' then return new; end if;
    if new.sender_id = r.recipient_id then
      -- recipient replies = accepts
      update public.chat_requests set status = 'accepted' where conversation_id = r.conversation_id;
      return new;
    end if;
    raise exception 'request pending' using errcode = 'P0001';
  end if;
  select exists (select 1 from public.user_follows a join public.user_follows b
                   on a.follower_id = b.followed_id and a.followed_id = b.follower_id
                  where a.follower_id = new.sender_id and a.followed_id = other) into friends;
  if friends or exists (select 1 from public.chat_messages m
                         where m.conversation_id = new.conversation_id and m.sender_id = other) then
    insert into public.chat_requests(conversation_id, sender_id, recipient_id, status)
    values (new.conversation_id, new.sender_id, other, 'accepted');
  else
    insert into public.chat_requests(conversation_id, sender_id, recipient_id, status)
    values (new.conversation_id, new.sender_id, other, 'pending');
  end if;
  return new;
end $$;
drop trigger if exists chat_messages_request on public.chat_messages;
create trigger chat_messages_request before insert on public.chat_messages
  for each row execute function chat_private.enforce_request();

-- chat_list hides requests I have not accepted (recipient side)
create or replace function public.chat_list()
returns table(conv_id uuid, kind text, title text, avatar_url text, team_id uuid, last_body text, last_kind text, last_at timestamptz, unread integer)
language sql stable security definer set search_path = '' as $$
    select c.id, c.kind,
           case when c.kind = 'dm' then coalesce(nullif(btrim(op.display_name), ''), op.username, '?')
                else coalesce(c.title, 'Chat') end,
           case when c.kind = 'dm' then op.avatar_url else c.avatar_url end,
           c.team_id, lm.body, lm.kind, coalesce(lm.created_at, c.last_message_at),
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
       and not exists (select 1 from public.chat_requests q
                        where q.conversation_id = c.id and q.recipient_id = me.user_id and q.status <> 'accepted')
     order by coalesce(lm.created_at, c.last_message_at) desc;
$$;

create or replace function public.chat_requests_list()
returns table(conv_id uuid, sender_id uuid, username text, display_name text, avatar_url text,
              first_body text, first_kind text, sent_at timestamptz, status text)
language sql stable security definer set search_path = '' as $$
  select q.conversation_id, q.sender_id, p.username, p.display_name, p.avatar_url,
         lm.body, lm.kind, q.created_at, q.status
    from public.chat_requests q
    join public.profiles p on p.id = q.sender_id
    left join lateral (select m.body, m.kind from public.chat_messages m
                        where m.conversation_id = q.conversation_id and m.sender_id = q.sender_id and m.deleted_at is null
                        order by m.id asc limit 1) lm on true
   where q.recipient_id = (select auth.uid()) and q.status in ('pending','ignored')
     and not exists (select 1 from public.chat_blocks b where b.blocker_id = q.recipient_id and b.blocked_id = q.sender_id)
   order by (q.status = 'pending') desc, q.created_at desc;
$$;

create or replace function public.chat_requests_count() returns integer
language sql stable security definer set search_path = '' as $$
  select count(*)::int from public.chat_requests q
   where q.recipient_id = (select auth.uid()) and q.status = 'pending'
     and not exists (select 1 from public.chat_blocks b where b.blocker_id = q.recipient_id and b.blocked_id = q.sender_id);
$$;

create or replace function public.chat_request_accept(p_conv uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); n int;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  update public.chat_requests set status = 'accepted'
   where conversation_id = p_conv and recipient_id = me;
  get diagnostics n = row_count;
  if n = 0 then raise exception 'request not found' using errcode = 'P0002'; end if;
  -- accepting also lifts an earlier block of that sender
  delete from public.chat_blocks b using public.chat_requests q
   where q.conversation_id = p_conv and b.blocker_id = me and b.blocked_id = q.sender_id;
end $$;

create or replace function public.chat_request_ignore(p_conv uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); n int;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  update public.chat_requests set status = 'ignored'
   where conversation_id = p_conv and recipient_id = me and status = 'pending';
  get diagnostics n = row_count;
  if n = 0 then raise exception 'request not found' using errcode = 'P0002'; end if;
end $$;

create or replace function public.chat_request_block(p_conv uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); s uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select sender_id into s from public.chat_requests where conversation_id = p_conv and recipient_id = me;
  if s is null then raise exception 'request not found' using errcode = 'P0002'; end if;
  insert into public.chat_blocks(blocker_id, blocked_id) values (me, s) on conflict do nothing;
  update public.chat_requests set status = 'blocked' where conversation_id = p_conv;
end $$;

revoke all on function public.chat_requests_list(), public.chat_requests_count(),
  public.chat_request_accept(uuid), public.chat_request_ignore(uuid), public.chat_request_block(uuid) from public, anon;
grant execute on function public.chat_requests_list(), public.chat_requests_count(),
  public.chat_request_accept(uuid), public.chat_request_ignore(uuid), public.chat_request_block(uuid) to authenticated;
