-- 0012: chat core (team chat for now), RLS by membership, realtime.
-- kind dm/group exist in the schema but nothing creates them yet (chat is team-only for now).
create schema if not exists chat_private;
revoke all on schema chat_private from public, anon;
grant usage on schema chat_private to authenticated;

create table public.chat_conversations (
  id uuid primary key default gen_random_uuid(),
  kind text not null check (kind in ('dm','group','team')),
  title text check (title is null or char_length(title) between 1 and 80),
  avatar_url text,
  team_id uuid unique references public.sport_teams(id) on delete cascade,
  dm_key text unique,
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  last_message_at timestamptz not null default now(),
  check ((kind = 'dm' and dm_key is not null) or (kind <> 'dm' and dm_key is null)),
  check (kind <> 'team' or team_id is not null),
  check (kind = 'dm' or title is not null)
);

create table public.chat_members (
  conversation_id uuid not null references public.chat_conversations(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  role text not null default 'member' check (role in ('owner','admin','member')),
  muted boolean not null default false,
  last_read_at timestamptz not null default now(),
  joined_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);
create index chat_members_user_idx on public.chat_members(user_id);

create table public.chat_messages (
  id bigint generated always as identity primary key,
  conversation_id uuid not null references public.chat_conversations(id) on delete cascade,
  sender_id uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  kind text not null default 'text' check (kind in ('text','image','voice','file')),
  body text,
  media_path text,
  media_meta jsonb,
  reply_to bigint references public.chat_messages(id) on delete set null,
  created_at timestamptz not null default now(),
  deleted_at timestamptz,
  check (
    (kind = 'text' and body is not null and char_length(btrim(body)) between 1 and 4000)
    or (kind <> 'text' and media_path is not null and (body is null or char_length(body) <= 1000))
  )
);
create index chat_messages_conv_idx on public.chat_messages(conversation_id, id desc);

create function chat_private.is_member(p_conv uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.chat_members m
                 where m.conversation_id = p_conv and m.user_id = (select auth.uid()))
$$;
revoke execute on function chat_private.is_member(uuid) from public, anon;
grant execute on function chat_private.is_member(uuid) to authenticated;

create function chat_private.on_message() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  update public.chat_conversations set last_message_at = new.created_at where id = new.conversation_id;
  update public.chat_members set last_read_at = new.created_at
    where conversation_id = new.conversation_id and user_id = new.sender_id;
  return new;
end $$;
revoke execute on function chat_private.on_message() from public, anon, authenticated;
create trigger chat_messages_after_insert after insert on public.chat_messages
  for each row execute function chat_private.on_message();

alter table public.chat_conversations enable row level security;
alter table public.chat_members enable row level security;
alter table public.chat_messages enable row level security;

revoke all on public.chat_conversations, public.chat_members, public.chat_messages from anon, authenticated;
grant select on public.chat_conversations, public.chat_members, public.chat_messages to authenticated;
grant update (muted, last_read_at) on public.chat_members to authenticated;
grant insert (conversation_id, kind, body, media_path, media_meta, reply_to) on public.chat_messages to authenticated;

create policy chat_conv_select on public.chat_conversations for select to authenticated
  using (chat_private.is_member(id));
create policy chat_members_select on public.chat_members for select to authenticated
  using (chat_private.is_member(conversation_id));
create policy chat_members_update_own on public.chat_members for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy chat_messages_select on public.chat_messages for select to authenticated
  using (chat_private.is_member(conversation_id));
create policy chat_messages_insert on public.chat_messages for insert to authenticated
  with check (sender_id = (select auth.uid()) and chat_private.is_member(conversation_id));

create function public.chat_open_team_chat(p_team uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); t public.sport_teams%rowtype; cid uuid;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.sport_teams where id = p_team;
  if not found then raise exception 'team not found' using errcode = 'P0002'; end if;
  if t.owner_id <> me then raise exception 'forbidden' using errcode = '42501'; end if;
  select id into cid from public.chat_conversations where team_id = p_team;
  if cid is null then
    insert into public.chat_conversations(kind, title, team_id, created_by)
      values ('team', t.name, p_team, me) returning id into cid;
  end if;
  insert into public.chat_members(conversation_id, user_id, role) values (cid, me, 'owner') on conflict do nothing;
  return cid;
end $$;
revoke execute on function public.chat_open_team_chat(uuid) from public, anon;
grant execute on function public.chat_open_team_chat(uuid) to authenticated;

alter publication supabase_realtime add table public.chat_messages, public.chat_members;
