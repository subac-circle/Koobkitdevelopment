drop function if exists public.find_account(text);
drop trigger if exists profiles_koob_id on public.profiles;
drop function if exists app_private.profiles_set_koob_id();
drop function if exists app_private.gen_koob_id();
alter table public.profiles drop column if exists koob_id;
-- chat_find_users / organizer_add_moderator: restore from migrations before 0072 if needed
