-- gerony - 0025_chat_push_media_cleanup.sql  (phase 5p: chat completion)
-- 1) Push for team-chat messages (app closed): a row in `notifications` (kind 'chat_message', archived = true so
--    it does NOT clutter Alerts) -> the existing notifications_push trigger -> send-push. Throttled to one push per
--    person per chat per 60 s. Skips: sender, muted members, members who blocked the sender, banned users.
-- 2) Media cleanup: files of deleted chat messages are removed from Storage by the Edge Function
--    `chat-media-cleanup` (daily). Files that were REPORTED are kept as evidence.
-- Rollback: supabase/rollback/0025_chat_push_media_cleanup.down.sql

-- ---------------------------------------------------------------- 1) push
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
    'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
    'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
    'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
    'chat_message']));

create or replace function public._chat_push_notify() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
    v_conv public.chat_conversations%rowtype; v_name text; v_preview text; r record;
begin
    if new.deleted_at is not null then return new; end if;
    select * into v_conv from public.chat_conversations where id = new.conversation_id;
    if v_conv.team_id is null then return new; end if;      -- the app only has team chats

    select coalesce(nullif(btrim(p.display_name), ''), 'Xubin') into v_name
      from public.profiles p where p.id = new.sender_id;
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
                              and n.ref = v_conv.team_id::text
                              and n.created_at > now() - interval '60 seconds')
    loop
        insert into public.notifications (user_id, kind, sender, title, body, ref, archived)
        values (r.user_id, 'chat_message', v_name, coalesce(v_conv.title, 'Chat'),
                v_name || ': ' || v_preview, v_conv.team_id::text, true);
    end loop;
    return new;
exception when others then
    return new;     -- a push problem must never block sending a message
end $$;
revoke all on function public._chat_push_notify() from public, anon, authenticated;

create trigger chat_messages_push after insert on public.chat_messages
    for each row execute function public._chat_push_notify();

-- chat push rows are only a delivery vehicle: drop them after 2 days
select cron.schedule('chat-notif-cleanup', '23 3 * * *',
    $$delete from public.notifications where kind = 'chat_message' and created_at < now() - interval '2 days'$$);

-- ---------------------------------------------------------------- 2) media cleanup
alter table public.chat_messages add column if not exists media_removed_at timestamptz;

create or replace function public.chat_media_pending(p_limit int default 200)
returns table (id bigint, media_path text)
language sql stable security definer set search_path = '' as $$
    select m.id, m.media_path
      from public.chat_messages m
     where m.deleted_at is not null and m.media_path is not null and m.media_removed_at is null
       and m.deleted_at < now() - interval '10 minutes'
       and not exists (select 1 from public.chat_reports r where r.media_path = m.media_path)  -- keep evidence
     order by m.id
     limit greatest(1, least(coalesce(p_limit, 200), 500));
$$;

create or replace function public.chat_media_mark_removed(p_ids bigint[]) returns void
language sql security definer set search_path = '' as $$
    update public.chat_messages set media_removed_at = now() where id = any (p_ids);
$$;

-- only the Edge Function (service role) may call them
revoke all on function public.chat_media_pending(int) from public, anon, authenticated;
revoke all on function public.chat_media_mark_removed(bigint[]) from public, anon, authenticated;
grant execute on function public.chat_media_pending(int) to service_role;
grant execute on function public.chat_media_mark_removed(bigint[]) to service_role;

create or replace function public._run_chat_media_cleanup() returns void
language plpgsql security definer set search_path = '' as $$
declare v_secret text;
begin
    if not exists (select 1 from public.chat_messages
                    where deleted_at is not null and media_path is not null and media_removed_at is null limit 1) then
        return;     -- nothing to clean: do not call the function at all
    end if;
    select value into v_secret from public.app_config where key = 'push_secret';
    perform net.http_post(
        url := 'https://urbojghiysfhaeekjkrg.supabase.co/functions/v1/chat-media-cleanup',
        headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', coalesce(v_secret, '')),
        body := '{}'::jsonb,
        timeout_milliseconds := 25000
    );
exception when others then
    null;
end $$;
revoke execute on function public._run_chat_media_cleanup() from public, anon, authenticated;

select cron.schedule('chat-media-cleanup', '41 3 * * *', 'select public._run_chat_media_cleanup()');
