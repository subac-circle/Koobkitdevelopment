-- 0038: voice / video calls between two people (private chats only)  (phase 1C)
--  * calls table: who called whom, kind (voice|video), status, and when the callee's phone confirmed it got the ring
--    (delivered_at -> the caller sees "Ringing"; not yet delivered -> "Calling")
--  * the app can only READ its own calls; every change goes through the call_* functions below
--  * call_start / call_delivered / call_answer / call_decline / call_cancel / call_end / call_info / call_pending
--  * every finished call writes ONE line in the chat (chat_messages.kind = 'call', body 'voice:ended|missed|declined', media_meta.secs)
--    - only the server can write such a line (a trigger refuses the app)
--    - a missed call also notifies the callee (the ring itself goes out through the call-push Edge Function)
--  * triggers on calls call the call-push Edge Function (pg_net + push_secret, like football-alerts): "ring" on insert,
--    "stop" when the call leaves the ringing state (so every phone of the callee stops ringing)
--  * ONE authoritative 60 s deadline (server clock): a call still ringing after 60 s is closed as missed the next time anyone
--    looks at it (call_info) or starts a call; call_answer refuses after 60 s; a call that was answered can never become missed
-- Rollback: supabase/rollback/0038_calls.down.sql

create table public.calls (
    id              uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.chat_conversations (id) on delete cascade,
    caller_id       uuid not null references public.profiles (id) on delete cascade,
    callee_id       uuid not null references public.profiles (id) on delete cascade,
    kind            text not null check (kind in ('voice', 'video')),
    status          text not null default 'ringing'
                    check (status in ('ringing', 'accepted', 'declined', 'missed', 'cancelled', 'ended')),
    delivered_at    timestamptz,
    created_at      timestamptz not null default now(),
    answered_at     timestamptz,
    ended_at        timestamptz,
    check (caller_id <> callee_id)
);
create index calls_caller_idx on public.calls (caller_id, created_at desc);
create index calls_callee_idx on public.calls (callee_id, created_at desc);

alter table public.calls enable row level security;
revoke all on public.calls from public, anon, authenticated;
grant select on public.calls to authenticated;
create policy calls_select_own on public.calls for select to authenticated
    using (caller_id = (select auth.uid()) or callee_id = (select auth.uid()));

-- ---- chat lines for calls ------------------------------------------------------------------------------------------
alter table public.chat_messages drop constraint chat_messages_kind_check;
alter table public.chat_messages add constraint chat_messages_kind_check
    check (kind in ('text', 'image', 'voice', 'file', 'call'));
alter table public.chat_messages drop constraint chat_messages_check;
alter table public.chat_messages add constraint chat_messages_check check (
    (kind = 'text' and body is not null and char_length(btrim(body)) between 1 and 4000)
    or (kind = 'call' and body ~ '^(voice|video):(ended|missed|declined)$')
    or (kind not in ('text', 'call') and media_path is not null and (body is null or char_length(body) <= 1000))
);

create or replace function chat_private.block_client_call() returns trigger
language plpgsql set search_path = '' as $$
begin
    -- security-definer functions run as their owner; the app runs as authenticated
    if new.kind = 'call' and current_user in ('authenticated', 'anon') then
        raise exception 'call lines are written by the server only' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger chat_messages_block_call before insert on public.chat_messages
    for each row execute function chat_private.block_client_call();

-- a finished call -> status + one chat line. Does nothing when the call is already finished.
create or replace function public._call_finish(p_call uuid, p_status text) returns void
language plpgsql security definer set search_path = '' as $$
declare c public.calls%rowtype; v_secs int; v_label text;
begin
    -- the only allowed moves: ringing -> declined | missed | cancelled, accepted -> ended.
    -- A call that was already answered can never become "missed" (accept and timeout at the same moment: one wins).
    update public.calls
       set status = p_status, ended_at = now()
     where id = p_call
       and ((p_status in ('declined', 'missed', 'cancelled') and status = 'ringing')
         or (p_status = 'ended' and status = 'accepted'))
    returning * into c;
    if not found then return; end if;
    v_secs := case when c.answered_at is not null
                   then greatest(0, extract(epoch from (c.ended_at - c.answered_at))::int) else 0 end;
    v_label := case p_status when 'ended' then 'ended' when 'declined' then 'declined' else 'missed' end;
    begin
        insert into public.chat_messages (conversation_id, sender_id, kind, body, media_meta)
        values (c.conversation_id, c.caller_id, 'call', c.kind || ':' || v_label, jsonb_build_object('secs', v_secs));
    exception when others then
        null;   -- a failed chat line must never break the call itself
    end;
