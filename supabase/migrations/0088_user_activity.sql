-- 1.23.0: who is in the app now. The app sends a heartbeat about every minute while it is open.
alter table public.profiles add column if not exists last_seen_at timestamptz;
create index if not exists profiles_last_seen_idx on public.profiles (last_seen_at desc);

create or replace function public.app_heartbeat()
returns void language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then return; end if;
  update public.profiles set last_seen_at = now()
   where id = auth.uid() and (last_seen_at is null or last_seen_at < now() - interval '40 seconds');
end $$;
revoke all on function public.app_heartbeat() from public, anon;
grant execute on function public.app_heartbeat() to authenticated;

-- owner only. online = seen in the last 3 minutes; inactive = everybody else (incl. never seen); today = seen in the last 24 h
create or replace function public.admin_user_activity()
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare r jsonb;
begin
  if not public.is_owner() then raise exception 'forbidden'; end if;
  select jsonb_build_object(
    'online',   count(*) filter (where last_seen_at > now() - interval '3 minutes'),
    'today',    count(*) filter (where last_seen_at > now() - interval '24 hours'),
    'inactive', count(*) filter (where last_seen_at is null or last_seen_at <= now() - interval '3 minutes'),
    'total',    count(*)
  ) into r from public.profiles;
  return r;
end $$;
revoke all on function public.admin_user_activity() from public, anon;
grant execute on function public.admin_user_activity() to authenticated;

create or replace function public.admin_user_activity_list(p_kind text, p_limit int default 200)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_owner() then raise exception 'forbidden'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object('id', u.id, 'name', coalesce(nullif(u.display_name,''), u.username, 'User'),
                                        'username', u.username, 'avatar_url', u.avatar_url, 'last_seen_at', u.last_seen_at)
                     order by u.last_seen_at desc nulls last)
    from (select * from public.profiles
           where case when p_kind = 'online' then last_seen_at > now() - interval '3 minutes'
                      else (last_seen_at is null or last_seen_at <= now() - interval '3 minutes') end
           order by last_seen_at desc nulls last
           limit least(greatest(p_limit, 1), 500)) u
  ), '[]'::jsonb);
end $$;
revoke all on function public.admin_user_activity_list(text, int) from public, anon;
grant execute on function public.admin_user_activity_list(text, int) to authenticated;
