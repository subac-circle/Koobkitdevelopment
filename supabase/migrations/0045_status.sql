-- gerony - 0045_status.sql  (Chat > Status, phase S1: post + see, 24 h)
-- A status is a text (on a colour) or a photo (+ caption) that disappears after 24 hours.
-- Who can see it: me, and the people I have a private (1-to-1) chat with, unless one of us blocked the other.
-- The tables are reached ONLY through the functions below (no direct table rights).
-- Photos live in the private bucket `status-media` at <owner id>/<file>.jpg.
-- NOT in this phase: who-saw list for the app, removal of expired photo files from Storage (phase S2).
-- Rollback: supabase/rollback/0045_status.down.sql

create table public.statuses (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid not null references auth.users (id) on delete cascade,
    kind        text not null check (kind in ('text', 'image')),
    body        text check (body is null or char_length(body) <= 700),
    bg_color    text check (bg_color is null or bg_color ~ '^#[0-9A-Fa-f]{6}$'),
    media_path  text,
    media_meta  jsonb,
    created_at  timestamptz not null default now(),
    expires_at  timestamptz not null default now() + interval '24 hours',
    deleted_at  timestamptz,
    constraint statuses_text_chk  check (kind <> 'text'  or (body is not null and btrim(body) <> '')),
    constraint statuses_image_chk check (kind <> 'image' or (media_path is not null and media_path like user_id::text || '/%'))
);
create index statuses_user_idx    on public.statuses (user_id, created_at desc);
create index statuses_expires_idx on public.statuses (expires_at);

create table public.status_views (
    status_id uuid not null references public.statuses (id) on delete cascade,
    viewer_id uuid not null references auth.users (id) on delete cascade,
    viewed_at timestamptz not null default now(),
    primary key (status_id, viewer_id)
);
create index status_views_viewer_idx on public.status_views (viewer_id);

alter table public.statuses enable row level security;
alter table public.status_views enable row level security;
revoke all on public.statuses, public.status_views from anon, authenticated;

-- ---------------------------------------------------------------- who can see whose status
create or replace function chat_private.status_can_view(p_owner uuid) returns boolean
language sql stable security definer set search_path = '' as $$
    select p_owner = (select auth.uid())
        or exists (
            select 1
              from public.chat_conversations c
              join public.chat_members me on me.conversation_id = c.id and me.user_id = (select auth.uid())
              join public.chat_members o  on o.conversation_id = c.id and o.user_id = p_owner
             where c.kind = 'dm'
               and not exists (select 1 from public.chat_blocks b
                                where (b.blocker_id = p_owner and b.blocked_id = me.user_id)
                                   or (b.blocker_id = me.user_id and b.blocked_id = p_owner))
        );
$$;
revoke execute on function chat_private.status_can_view(uuid) from public, anon;
grant execute on function chat_private.status_can_view(uuid) to authenticated;

-- same check for a Storage object name "<owner id>/<file>"
create or replace function chat_private.status_can_view_path(p_name text) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare parts text[];
begin
    parts := string_to_array(p_name, '/');
    if array_length(parts, 1) is distinct from 2 or parts[2] = '' then return false; end if;
    return chat_private.status_can_view(parts[1]::uuid);
exception when others then
    return false;
end $$;
revoke execute on function chat_private.status_can_view_path(text) from public, anon;
grant execute on function chat_private.status_can_view_path(text) to authenticated;

-- ---------------------------------------------------------------- storage
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('status-media', 'status-media', false, 3145728, array['image/jpeg'])
on conflict (id) do nothing;

create policy status_media_select on storage.objects for select to authenticated
    using (bucket_id = 'status-media' and chat_private.status_can_view_path(name));
create policy status_media_insert on storage.objects for insert to authenticated
    with check (bucket_id = 'status-media' and (storage.foldername(name))[1] = (select auth.uid())::text);

-- ---------------------------------------------------------------- functions
create or replace function public.status_post(
    p_kind text, p_body text, p_bg text, p_media_path text, p_meta jsonb default null
) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); v_body text := nullif(btrim(coalesce(p_body, '')), ''); v_id uuid;
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if exists (select 1 from public.profiles p where p.id = me and p.banned_at is not null) then
        raise exception 'account banned' using errcode = '42501';
    end if;
    if p_kind not in ('text', 'image') then raise exception 'invalid kind' using errcode = 'P0001'; end if;
    if (select count(*) from public.statuses s where s.user_id = me and s.created_at > now() - interval '24 hours') >= 30 then
        raise exception 'too many statuses' using errcode = '54000';
    end if;
    if p_kind = 'text' then
        if v_body is null then raise exception 'empty status' using errcode = 'P0001'; end if;
        insert into public.statuses (user_id, kind, body, bg_color)
        values (me, 'text', v_body, coalesce(p_bg, '#14663A')) returning id into v_id;
    else
        if p_media_path is null or p_media_path not like me::text || '/%' then
            raise exception 'invalid media' using errcode = 'P0001';
        end if;
        insert into public.statuses (user_id, kind, body, media_path, media_meta)
        values (me, 'image', v_body, p_media_path, p_meta) returning id into v_id;
    end if;
    return v_id;
end $$;
revoke all on function public.status_post(text, text, text, text, jsonb) from public, anon;
grant execute on function public.status_post(text, text, text, text, jsonb) to authenticated;

create or replace function public.status_feed()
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

create or replace function public.status_mark_seen(p_status uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    insert into public.status_views (status_id, viewer_id)
    select s.id, me from public.statuses s
     where s.id = p_status and s.user_id <> me and s.deleted_at is null and s.expires_at > now()
       and chat_private.status_can_view(s.user_id)
    on conflict do nothing;
end $$;
revoke all on function public.status_mark_seen(uuid) from public, anon;
grant execute on function public.status_mark_seen(uuid) to authenticated;

create or replace function public.status_delete(p_status uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid());
begin
    if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    update public.statuses set deleted_at = now() where id = p_status and user_id = me and deleted_at is null;
end $$;
revoke all on function public.status_delete(uuid) from public, anon;
grant execute on function public.status_delete(uuid) to authenticated;
