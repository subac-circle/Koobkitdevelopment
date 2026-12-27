drop function if exists public.set_username(text);
create or replace view public.public_profiles as select id, display_name, avatar_url from public.profiles;
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    insert into public.profiles (id, email, display_name)
    values (new.id, new.email, left(coalesce(nullif(trim(new.raw_user_meta_data ->> 'display_name'), ''), split_part(coalesce(new.email, ''), '@', 1)), 60));
    return new;
end $$;
alter table public.profiles drop constraint if exists profiles_username_key, drop constraint if exists profiles_username_format;
alter table public.profiles drop column if exists username, drop column if exists username_changed_at;
drop function if exists app_private.gen_username(text);
drop schema if exists app_private;
