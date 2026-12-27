-- rollback of 0038_calls.sql
select cron.unschedule('calls-cleanup');
drop trigger if exists calls_push_stop on public.calls;
drop trigger if exists calls_push_ring on public.calls;
drop function if exists public._call_push();
drop function if exists public.call_pending();
drop function if exists public.call_info(uuid);
drop function if exists public.call_end(uuid);
drop function if exists public.call_cancel(uuid, boolean);
drop function if exists public.call_decline(uuid);
drop function if exists public.call_answer(uuid);
drop function if exists public.call_delivered(uuid);
drop function if exists public.call_start(uuid, text);
drop function if exists public._call_finish(uuid, text);
drop table if exists public.calls;

delete from public.chat_messages where kind = 'call';
drop trigger if exists chat_messages_block_call on public.chat_messages;
drop function if exists chat_private.block_client_call();
alter table public.chat_messages drop constraint chat_messages_check;
alter table public.chat_messages add constraint chat_messages_check check (
    (kind = 'text' and body is not null and char_length(btrim(body)) between 1 and 4000)
    or (kind <> 'text' and media_path is not null and (body is null or char_length(body) <= 1000))
);
alter table public.chat_messages drop constraint chat_messages_kind_check;
alter table public.chat_messages add constraint chat_messages_kind_check
    check (kind in ('text', 'image', 'voice', 'file'));

-- _chat_push_notify back to the version of 0035 (no call lines)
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
