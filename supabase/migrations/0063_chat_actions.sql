-- Z10: chat actions (star, pin max 5, saved contact names) + push for every text message (3 s instead of 60 s throttle)
create table if not exists public.chat_stars (
  user_id uuid not null references public.profiles(id) on delete cascade,
  message_id bigint not null references public.chat_messages(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, message_id)
);
alter table public.chat_stars enable row level security;

create table if not exists public.chat_pins (
  conversation_id uuid not null references public.chat_conversations(id) on delete cascade,
  message_id bigint not null references public.chat_messages(id) on delete cascade,
  pinned_by uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (conversation_id, message_id)
);
alter table public.chat_pins enable row level security;

create table if not exists public.saved_contacts (
  owner_id uuid not null references public.profiles(id) on delete cascade,
  contact_id uuid not null references public.profiles(id) on delete cascade,
  first_name text not null check (char_length(first_name) between 1 and 40),
  last_name text not null default '' check (char_length(last_name) <= 40),
  created_at timestamptz not null default now(),
  primary key (owner_id, contact_id)
);
alter table public.saved_contacts enable row level security;

create or replace function public.chat_star(p_message bigint, p_on boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); cv uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select conversation_id into cv from public.chat_messages where id = p_message;
  if cv is null or not exists (select 1 from public.chat_members where conversation_id = cv and user_id = me) then
    raise exception 'message not found' using errcode = 'P0002'; end if;
  if p_on then
    insert into public.chat_stars(user_id, message_id) values (me, p_message) on conflict do nothing;
  else
    delete from public.chat_stars where user_id = me and message_id = p_message;
  end if;
end $$;

create or replace function public.chat_starred(p_conv uuid) returns setof bigint
language sql stable security definer set search_path = '' as $$
  select s.message_id from public.chat_stars s
    join public.chat_messages m on m.id = s.message_id
   where s.user_id = (select auth.uid()) and m.conversation_id = p_conv;
$$;

create or replace function public.chat_pin(p_message bigint) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); cv uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select conversation_id into cv from public.chat_messages where id = p_message and deleted_at is null;
  if cv is null or not exists (select 1 from public.chat_members where conversation_id = cv and user_id = me) then
    raise exception 'message not found' using errcode = 'P0002'; end if;
  if exists (select 1 from public.chat_pins where conversation_id = cv and message_id = p_message) then return; end if;
  if (select count(*) from public.chat_pins where conversation_id = cv) >= 5 then
    raise exception 'too many pins' using errcode = 'P0001'; end if;
  insert into public.chat_pins(conversation_id, message_id, pinned_by) values (cv, p_message, me);
end $$;

create or replace function public.chat_unpin(p_message bigint) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); cv uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select conversation_id into cv from public.chat_messages where id = p_message;
  if cv is null or not exists (select 1 from public.chat_members where conversation_id = cv and user_id = me) then
    raise exception 'message not found' using errcode = 'P0002'; end if;
  delete from public.chat_pins where conversation_id = cv and message_id = p_message;
end $$;

create or replace function public.chat_pins(p_conv uuid)
returns table(message_id bigint, kind text, body text, sender_id uuid, pinned_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select p.message_id, m.kind, m.body, m.sender_id, p.created_at
    from public.chat_pins p join public.chat_messages m on m.id = p.message_id
   where p.conversation_id = p_conv and m.deleted_at is null
     and exists (select 1 from public.chat_members cm where cm.conversation_id = p_conv and cm.user_id = (select auth.uid()))
   order by p.created_at desc;
$$;

create or replace function public.contact_save(p_username text, p_first text, p_last text default '') returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); target uuid; f text := btrim(coalesce(p_first, '')); l text := btrim(coalesce(p_last, ''));
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if char_length(f) < 1 or char_length(f) > 40 or char_length(l) > 40 then
    raise exception 'invalid name' using errcode = '22023'; end if;
  select id into target from public.profiles where username = lower(btrim(coalesce(p_username, '')));
  if target is null then raise exception 'user not found' using errcode = 'P0002'; end if;
  if target = me then raise exception 'cannot chat with yourself' using errcode = 'P0001'; end if;
  insert into public.saved_contacts(owner_id, contact_id, first_name, last_name) values (me, target, f, l)
  on conflict (owner_id, contact_id) do update set first_name = excluded.first_name, last_name = excluded.last_name;
end $$;

revoke all on function public.chat_star(bigint, boolean), public.chat_starred(uuid), public.chat_pin(bigint),
  public.chat_unpin(bigint), public.chat_pins(uuid), public.contact_save(text, text, text) from public, anon;
grant execute on function public.chat_star(bigint, boolean), public.chat_starred(uuid), public.chat_pin(bigint),
  public.chat_unpin(bigint), public.chat_pins(uuid), public.contact_save(text, text, text) to authenticated;

-- chat_list: saved contact name wins for private chats
create or replace function public.chat_list()
returns table(conv_id uuid, kind text, title text, avatar_url text, team_id uuid, last_body text, last_kind text, last_at timestamptz, unread integer)
language sql stable security definer set search_path = '' as $$
    select c.id, c.kind,
           case when c.kind = 'dm' then coalesce(nullif(btrim(sc.first_name || ' ' || sc.last_name), ''),
                                                 nullif(btrim(op.display_name), ''), op.username, '?')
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
      left join public.saved_contacts sc on sc.owner_id = me.user_id and sc.contact_id = om.user_id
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

-- push: every text message notifies (was: one per 60 s per chat)
do $$ declare d text; begin
  select pg_get_functiondef(oid) into d from pg_proc where proname = '_chat_push_notify' and pronamespace = 'public'::regnamespace;
  d := replace(d, '60 seconds', '2 seconds');
  execute d;
end $$;
