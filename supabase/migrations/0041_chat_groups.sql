-- 0041: group chats (kind = 'group'; the table already allowed it). Phase 3B.
--  * chat_create_group(title, member ids) -> conversation id   (creator = owner; blocked / banned people are skipped)
--  * chat_group_add / chat_group_remove / chat_group_rename    (owner and admin only)
--  * chat_group_leave                                          (the owner leaves -> the longest-standing admin / member becomes owner)
--  * a message in a group notifies the other members like a private chat (ref 'c:<id>', title = group name, "Name: text")
-- Limits: 50 members, 10 new groups per person per day. Rollback: supabase/rollback/0041_chat_groups.down.sql

create or replace function public.chat_create_group(p_title text, p_members uuid[]) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_title text := btrim(coalesce(p_title, '')); cid uuid; n int;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if char_length(v_title) < 1 or char_length(v_title) > 80 then
        raise exception 'invalid title' using errcode = 'P0001';
    end if;
    if (select count(*) from public.chat_conversations c
         where c.created_by = me and c.kind = 'group' and c.created_at > now() - interval '1 day') >= 10 then
        raise exception 'too many groups' using errcode = '54000';
    end if;
    insert into public.chat_conversations (kind, title, created_by) values ('group', v_title, me) returning id into cid;
    insert into public.chat_members (conversation_id, user_id, role) values (cid, me, 'owner');
    insert into public.chat_members (conversation_id, user_id, role)
    select cid, p.id, 'member'
      from public.profiles p
     where p.id = any (coalesce(p_members, '{}'::uuid[])) and p.id <> me and p.banned_at is null
       and not exists (select 1 from public.chat_blocks b
                        where (b.blocker_id = p.id and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = p.id))
     limit 49
    on conflict do nothing;
    select count(*) into n from public.chat_members where conversation_id = cid;
    if n < 2 then raise exception 'no valid members' using errcode = 'P0001'; end if;   -- undoes the group
    return cid;
end $$;
revoke all on function public.chat_create_group(text, uuid[]) from public, anon;
grant execute on function public.chat_create_group(text, uuid[]) to authenticated;

create or replace function public.chat_group_add(p_conv uuid, p_members uuid[]) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_role text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_conversations c where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group' using errcode = 'P0002';
    end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is null or v_role not in ('owner', 'admin') then raise exception 'forbidden' using errcode = '42501'; end if;
    insert into public.chat_members (conversation_id, user_id, role)
    select p_conv, p.id, 'member'
      from public.profiles p
     where p.id = any (coalesce(p_members, '{}'::uuid[])) and p.banned_at is null
       and not exists (select 1 from public.chat_blocks b
                        where (b.blocker_id = p.id and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = p.id))
     limit greatest(0, 50 - (select count(*)::int from public.chat_members x where x.conversation_id = p_conv))
    on conflict do nothing;
end $$;
revoke all on function public.chat_group_add(uuid, uuid[]) from public, anon;
grant execute on function public.chat_group_add(uuid, uuid[]) to authenticated;

create or replace function public.chat_group_remove(p_conv uuid, p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_me text; v_target text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_conversations c where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group' using errcode = 'P0002';
    end if;
    select m.role into v_me from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    select m.role into v_target from public.chat_members m where m.conversation_id = p_conv and m.user_id = p_user;
    if v_me is null or v_me not in ('owner', 'admin') or v_target is null or p_user = me
       or v_target = 'owner' or (v_me = 'admin' and v_target = 'admin') then
        raise exception 'forbidden' using errcode = '42501';
    end if;
    delete from public.chat_members where conversation_id = p_conv and user_id = p_user;
end $$;
revoke all on function public.chat_group_remove(uuid, uuid) from public, anon;
grant execute on function public.chat_group_remove(uuid, uuid) to authenticated;

create or replace function public.chat_group_rename(p_conv uuid, p_title text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_title text := btrim(coalesce(p_title, '')); v_role text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if char_length(v_title) < 1 or char_length(v_title) > 80 then raise exception 'invalid title' using errcode = 'P0001'; end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is null or v_role not in ('owner', 'admin') then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.chat_conversations set title = v_title where id = p_conv and kind = 'group';
end $$;
revoke all on function public.chat_group_rename(uuid, text) from public, anon;
grant execute on function public.chat_group_rename(uuid, text) to authenticated;

create or replace function public.chat_group_leave(p_conv uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_role text; v_next uuid;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_conversations c where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group' using errcode = 'P0002';
    end if;
    select m.role into v_role from public.chat_members m where m.conversation_id = p_conv and m.user_id = me;
    if v_role is null then raise exception 'not a member' using errcode = '42501'; end if;
    delete from public.chat_members where conversation_id = p_conv and user_id = me;
    if v_role = 'owner' then
        select m.user_id into v_next from public.chat_members m
         where m.conversation_id = p_conv
         order by (m.role = 'admin') desc, m.joined_at asc limit 1;
        if v_next is not null then
            update public.chat_members set role = 'owner' where conversation_id = p_conv and user_id = v_next;
        end if;
    end if;
end $$;
revoke all on function public.chat_group_leave(uuid) from public, anon;
grant execute on function public.chat_group_leave(uuid) to authenticated;

-- _chat_push_notify as in 0038, but groups notify too (the ONLY change: kind in ('dm','group'))
create or replace function public._chat_push_notify() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    v_conv public.chat_conversations%rowtype; v_name text; v_preview text; r record;
    v_ref text; v_title text; v_prefix text;
begin
    if new.deleted_at is not null then return new; end if;
    if new.kind = 'call' and new.body not like '%:missed' then return new; end if;
    select * into v_conv from public.chat_conversations where id = new.conversation_id;
    if v_conv.kind = 'team' and v_conv.team_id is not null then
        v_ref := v_conv.team_id::text;
    elsif v_conv.kind in ('dm', 'group') then
        v_ref := 'c:' || v_conv.id::text;
    else
        return new;
    end if;

    select coalesce(nullif(btrim(p.display_name), ''), p.username, 'Xubin') into v_name
      from public.profiles p where p.id = new.sender_id;
    v_name := coalesce(v_name, 'Xubin');
    if v_conv.kind = 'dm' then
        v_title := v_name; v_prefix := '';
    else
        v_title := coalesce(v_conv.title, 'Chat'); v_prefix := v_name || ': ';
    end if;
    v_preview := case new.kind
        when 'image' then chr(128247) || ' Sawir'
        when 'voice' then chr(127908) || ' Fariin cod'
        when 'file'  then 'Fayl'
        when 'call'  then chr(128222) || ' Wicitaan laga waayay'
        else left(coalesce(new.body, ''), 100) end;

    for r in
        select cm.user_id
          from public.chat_members cm
         where cm.conversation_id = new.conversation_id
           and cm.user_id <> new.sender_id
           and not cm.muted
           and not exists (select 1 from public.chat_blocks b
                            where b.blocker_id = cm.user_id and b.blocked_id = new.sender_id)
           and not exists (select 1 from public.profiles p
                            where p.id = cm.user_id and p.banned_at is not null)
           and (new.kind <> 'text'
                or not exists (select 1 from public.notifications n
                                where n.user_id = cm.user_id and n.kind = 'chat_message'
                                  and n.ref = v_ref
                                  and n.created_at > now() - interval '60 seconds'))
    loop
        insert into public.notifications (user_id, kind, sender, title, body, ref, archived)
        values (r.user_id, 'chat_message', v_name, v_title, v_prefix || v_preview, v_ref, true);
    end loop;
    return new;
exception when others then
    return new;
end $$;
revoke all on function public._chat_push_notify() from public, anon, authenticated;
