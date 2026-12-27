-- Z8: creator profile + follow system between users.

create table if not exists public.user_follows (
    follower_id uuid not null references public.profiles(id) on delete cascade,
    followed_id uuid not null references public.profiles(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (follower_id, followed_id),
    check (follower_id <> followed_id)
);
create index if not exists user_follows_followed_idx on public.user_follows (followed_id);
alter table public.user_follows enable row level security;
revoke all on public.user_follows from anon, authenticated;
-- everything goes through the RPCs below

create or replace function public.follow_user(p_user uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_user = v_uid then raise exception 'cannot follow yourself' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.profiles where id = p_user) then
        raise exception 'user not found' using errcode = 'P0001'; end if;
    insert into public.user_follows (follower_id, followed_id) values (v_uid, p_user) on conflict do nothing;
end $f$;

create or replace function public.unfollow_user(p_user uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    delete from public.user_follows where follower_id = v_uid and followed_id = p_user;
end $f$;

create or replace function public.creator_profile(p_user uuid)
returns table(id uuid, display_name text, username text, avatar_url text,
              followers integer, following integer, tournaments integer,
              i_follow boolean, follows_me boolean)
language sql stable security definer set search_path = '' as $f$
    select p.id, p.display_name, p.username, p.avatar_url,
           (select count(*) from public.user_follows f where f.followed_id = p.id)::integer,
           (select count(*) from public.user_follows f where f.follower_id = p.id)::integer,
           (select count(*) from public.tournaments t
             where t.created_by = p.id and t.visibility = 'public' and t.status <> 'draft' and t.deleted_at is null)::integer,
           exists (select 1 from public.user_follows f where f.follower_id = (select auth.uid()) and f.followed_id = p.id),
           exists (select 1 from public.user_follows f where f.follower_id = p.id and f.followed_id = (select auth.uid()))
      from public.profiles p where p.id = p_user;
$f$;

revoke all on function public.follow_user(uuid), public.unfollow_user(uuid), public.creator_profile(uuid) from public, anon;
grant execute on function public.follow_user(uuid), public.unfollow_user(uuid), public.creator_profile(uuid) to authenticated;
