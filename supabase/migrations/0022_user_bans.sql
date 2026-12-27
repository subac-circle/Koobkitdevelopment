-- gerony - 0022_user_bans.sql
-- Phase 5a: the owner can ban / unban a user (with an optional reason). A ban is REAL:
--   * auth.users.banned_until -> GoTrue refuses sign-in and token refresh,
--   * the user's sessions + refresh tokens are deleted,
--   * profiles.banned_at / ban_reason record it (owner + the user can read; nobody but the RPC can write:
--     profiles has column-level UPDATE grants for display_name/phone/avatar_url only),
--   * the user gets a push notification, and the action is written to audit_logs.
-- An access token that is already issued stays valid until it expires (GoTrue default: 1 hour).

alter table public.profiles add column if not exists banned_at timestamptz;
alter table public.profiles add column if not exists ban_reason text;
alter table public.profiles add constraint profiles_ban_reason_len
    check (ban_reason is null or char_length(ban_reason) <= 200);

alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added','account_banned','account_unbanned']));

create or replace function public.admin_set_ban(p_user uuid, p_banned boolean, p_reason text default null)
returns void
language plpgsql security definer set search_path = '' as $$
declare v_role public.app_role; v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if p_user = (select auth.uid()) then raise exception 'cannot ban yourself' using errcode = '22023'; end if;
    select role into v_role from public.profiles where id = p_user;
    if v_role is null then raise exception 'user not found' using errcode = 'P0002'; end if;
    if v_role = 'owner' then raise exception 'cannot ban an owner' using errcode = '22023'; end if;
    if v_reason is not null and char_length(v_reason) > 200 then
        raise exception 'reason too long' using errcode = '22023'; end if;

    if p_banned then
        update public.profiles set banned_at = now(), ban_reason = v_reason where id = p_user;
        insert into public.notifications (user_id, kind, sender, title, body)
        values (p_user, 'account_banned', 'Admin', 'Akoonkaaga waa la xiray',
                coalesce(v_reason, 'Akoonkaaga waa la xiray. La xiriir admin-ka.'));
        update auth.users set banned_until = now() + interval '100 years' where id = p_user;
        delete from auth.refresh_tokens where user_id::text = p_user::text;
        delete from auth.sessions where user_id = p_user;
    else
        update public.profiles set banned_at = null, ban_reason = null where id = p_user;
        update auth.users set banned_until = null where id = p_user;
        insert into public.notifications (user_id, kind, sender, title, body)
        values (p_user, 'account_unbanned', 'Admin', 'Akoonkaaga waa la furay',
                'Waad ku soo laaban kartaa app-ka.');
    end if;
    perform public.log_audit(case when p_banned then 'ban_user' else 'unban_user' end, 'profiles', p_user::text,
        jsonb_build_object('reason', v_reason));
end; $$;
revoke all on function public.admin_set_ban(uuid, boolean, text) from public, anon;
grant execute on function public.admin_set_ban(uuid, boolean, text) to authenticated;
