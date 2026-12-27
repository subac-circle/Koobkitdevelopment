-- gerony - 0033_chat_dm.sql (phase 5z) DEPLOYED 2026-10-27 (after a rolled-back test "TESTS PASSED (0033)") : Menu > Chat = private chats by username (WhatsApp style)
-- 1) chat_open_dm(username)   -> opens (or creates) the 1-to-1 chat with that user; only the 2 people are members.
-- 2) chat_list()              -> my chats (DMs + team chats): title, picture, last message, time, unread count.
--                                a DM with no message yet is hidden (like WhatsApp).
-- 3) chat_find_users(prefix)  -> up to 10 users whose username starts with the text (min 2 letters) - for "new chat".
-- 4) _chat_push_notify()      -> push also for DMs (ref 'c:<conversation id>', title = sender name).
-- Team chats are unchanged (Sports > My team > the three dots > Chat).
-- Rollback: supabase/rollback/0033_chat_dm.down.sql

create or replace function public.chat_open_dm(p_username text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); target uuid; v_key text; cid uuid;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select p.id into target from public.profiles p where p.username = lower(btrim(coalesce(p_username, '')));
    if target is null then raise exception 'user not found' using errcode = 'P0002'; end if;
    if target = me then raise exception 'cannot chat with yourself' using errcode = 'P0001'; end if;
    if exists (select 1 from public.profiles p where p.id = target and p.banned_at is not null)
       or exists (select 1 from public.chat_blocks b
                   where (b.blocker_id = target and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = target)) then
        raise exception 'user unavailable' using errcode = 'P0001';
    end if;

    v_key := least(me::text, target::text) || ':' || greatest(me::text, target::text);
    select id into cid from public.chat_conversations where dm_key = v_key;
    if cid is null then
        insert into public.chat_conversations (kind, dm_key, created_by) values ('dm', v_key, me) returning id into cid;
    end if;
    insert into public.chat_members (conversation_id, user_id, role)
    values (cid, me, 'member'), (cid, target, 'member') on conflict do nothing;
    return cid;
end $$;
revoke all on function public.chat_open_dm(text) from public, anon;
grant execute on function public.chat_open_dm(text) to authenticated;

create or replace function public.chat_list()
returns table (conv_id uuid, kind text, title text, avatar_url text, team_id uuid,
               last_body text, last_kind text, last_at timestamptz, unread int)
language sql stable security definer set search_path = '' as $$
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
                                         where b.blocker_id = me.user_id and b.blocked_id = m.sender_id)), 0)
      from public.chat_members me
      join public.chat_conversations c on c.id = me.conversation_id
      left join public.chat_members om on om.conversation_id = c.id and om.user_id <> me.user_id and c.kind = 'dm'
      left join public.profiles op on op.id = om.user_id
      left join lateral (select m.body, m.kind, m.created_at from public.chat_messages m
                          where m.conversation_id = c.id and m.deleted_at is null
                          order by m.id desc limit 1) lm on true
     where me.user_id = (select auth.uid())
       and (c.kind <> 'dm' or lm.created_at is not null)
     order by coalesce(lm.created_at, c.last_message_at) desc;
$$;
revoke all on function public.chat_list() from public, anon;
grant execute on function public.chat_list() to authenticated;

create or replace function public.chat_find_users(p_query text)
returns table (user_id uuid, username text, display_name text, avatar_url text)
language sql stable security definer set search_path = '' as $$
    select p.id, p.username, p.display_name, p.avatar_url
      from public.profiles p
     where (select auth.uid()) is not null
       and char_length(btrim(coalesce(p_query, ''))) >= 2
       and p.id <> (select auth.uid())
       and p.banned_at is null
       and starts_with(p.username, lower(btrim(p_query)))
     order by p.username
     limit 10;
$$;
revoke all on function public.chat_find_users(text) from public, anon;
grant execute on function public.chat_find_users(text) to authenticated;

create or replace function public._chat_push_notify() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    v_conv public.chat_conversations%rowtype; v_name text; v_preview text; r record;
    v_ref text; v_title text; v_prefix text;
begin
    if new.deleted_at is not null then return new; end if;
    select * into v_conv from public.chat_conversations where id = new.conversation_id;
    if v_conv.kind = 'team' and v_conv.team_id is not null then
        v_ref := v_conv.team_id::text;
    elsif v_conv.kind = 'dm' then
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
           and not exists (select 1 from public.notifications n
                            where n.user_id = cm.user_id and n.kind = 'chat_message'
                              and n.ref = v_ref
                              and n.created_at > now() - interval '60 seconds')
    loop
        insert into public.notifications (user_id, kind, sender, title, body, ref, archived)
        values (r.user_id, 'chat_message', v_name, v_title, v_prefix || v_preview, v_ref, true);
    end loop;
    return new;
exception when others then
    return new;
end $$;
revoke all on function public._chat_push_notify() from public, anon, authenticated;
