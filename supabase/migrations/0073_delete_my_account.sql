-- Account deletion (Google Play requirement): the signed-in user deletes his own account and data.
-- All FKs to auth.users / profiles are ON DELETE CASCADE or SET NULL (checked), so one delete is enough.
-- Blocked for the owner and for people who still organise an open / ongoing tournament.
create or replace function public.delete_my_account(p_confirm text)
returns void language plpgsql security definer set search_path = '' as $$
declare v uuid := (select auth.uid());
begin
    if v is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_confirm is distinct from 'DELETE' then
        raise exception 'confirmation required' using errcode = 'P0001'; end if;
    if exists (select 1 from public.profiles where id = v and role = 'owner') then
        raise exception 'owner cannot delete' using errcode = 'P0001'; end if;
    if exists (select 1 from public.tournaments where created_by = v and status in ('open', 'ongoing')) then
        raise exception 'active tournaments' using errcode = 'P0001'; end if;
    perform public.log_audit('delete_account', 'profiles', v::text, '{}'::jsonb);
    delete from auth.users where id = v;
end $$;
revoke all on function public.delete_my_account(text) from public, anon;
grant execute on function public.delete_my_account(text) to authenticated;
