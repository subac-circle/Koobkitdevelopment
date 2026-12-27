-- gerony - 0046_status_s2.sql  (Chat > Status, phase S2: clean-up, who saw it, mute)
-- 1) expired / deleted status photos are removed from Storage by the Edge Function `status-media-cleanup`
--    (called every 6 hours by pg_cron, same secret mechanism as chat-media-cleanup); old rows are purged afterwards
-- 2) status_viewers(): the owner sees who saw a status
-- 3) status_set_muted(): hide a person's statuses from the top of my list (status_feed gets `is_muted`)
-- Rollback: supabase/rollback/0046_status_s2.down.sql

alter table public.statuses add column if not exists media_removed_at timestamptz;

-- ---------------------------------------------------------------- 1) clean-up
create or replace function public.status_media_pending(p_limit int default 200)
returns table (id uuid, media_path text)
language sql stable security definer set search_path = '' as $$
    select s.id, s.media_path
      from public.statuses s
     where s.media_path is not null and s.media_removed_at is null
       and (s.expires_at < now() - interval '10 minutes' or s.deleted_at < now() - interval '10 minutes')
     order by s.created_at
     limit greatest(1, least(coalesce(p_limit, 200), 500));
$$;

create or replace function public.status_media_mark_removed(p_ids uuid[]) returns void
language sql security definer set search_path = '' as $$
    update public.statuses set media_removed_at = now() where id = any (p_ids);
$$;

revoke all on function public.status_media_pending(int) from public, anon, authenticated;
revoke all on function public.status_media_mark_removed(uuid[]) from public, anon, authenticated;
grant execute on function public.status_media_pending(int) to service_role;
grant execute on function public.status_media_mark_removed(uuid[]) to service_role;

-- rows whose photo is gone (or that never had one) and that ended more than 3 days ago
create or replace function public.status_purge_old() returns int
language plpgsql security definer set search_path = '' as $$
declare n int;
begin
    delete from public.statuses s
     where (s.expires_at < now() - interval '3 days' or s.deleted_at < now() - interval '3 days')
       and (s.media_path is null or s.media_removed_at is not null);
    get diagnostics n = row_count;
    return n;
end $$;
revoke all on function public.status_purge_old() from public, anon, authenticated;

create or replace function public._run_status_cleanup() returns void
language plpgsql security definer set search_path = '' as $$
declare v_secret text;
begin
    if exists (select 1 from public.statuses s
                where s.media_path is not null and s.media_removed_at is null
                  and (s.expires_at < now() - interval '10 minutes' or s.deleted_at < now() - interval '10 minutes') limit 1) then
        select value into v_secret from public.app_config where key = 'push_secret';
        perform net.http_post(
            url := 'https://urbojghiysfhaeekjkrg.supabase.co/functions/v1/status-media-cleanup',
            headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', coalesce(v_secret, '')),
            body := '{}'::jsonb,
            timeout_milliseconds := 25000
        );
    end if;
    perform public.status_purge_old();
exception when others then
    null;
end $$;
revoke execute on function public._run_status_cleanup() from public, anon, authenticated;

select cron.schedule('status-media-cleanup', '47 */6 * * *', 'select public._run_status_cleanup()');

-- ---------------------------------------------------------------- 2) who saw it
create or replace function public.status_viewers(p_status uuid)
returns table (user_id uuid, display_name text, avatar_url text, viewed_at timestamptz)
language sql stable security definer set search_path = '' as $$
    select v.viewer_id, coalesce(nullif(btrim(p.display_name), ''), p.username, 'Player'), p.avatar_url, v.viewed_at
      from public.status_views v
      join public.statuses s on s.id = v.status_id and s.user_id = (select auth.uid())
      join public.profiles p on p.id = v.viewer_id
     where v.status_id = p_status
     order by v.viewed_at desc
     limit 200;
$$;
revoke all on function public.status_viewers(uuid) from public, anon;
grant execute on function public.status_viewers(uuid) to authenticated;

-- ---------------------------------------------------------------- 3) mute
create table public.status_mutes (
    user_id    uuid not null references auth.users (id) on delete cascade,
    muted_id   uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, muted_id)
);
alter table public.status_mutes enable row level security;
revoke all on public.status_mutes from anon, authenticated;

create or replace function public.status_set_muted(p_user uuid, p_muted boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_user = me then raise exception 'cannot mute yourself' using errcode = 'P0001'; end if;
    if p_muted then
        insert into public.status_mutes (user_id, muted_id) values (me, p_user) on conflict do nothing;
    else
        delete from public.status_mutes where user_id = me and muted_id = p_user;
    end if;
end $$;
revoke all on function public.status_set_muted(uuid, boolean) from public, anon;
grant execute on function public.status_set_muted(uuid, boolean) to authenticated;

-- status_feed: one more column (is_muted) -> the function must be re-created
drop function public.status_feed();
create function public.status_feed()
returns table (
    id uuid, user_id uuid, username text, display_name text, avatar_url text,
    kind text, body text, bg_color text, media_path text, media_meta jsonb,
    created_at timestamptz, expires_at timestamptz, seen boolean, view_count int, is_mine boolean, is_muted boolean
)
language sql stable security definer set search_path = '' as $$
    select s.id, s.user_id, p.username,
           coalesce(nullif(btrim(p.display_name), ''), p.username, 'Player'), p.avatar_url,
           s.kind, s.body, s.bg_color, s.media_path, s.media_meta,
           s.created_at, s.expires_at,
           (s.user_id = (select auth.uid())
              or exists (select 1 from public.status_views v where v.status_id = s.id and v.viewer_id = (select auth.uid()))),
           case when s.user_id = (select auth.uid())
                then (select count(*)::int from public.status_views v where v.status_id = s.id) else 0 end,
           (s.user_id = (select auth.uid())),
           exists (select 1 from public.status_mutes m where m.user_id = (select auth.uid()) and m.muted_id = s.user_id)
      from public.statuses s
      join public.profiles p on p.id = s.user_id
     where s.deleted_at is null and s.expires_at > now() and p.banned_at is null
       and chat_private.status_can_view(s.user_id)
     order by s.user_id, s.created_at asc
     limit 300;
$$;
revoke all on function public.status_feed() from public, anon;
grant execute on function public.status_feed() to authenticated;
