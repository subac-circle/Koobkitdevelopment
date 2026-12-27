-- gerony - rollback of 0046_status_s2.sql
select cron.unschedule('status-media-cleanup');
drop function if exists public._run_status_cleanup();
drop function if exists public.status_purge_old();
drop function if exists public.status_media_mark_removed(uuid[]);
drop function if exists public.status_media_pending(int);
drop function if exists public.status_viewers(uuid);
drop function if exists public.status_set_muted(uuid, boolean);
drop table if exists public.status_mutes;
alter table public.statuses drop column if exists media_removed_at;
-- status_feed back to the 0045 shape (no is_muted)
drop function public.status_feed();
create function public.status_feed()
returns table (
    id uuid, user_id uuid, username text, display_name text, avatar_url text,
    kind text, body text, bg_color text, media_path text, media_meta jsonb,
    created_at timestamptz, expires_at timestamptz, seen boolean, view_count int, is_mine boolean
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
           (s.user_id = (select auth.uid()))
      from public.statuses s
      join public.profiles p on p.id = s.user_id
     where s.deleted_at is null and s.expires_at > now() and p.banned_at is null
       and chat_private.status_can_view(s.user_id)
     order by s.user_id, s.created_at asc
     limit 300;
$$;
revoke all on function public.status_feed() from public, anon;
grant execute on function public.status_feed() to authenticated;
