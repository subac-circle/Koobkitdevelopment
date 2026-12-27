-- 0013: unique usernames (a-z, 0-9, _ ; 3-20), auto-generated for existing/new users, set_username RPC, exposed in public_profiles.
create schema if not exists app_private;
revoke all on schema app_private from public, anon;

create or replace function app_private.gen_username(p_base text) returns text
language plpgsql security definer set search_path = '' as $$
declare b text; cand text; i int := 0;
begin
  b := left(regexp_replace(lower(coalesce(p_base, '')), '[^a-z0-9_]', '', 'g'), 14);
  if char_length(b) < 3 then b := 'user'; end if;
  loop
    i := i + 1;
    cand := b || '_' || substr(md5(random()::text || clock_timestamp()::text), 1, 4 + (i / 10));
    exit when not exists (select 1 from public.profiles where username = cand);
    if i > 50 then raise exception 'could not generate username'; end if;
  end loop;
  return cand;
end $$;
revoke execute on function app_private.gen_username(text) from public, anon, authenticated;

alter table public.profiles add column username text, add column username_changed_at timestamptz;

update public.profiles set username = app_private.gen_username(coalesce(nullif(display_name, ''), split_part(coalesce(email, ''), '@', 1)))
 where username is null;

alter table public.profiles
  alter column username set not null,
  add constraint profiles_username_format check (username ~ '^[a-z0-9_]{3,20}$'),
  add constraint profiles_username_key unique (username);

create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_name text; v_user text;
begin
  v_name := left(coalesce(nullif(trim(new.raw_user_meta_data ->> 'display_name'), ''),
                          split_part(coalesce(new.email, ''), '@', 1)), 60);
  v_user := lower(trim(coalesce(new.raw_user_meta_data ->> 'username', '')));
  if v_user !~ '^[a-z0-9_]{3,20}$' or exists (select 1 from public.profiles where username = v_user) then
    v_user := app_private.gen_username(coalesce(nullif(v_name, ''), 'user'));
  end if;
  insert into public.profiles (id, email, display_name, username)
  values (new.id, new.email, v_name, v_user);
  return new;
end $$;

grant select (username, username_changed_at) on public.profiles to authenticated;

create or replace view public.public_profiles as
  select id, display_name, avatar_url, username from public.profiles;

create function public.set_username(p_username text) returns text
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); u text := lower(btrim(coalesce(p_username, ''))); cur text; last_at timestamptz;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if u !~ '^[a-z0-9_]{3,20}$' then raise exception 'invalid username' using errcode = '22023'; end if;
  if u in ('admin','administrator','support','egerony','owner','referee','system','moderator','staff','official')
     and not public.is_owner() then
    raise exception 'reserved username' using errcode = '22023';
  end if;
  select username, username_changed_at into cur, last_at from public.profiles where id = me;
  if cur = u then return u; end if;
  if last_at is not null and last_at > now() - interval '7 days' then
    raise exception 'username can be changed once every 7 days' using errcode = '55000';
  end if;
  begin
    update public.profiles set username = u, username_changed_at = now() where id = me;
  exception when unique_violation then
    raise exception 'username taken' using errcode = '23505';
  end;
  return u;
end $$;
revoke execute on function public.set_username(text) from public, anon;
grant execute on function public.set_username(text) to authenticated;
