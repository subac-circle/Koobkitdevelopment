-- 0043: group voice calls (Phase 3B-3). One LiveKit room per call ("gcall-<id>"); the people in a group join with a tap.
--  * group_calls: the call of a group (a group has at most one open call at a time)
--  * group_call_participants: who is in it right now. The phone sends a heartbeat every 20 s; someone silent for 60 s
--    counts as gone, and a call with nobody left is closed (checked whenever someone looks: group_call_active)
--  * group_call_start(conv, kind): starts the call (or returns the open one), joins me, and notifies the other members:
--      "@<username> ayaa bilaabay wicitaan kooxeed. Ku biir."  (a normal push, it does not ring)
--  * group_call_join / heartbeat / leave / active
--  * members can only READ; every change goes through these functions
-- Limits: 50 people in a call, 20 new calls per person per hour. Rollback: supabase/rollback/0043_group_calls.down.sql

create table public.group_calls (
    id              uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.chat_conversations (id) on delete cascade,
    started_by      uuid not null references public.profiles (id) on delete cascade,
    kind            text not null default 'voice' check (kind in ('voice', 'video')),
    started_at      timestamptz not null default now(),
    ended_at        timestamptz
);
create index group_calls_conv_idx on public.group_calls (conversation_id, started_at desc);

create table public.group_call_participants (
    call_id   uuid not null references public.group_calls (id) on delete cascade,
    user_id   uuid not null references public.profiles (id) on delete cascade,
    joined_at timestamptz not null default now(),
    last_seen timestamptz not null default now(),
    left_at   timestamptz,
    primary key (call_id, user_id)
);

alter table public.group_calls enable row level security;
alter table public.group_call_participants enable row level security;
revoke all on public.group_calls, public.group_call_participants from public, anon, authenticated;
grant select on public.group_calls, public.group_call_participants to authenticated;
create policy group_calls_select on public.group_calls for select to authenticated
    using (exists (select 1 from public.chat_members m
                    where m.conversation_id = group_calls.conversation_id and m.user_id = (select auth.uid())));
create policy group_call_participants_select on public.group_call_participants for select to authenticated
    using (exists (select 1 from public.group_calls c
                     join public.chat_members m on m.conversation_id = c.conversation_id
                    where c.id = group_call_participants.call_id and m.user_id = (select auth.uid())));

-- close open calls of a group that nobody is really in any more
create or replace function public._group_call_sweep(p_conv uuid) returns void
language sql security definer set search_path = '' as $$
    update public.group_calls c set ended_at = now()
     where c.conversation_id = p_conv and c.ended_at is null
       and not exists (select 1 from public.group_call_participants p
                        where p.call_id = c.id and p.left_at is null and p.last_seen > now() - interval '60 seconds');
$$;
revoke all on function public._group_call_sweep(uuid) from public, anon, authenticated;

create or replace function public.group_call_active(p_conv uuid)
returns table (id uuid, kind text, started_by uuid, started_by_name text, participants int, joined boolean, started_at timestamptz)
language plpgsql security definer set search_path = '' as $$
#variable_conflict use_column
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if not exists (select 1 from public.chat_members m where m.conversation_id = p_conv and m.user_id = me) then
        return;
    end if;
    perform public._group_call_sweep(p_conv);
    return query
        select c.id, c.kind, c.started_by,
               coalesce(nullif(btrim(pr.display_name), ''), pr.username, '?'),
               (select count(*)::int from public.group_call_participants p
                 where p.call_id = c.id and p.left_at is null and p.last_seen > now() - interval '60 seconds'),
               exists (select 1 from public.group_call_participants p
                        where p.call_id = c.id and p.user_id = me and p.left_at is null
                          and p.last_seen > now() - interval '60 seconds'),
               c.started_at
          from public.group_calls c
          join public.profiles pr on pr.id = c.started_by
         where c.conversation_id = p_conv and c.ended_at is null
         order by c.started_at desc limit 1;
end $$;
revoke all on function public.group_call_active(uuid) from public, anon;
grant execute on function public.group_call_active(uuid) to authenticated;

