-- Z6a: "Your LiveKit": an organizer can bring his own LiveKit Cloud project (url, key, secret).
-- The secret lives encrypted in Supabase Vault; the app can never read it back, only the Edge Function (service role).

create table if not exists public.user_livekit (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    url text not null check (url ~ '^wss://[A-Za-z0-9.-]+(:[0-9]+)?/?$' and char_length(url) <= 200),
    api_key text not null check (char_length(api_key) between 3 and 200),
    secret_id uuid not null,
    created_at timestamptz not null default now()
);
alter table public.user_livekit enable row level security;
revoke all on public.user_livekit from anon, authenticated;   -- no policies: only the RPCs below

create or replace function public.save_my_livekit(p_url text, p_key text, p_secret text)
returns void language plpgsql security definer set search_path = '' as $f$
declare
    v_uid uuid := (select auth.uid());
    v_url text := btrim(coalesce(p_url, ''));
    v_key text := btrim(coalesce(p_key, ''));
    v_secret text := btrim(coalesce(p_secret, ''));
    v_sid uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if v_url !~ '^wss://[A-Za-z0-9.-]+(:[0-9]+)?/?$' or char_length(v_url) > 200 then
        raise exception 'invalid livekit url' using errcode = 'P0001'; end if;
    if char_length(v_key) not between 3 and 200 or char_length(v_secret) not between 8 and 200 then
        raise exception 'invalid livekit key' using errcode = 'P0001'; end if;

    select secret_id into v_sid from public.user_livekit where user_id = v_uid;
    if v_sid is null then
        v_sid := vault.create_secret(v_secret, 'livekit_' || v_uid::text, 'LiveKit API secret of an organizer');
        insert into public.user_livekit (user_id, url, api_key, secret_id) values (v_uid, v_url, v_key, v_sid);
    else
        perform vault.update_secret(v_sid, v_secret);
        update public.user_livekit set url = v_url, api_key = v_key where user_id = v_uid;
    end if;
    perform public.log_audit('save_my_livekit', 'user_livekit', v_uid::text);   -- never logs the key or secret
end $f$;

create or replace function public.my_livekit_status()
returns table(configured boolean, url text) language sql stable security definer set search_path = '' as $f$
    select true, l.url from public.user_livekit l where l.user_id = (select auth.uid())
    union all
    select false, null::text where not exists (select 1 from public.user_livekit l where l.user_id = (select auth.uid()));
$f$;

create or replace function public.delete_my_livekit()
returns void language plpgsql security definer set search_path = '' as $f$
declare v_uid uuid := (select auth.uid()); v_sid uuid;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select secret_id into v_sid from public.user_livekit where user_id = v_uid;
    delete from public.user_livekit where user_id = v_uid;
    if v_sid is not null then delete from vault.secrets where id = v_sid; end if;
    perform public.log_audit('delete_my_livekit', 'user_livekit', v_uid::text);
end $f$;

-- Edge Function only (service role): the credentials to use for a tournament = the organizer's own, if he saved them.
create or replace function public.livekit_creds_for_tournament(p_tournament uuid)
returns table(url text, api_key text, api_secret text) language sql stable security definer set search_path = '' as $f$
    select l.url, l.api_key, d.decrypted_secret
      from public.tournaments t
      join public.user_livekit l on l.user_id = t.created_by
      join vault.decrypted_secrets d on d.id = l.secret_id
     where t.id = p_tournament;
$f$;

revoke all on function public.save_my_livekit(text, text, text), public.my_livekit_status(), public.delete_my_livekit(),
    public.livekit_creds_for_tournament(uuid) from public, anon, authenticated;
grant execute on function public.save_my_livekit(text, text, text), public.my_livekit_status(), public.delete_my_livekit() to authenticated;
grant execute on function public.livekit_creds_for_tournament(uuid) to service_role;
