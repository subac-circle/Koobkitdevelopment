create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path to ''
as $function$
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
end $function$;