end $$;
revoke all on function public._call_finish(uuid, text) from public, anon, authenticated;

-- a missed call notifies the callee (the other call lines do not); everything else is as in 0035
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
           -- the 60 s "one push per chat" rule is for text only; a voice message, a photo or a missed call always notifies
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

-- ---- the call functions --------------------------------------------------------------------------------------------
create or replace function public.call_start(p_conv uuid, p_kind text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_other uuid; cid uuid; r record;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_kind is null or p_kind not in ('voice', 'video') then
        raise exception 'invalid kind' using errcode = 'P0001';
    end if;
    select cm.user_id into v_other
      from public.chat_members cm
      join public.chat_conversations c on c.id = cm.conversation_id
     where cm.conversation_id = p_conv and c.kind = 'dm' and cm.user_id <> me
       and exists (select 1 from public.chat_members x where x.conversation_id = p_conv and x.user_id = me);
    if v_other is null then raise exception 'not a private chat' using errcode = 'P0002'; end if;
    if exists (select 1 from public.profiles p where p.id = v_other and p.banned_at is not null)
       or exists (select 1 from public.chat_blocks b
                   where (b.blocker_id = v_other and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = v_other)) then
        raise exception 'user unavailable' using errcode = 'P0001';
    end if;

    -- close forgotten calls of these two people (nobody answered for 60 s / a call that never ended for 3 h)
    for r in
        select k.id, k.status from public.calls k
         where (k.caller_id in (me, v_other) or k.callee_id in (me, v_other))
           and ((k.status = 'ringing' and k.created_at < now() - interval '60 seconds')
                or (k.status = 'accepted' and k.created_at < now() - interval '3 hours'))
    loop
        perform public._call_finish(r.id, case when r.status = 'ringing' then 'missed' else 'ended' end);
    end loop;

    if exists (select 1 from public.calls k
                where (k.caller_id in (me, v_other) or k.callee_id in (me, v_other))
                  and k.status in ('ringing', 'accepted')) then
        raise exception 'user busy' using errcode = 'P0001';
    end if;
    if (select count(*) from public.calls k where k.caller_id = me and k.created_at > now() - interval '1 minute') >= 5 then
        raise exception 'too many calls' using errcode = '54000';
    end if;

    insert into public.calls (conversation_id, caller_id, callee_id, kind)
    values (p_conv, me, v_other, p_kind) returning id into cid;
    return cid;
end $$;
revoke all on function public.call_start(uuid, text) from public, anon;
grant execute on function public.call_start(uuid, text) to authenticated;

-- the callee's phone got the ring: the caller's screen changes from "Calling" to "Ringing"
create or replace function public.call_delivered(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    update public.calls set delivered_at = coalesce(delivered_at, now())
     where id = p_call and callee_id = me and status = 'ringing';
end $$;
revoke all on function public.call_delivered(uuid) from public, anon;
grant execute on function public.call_delivered(uuid) to authenticated;

create or replace function public.call_answer(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    update public.calls set status = 'accepted', answered_at = now()
     where id = p_call and callee_id = me and status = 'ringing'
       and created_at > now() - interval '60 seconds';
    if not found then raise exception 'call not available' using errcode = 'P0001'; end if;
end $$;
revoke all on function public.call_answer(uuid) from public, anon;
grant execute on function public.call_answer(uuid) to authenticated;

create or replace function public.call_decline(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.calls k where k.id = p_call and k.callee_id = me) then
        raise exception 'not allowed' using errcode = '42501';
    end if;
    perform public._call_finish(p_call, 'declined');
end $$;
revoke all on function public.call_decline(uuid) from public, anon;
grant execute on function public.call_decline(uuid) to authenticated;

-- the caller hangs up while it rings (p_missed = false) or nobody answered for 60 s (p_missed = true)
create or replace function public.call_cancel(p_call uuid, p_missed boolean default false) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.calls k where k.id = p_call and k.caller_id = me) then
        raise exception 'not allowed' using errcode = '42501';
    end if;
    perform public._call_finish(p_call, case when coalesce(p_missed, false) then 'missed' else 'cancelled' end);
end $$;
revoke all on function public.call_cancel(uuid, boolean) from public, anon;
grant execute on function public.call_cancel(uuid, boolean) to authenticated;

create or replace function public.call_end(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.calls k where k.id = p_call and me in (k.caller_id, k.callee_id)) then
        raise exception 'not allowed' using errcode = '42501';
    end if;
    perform public._call_finish(p_call, 'ended');
end $$;
revoke all on function public.call_end(uuid) from public, anon;
grant execute on function public.call_end(uuid) to authenticated;

-- one call with both names: what the call screen and the caller's polling read
create or replace function public.call_info(p_call uuid)
returns table (id uuid, conversation_id uuid, kind text, status text, caller_id uuid, callee_id uuid,
               caller_name text, caller_avatar text, callee_name text, callee_avatar text,
               delivered boolean, created_at timestamptz, answered_at timestamptz, ended_at timestamptz,
               server_now timestamptz)
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    perform public._call_finish(c.id, 'missed')
       from public.calls c
      where c.id = p_call and c.status = 'ringing' and c.created_at < now() - interval '60 seconds'
        and me in (c.caller_id, c.callee_id);
    return query
        select c.id, c.conversation_id, c.kind, c.status, c.caller_id, c.callee_id,
               coalesce(nullif(btrim(cp.display_name), ''), cp.username, '?'), cp.avatar_url,
               coalesce(nullif(btrim(ep.display_name), ''), ep.username, '?'), ep.avatar_url,
               c.delivered_at is not null, c.created_at, c.answered_at, c.ended_at, now()
          from public.calls c
          join public.profiles cp on cp.id = c.caller_id
          join public.profiles ep on ep.id = c.callee_id
         where c.id = p_call and me in (c.caller_id, c.callee_id);
end $$;
revoke all on function public.call_info(uuid) from public, anon;
grant execute on function public.call_info(uuid) to authenticated;

-- the newest call that is ringing for ME right now (used when the app opens, in case the push was late)
create or replace function public.call_pending() returns uuid
language sql stable security definer set search_path = '' as $$
    select c.id from public.calls c
     where c.callee_id = (select auth.uid()) and c.status = 'ringing'
       and c.created_at > now() - interval '60 seconds'
     order by c.created_at desc limit 1;
$$;
revoke all on function public.call_pending() from public, anon;
grant execute on function public.call_pending() to authenticated;

-- ---- push: ring + stop ---------------------------------------------------------------------------------------------
create or replace function public._call_push() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_secret text;
begin
    select value into v_secret from public.app_config where key = 'push_secret';
    perform net.http_post(
        url := 'https://urbojghiysfhaeekjkrg.supabase.co/functions/v1/call-push',
        headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', coalesce(v_secret, '')),
        body := jsonb_build_object('call_id', new.id, 'action', case when tg_op = 'INSERT' then 'ring' else 'stop' end),
        timeout_milliseconds := 10000
    );
    return new;
exception when others then
    return new;     -- a push problem must never stop the call from being created / finished
end $$;
revoke all on function public._call_push() from public, anon, authenticated;
create trigger calls_push_ring after insert on public.calls
    for each row execute function public._call_push();
create trigger calls_push_stop after update of status on public.calls
    for each row when (old.status = 'ringing' and new.status <> 'ringing')
    execute function public._call_push();

select cron.schedule('calls-cleanup', '23 3 * * *',
    $$delete from public.calls where created_at < now() - interval '30 days'$$);
