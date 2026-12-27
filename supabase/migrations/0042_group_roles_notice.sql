-- 0042: group chats, part 2 (Phase 3B-2a)
--  * chat_contacts(): the people I already chat with (my private chats) - the list to pick group members from
--  * chat_create_group(title, members, admins_only): optional "only admins can send" group
--  * people who are added (at creation or later) get a notification:
--      "Waxaa @<username of the person who added them> uu kugu daray group-ka <group name>"   (opens the group)
--  * chat_group_set_admin(conv, user, admin): only the owner (creator) makes / removes admins
--  * chat_group_set_send_mode(conv, 'all' | 'admins'): owner / admin
--  * chat_conversations.send_mode + a trigger: in an "admins" group only the owner / admins can send messages
-- Adding people was already owner / admin only (0041). Rollback: supabase/rollback/0042_group_roles_notice.down.sql

alter table public.chat_conversations
    add column if not exists send_mode text not null default 'all' check (send_mode in ('all', 'admins'));

create or replace function public.chat_contacts()
returns table (user_id uuid, username text, display_name text, avatar_url text)
language sql stable security definer set search_path = '' as $$
    select distinct on (p.id) p.id, p.username,
           coalesce(nullif(btrim(p.display_name), ''), p.username), p.avatar_url
      from public.chat_conversations c
      join public.chat_members me on me.conversation_id = c.id and me.user_id = (select auth.uid())
      join public.chat_members o on o.conversation_id = c.id and o.user_id <> me.user_id
      join public.profiles p on p.id = o.user_id
     where c.kind = 'dm' and p.banned_at is null
       and not exists (select 1 from public.chat_blocks b
                        where (b.blocker_id = p.id and b.blocked_id = me.user_id)
                           or (b.blocker_id = me.user_id and b.blocked_id = p.id))
     order by p.id;
$$;
revoke all on function public.chat_contacts() from public, anon;
grant execute on function public.chat_contacts() to authenticated;

create or replace function public._group_notify_added(p_conv uuid, p_by uuid, p_users uuid[]) returns void
language plpgsql security definer set search_path = '' as $$
declare v_title text; v_by text;
begin
    if p_users is null or array_length(p_users, 1) is null then return; end if;
    select c.title into v_title from public.chat_conversations c where c.id = p_conv;
    select coalesce(p.username, 'user') into v_by from public.profiles p where p.id = p_by;
    insert into public.notifications (user_id, kind, sender, title, body, ref, archived)
    select u, 'chat_message', v_by, coalesce(v_title, 'Group'),
           'Waxaa @' || v_by || ' uu kugu daray group-ka ' || coalesce(v_title, ''), 'c:' || p_conv::text, true
      from unnest(p_users) as u;
exception when others then
    null;   -- a notification problem must never undo the group
end $$;
revoke all on function public._group_notify_added(uuid, uuid, uuid[]) from public, anon, authenticated;

drop function if exists public.chat_create_group(text, uuid[]);
create or replace function public.chat_create_group(p_title text, p_members uuid[], p_admins_only boolean default false)
returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_title text := btrim(coalesce(p_title, '')); cid uuid; n int; v_added uuid[];
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if char_length(v_title) < 1 or char_length(v_title) > 80 then
        raise exception 'invalid title' using errcode = 'P0001';
    end if;
    if (select count(*) from public.chat_conversations c
         where c.created_by = me and c.kind = 'group' and c.created_at > now() - interval '1 day') >= 10 then
        raise exception 'too many groups' using errcode = '54000';
    end if;
    insert into public.chat_conversations (kind, title, created_by, send_mode)
    values ('group', v_title, me, case when coalesce(p_admins_only, false) then 'admins' else 'all' end)
    returning id into cid;
    insert into public.chat_members (conversation_id, user_id, role) values (cid, me, 'owner');
    with ins as (
        insert into public.chat_members (conversation_id, user_id, role)
        select cid, p.id, 'member'
          from public.profiles p
         where p.id = any (coalesce(p_members, '{}'::uuid[])) and p.id <> me and p.banned_at is null
           and not exists (select 1 from public.chat_blocks b
                            where (b.blocker_id = p.id and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = p.id))
         limit 49
        on conflict do nothing
        returning user_id
    )
    select array_agg(user_id) into v_added from ins;
    select count(*) into n from public.chat_members where conversation_id = cid;
    if n < 2 then raise exception 'no valid members' using errcode = 'P0001'; end if;
    perform public._group_notify_added(cid, me, v_added);
    return cid;
end $$;
revoke all on function public.chat_create_group(text, uuid[], boolean) from public, anon;
grant execute on function public.chat_create_group(text, uuid[], boolean) to authenticated;

create or replace function public.chat_group_add(p_conv uuid, p_members uuid[]) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_role text; v_added uuid[];
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_conversations c where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group' using errcode = 'P0002';
    end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is null or v_role not in ('owner', 'admin') then raise exception 'forbidden' using errcode = '42501'; end if;
    with ins as (
        insert into public.chat_members (conversation_id, user_id, role)
        select p_conv, p.id, 'member'
          from public.profiles p
         where p.id = any (coalesce(p_members, '{}'::uuid[])) and p.banned_at is null
           and not exists (select 1 from public.chat_blocks b
                            where (b.blocker_id = p.id and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = p.id))
         limit greatest(0, 50 - (select count(*)::int from public.chat_members x where x.conversation_id = p_conv))
        on conflict do nothing
        returning user_id
    )
    select array_agg(user_id) into v_added from ins;
    perform public._group_notify_added(p_conv, me, v_added);
end $$;
revoke all on function public.chat_group_add(uuid, uuid[]) from public, anon;
grant execute on function public.chat_group_add(uuid, uuid[]) to authenticated;

create or replace function public.chat_group_set_admin(p_conv uuid, p_user uuid, p_admin boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_role text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_conversations c where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group' using errcode = 'P0002';
    end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is distinct from 'owner' then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.chat_members
       set role = case when coalesce(p_admin, false) then 'admin' else 'member' end
     where conversation_id = p_conv and user_id = p_user and role <> 'owner';
    if not found then raise exception 'member not found' using errcode = 'P0002'; end if;
end $$;
revoke all on function public.chat_group_set_admin(uuid, uuid, boolean) from public, anon;
grant execute on function public.chat_group_set_admin(uuid, uuid, boolean) to authenticated;

create or replace function public.chat_group_set_send_mode(p_conv uuid, p_mode text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_role text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_mode is null or p_mode not in ('all', 'admins') then raise exception 'invalid mode' using errcode = 'P0001'; end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is null or v_role not in ('owner', 'admin') then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.chat_conversations set send_mode = p_mode where id = p_conv and kind = 'group';
end $$;
revoke all on function public.chat_group_set_send_mode(uuid, text) from public, anon;
grant execute on function public.chat_group_set_send_mode(uuid, text) to authenticated;

create or replace function chat_private.enforce_send_mode() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    if new.kind <> 'call'
       and exists (select 1 from public.chat_conversations c
                    where c.id = new.conversation_id and c.kind = 'group' and c.send_mode = 'admins')
       and not exists (select 1 from public.chat_members m
                        where m.conversation_id = new.conversation_id and m.user_id = new.sender_id
                          and m.role in ('owner', 'admin')) then
        raise exception 'only admins can send in this group' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger chat_messages_send_mode before insert on public.chat_messages
    for each row execute function chat_private.enforce_send_mode();