create or replace function public.group_call_start(p_conv uuid, p_kind text default 'voice') returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); cid uuid; v_title text; v_by text;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_kind is null or p_kind not in ('voice', 'video') then raise exception 'invalid kind' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.chat_conversations c
                     join public.chat_members m on m.conversation_id = c.id and m.user_id = me
                    where c.id = p_conv and c.kind = 'group') then
        raise exception 'not a group member' using errcode = '42501';
    end if;
    perform public._group_call_sweep(p_conv);
    -- an open call already exists: join that one instead of starting a second
    select c.id into cid from public.group_calls c
     where c.conversation_id = p_conv and c.ended_at is null order by c.started_at desc limit 1;
    if cid is not null then return cid; end if;

    if (select count(*) from public.group_calls c where c.started_by = me and c.started_at > now() - interval '1 hour') >= 20 then
        raise exception 'too many calls' using errcode = '54000';
    end if;
    insert into public.group_calls (conversation_id, started_by, kind) values (p_conv, me, p_kind) returning id into cid;
    insert into public.group_call_participants (call_id, user_id) values (cid, me);

    select c.title into v_title from public.chat_conversations c where c.id = p_conv;
    select coalesce(p.username, 'user') into v_by from public.profiles p where p.id = me;
    begin
        insert into public.notifications (user_id, kind, sender, title, body, ref, archived)
        select m.user_id, 'chat_message', v_by, coalesce(v_title, 'Group'),
               chr(128222) || ' @' || v_by || ' ayaa bilaabay wicitaan kooxeed. Ku biir.', 'c:' || p_conv::text, true
          from public.chat_members m
         where m.conversation_id = p_conv and m.user_id <> me and not m.muted
           and not exists (select 1 from public.chat_blocks b
                            where (b.blocker_id = m.user_id and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = m.user_id))
           and not exists (select 1 from public.profiles p where p.id = m.user_id and p.banned_at is not null);
    exception when others then
        null;   -- a notification problem must not stop the call
    end;
    return cid;
end $$;
revoke all on function public.group_call_start(uuid, text) from public, anon;
grant execute on function public.group_call_start(uuid, text) to authenticated;

create or replace function public.group_call_join(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_conv uuid;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select c.conversation_id into v_conv from public.group_calls c where c.id = p_call and c.ended_at is null;
    if v_conv is null then raise exception 'call ended' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.chat_members m where m.conversation_id = v_conv and m.user_id = me) then
        raise exception 'not a group member' using errcode = '42501';
    end if;
    if (select count(*) from public.group_call_participants p
         where p.call_id = p_call and p.left_at is null and p.last_seen > now() - interval '60 seconds'
           and p.user_id <> me) >= 50 then
        raise exception 'call full' using errcode = '54000';
    end if;
    insert into public.group_call_participants (call_id, user_id) values (p_call, me)
    on conflict (call_id, user_id) do update
        set left_at = null, last_seen = now(),
            joined_at = case when public.group_call_participants.left_at is not null then now()
                             else public.group_call_participants.joined_at end;
end $$;
revoke all on function public.group_call_join(uuid) from public, anon;
grant execute on function public.group_call_join(uuid) to authenticated;

create or replace function public.group_call_heartbeat(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    update public.group_call_participants set last_seen = now()
     where call_id = p_call and user_id = me and left_at is null;
    if not found then raise exception 'not in the call' using errcode = 'P0001'; end if;
end $$;
revoke all on function public.group_call_heartbeat(uuid) from public, anon;
grant execute on function public.group_call_heartbeat(uuid) to authenticated;

create or replace function public.group_call_leave(p_call uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_conv uuid;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    update public.group_call_participants set left_at = now() where call_id = p_call and user_id = me and left_at is null;
    select c.conversation_id into v_conv from public.group_calls c where c.id = p_call;
    if v_conv is not null then perform public._group_call_sweep(v_conv); end if;
end $$;
revoke all on function public.group_call_leave(uuid) from public, anon;
grant execute on function public.group_call_leave(uuid) to authenticated;

select cron.schedule('group-calls-cleanup', '31 3 * * *',
    $$delete from public.group_calls where started_at < now() - interval '14 days'$$);
