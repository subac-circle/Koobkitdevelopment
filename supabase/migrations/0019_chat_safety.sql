-- 0019: chat safety: spam limits, block users, report messages, delete messages (own, or any as chat owner/coach).
create index chat_messages_sender_idx on public.chat_messages(sender_id, created_at desc);

-- ---- spam limits: max 8 messages / 10 s, 30 / minute, 10 media / minute per sender ----
create function chat_private.rate_limit() returns trigger
language plpgsql security definer set search_path = '' as $$
declare n10 int; n60 int; nmedia int;
begin
  select count(*) filter (where created_at > now() - interval '10 seconds'),
         count(*),
         count(*) filter (where kind <> 'text')
    into n10, n60, nmedia
    from public.chat_messages
   where sender_id = new.sender_id and created_at > now() - interval '1 minute';
  if n10 >= 8 or n60 >= 30 or (new.kind <> 'text' and nmedia >= 10) then
    raise exception 'too many messages' using errcode = '54000';
  end if;
  return new;
end $$;
revoke execute on function chat_private.rate_limit() from public, anon, authenticated;
create trigger chat_messages_rate_limit before insert on public.chat_messages
  for each row execute function chat_private.rate_limit();

-- ---- blocks (hidden for the blocker only, enforced by RLS so realtime respects it too) ----
create table public.chat_blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
alter table public.chat_blocks enable row level security;
revoke all on public.chat_blocks from anon, authenticated;
grant select on public.chat_blocks to authenticated;
create policy chat_blocks_select_own on public.chat_blocks for select to authenticated
  using (blocker_id = (select auth.uid()));

drop policy chat_messages_select on public.chat_messages;
create policy chat_messages_select on public.chat_messages for select to authenticated
  using (
    chat_private.is_member(conversation_id)
    and deleted_at is null
    and not exists (select 1 from public.chat_blocks b
                    where b.blocker_id = (select auth.uid()) and b.blocked_id = chat_messages.sender_id)
  );

create function public.chat_block_user(p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_user is null or p_user = me then raise exception 'invalid user' using errcode = '22023'; end if;
  if not exists (select 1 from public.profiles where id = p_user) then
    raise exception 'user not found' using errcode = 'P0002'; end if;
  insert into public.chat_blocks(blocker_id, blocked_id) values (me, p_user) on conflict do nothing;
end $$;

create function public.chat_unblock_user(p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  delete from public.chat_blocks where blocker_id = me and blocked_id = p_user;
end $$;

-- ---- reports (only the owner role can read them; a snapshot is kept even if the message is deleted) ----
create table public.chat_reports (
  id bigint generated always as identity primary key,
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  message_id bigint references public.chat_messages(id) on delete set null,
  conversation_id uuid references public.chat_conversations(id) on delete set null,
  reported_user_id uuid references public.profiles(id) on delete set null,
  kind text not null,
  body_snapshot text,
  media_path text,
  reason text not null check (reason in ('spam','abuse','inappropriate','other')),
  note text check (note is null or char_length(note) <= 300),
  created_at timestamptz not null default now(),
  unique (reporter_id, message_id)
);
alter table public.chat_reports enable row level security;
revoke all on public.chat_reports from anon, authenticated;
grant select on public.chat_reports to authenticated;
create policy chat_reports_select_owner on public.chat_reports for select to authenticated
  using (public.is_owner());

create function public.report_chat_message(p_message bigint, p_reason text, p_note text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); m public.chat_messages%rowtype; n int;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into m from public.chat_messages where id = p_message and deleted_at is null;
  if m.id is null or not exists (select 1 from public.chat_members cm where cm.conversation_id = m.conversation_id and cm.user_id = me) then
    raise exception 'message not found' using errcode = 'P0002';
  end if;
  if m.sender_id = me then raise exception 'cannot report your own message' using errcode = '22023'; end if;
  if p_reason is null or p_reason not in ('spam','abuse','inappropriate','other') then
    raise exception 'invalid reason' using errcode = '22023'; end if;
  select count(*) into n from public.chat_reports where reporter_id = me and created_at > now() - interval '1 day';
  if n >= 20 then raise exception 'too many reports' using errcode = '54000'; end if;
  insert into public.chat_reports(reporter_id, message_id, conversation_id, reported_user_id, kind, body_snapshot, media_path, reason, note)
  values (me, m.id, m.conversation_id, m.sender_id, m.kind, left(m.body, 500), m.media_path, p_reason, left(nullif(btrim(coalesce(p_note, '')), ''), 300))
  on conflict (reporter_id, message_id) do nothing;
end $$;

-- ---- delete a message: its sender, or the chat owner (the coach) ----
create function public.chat_delete_message(p_message bigint) returns void
language plpgsql security definer set search_path = '' as $$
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
end $$;

revoke execute on function public.chat_block_user(uuid) from public, anon;
revoke execute on function public.chat_unblock_user(uuid) from public, anon;
revoke execute on function public.report_chat_message(bigint, text, text) from public, anon;
revoke execute on function public.chat_delete_message(bigint) from public, anon;
grant execute on function public.chat_block_user(uuid) to authenticated;
grant execute on function public.chat_unblock_user(uuid) to authenticated;
grant execute on function public.report_chat_message(bigint, text, text) to authenticated;
grant execute on function public.chat_delete_message(bigint) to authenticated;
