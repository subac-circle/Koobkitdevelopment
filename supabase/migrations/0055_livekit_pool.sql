-- Z6a2: Gerony's own pool of LiveKit projects (the owner adds 4-9+ free projects).
-- Every match is pinned to ONE project at its first token, so switching to another project
-- never interrupts a live match; new matches go to the least-used project.

create table if not exists public.livekit_pool (
    id uuid primary key default gen_random_uuid(),
    label text not null check (char_length(label) between 1 and 40),
    url text not null check (url ~ '^wss://[A-Za-z0-9.-]+(:[0-9]+)?/?$' and char_length(url) <= 200),
    api_key text not null check (char_length(api_key) between 3 and 200),
    secret_id uuid not null,
    limit_minutes integer not null default 5000 check (limit_minutes > 0),
    limit_gb integer not null default 50 check (limit_gb > 0),
    active boolean not null default true,
    created_at timestamptz not null default now()
);
alter table public.livekit_pool enable row level security;
revoke all on public.livekit_pool from anon, authenticated;

-- which project serves a match: 'pool:<uuid>' | 'own' | 'default' (set once, at the first token)
alter table public.matches add column if not exists lk_source text;

-- one row per token issued: the basis of the usage estimate
create table if not exists public.livekit_usage (
    id bigserial primary key,
    match_id uuid not null references public.matches(id) on delete cascade,
    tournament_id uuid not null,
    source text not null,
    user_id uuid not null,
    role text not null,
    issued_at timestamptz not null default now()
);
create index if not exists livekit_usage_source_idx on public.livekit_usage (source, issued_at);
alter table public.livekit_usage enable row level security;
revoke all on public.livekit_usage from anon, authenticated;

-- usage estimate of one source in the current calendar month:
-- minutes = every token holder counted until the match ended (max 120 = token life); GB = viewers only, ~11 MB/min (1.5 Mbps)
create or replace function public._lk_usage(p_source text)
returns table(minutes numeric, gb numeric) language sql stable security definer set search_path = '' as $f$
    select coalesce(sum(x.mins), 0), coalesce(sum(x.mins) filter (where x.role = 'viewer'), 0) * 0.011 / 1.0
      from (
        select u.role,
               least(120, greatest(0, extract(epoch from (coalesce(m.finished_at, now()) - u.issued_at)) / 60)) as mins
          from public.livekit_usage u join public.matches m on m.id = u.match_id
         where u.source = p_source and u.issued_at >= date_trunc('month', now())
      ) x;
$f$;
revoke all on function public._lk_usage(text) from public, anon, authenticated;

create or replace function public.admin_add_pool_livekit(p_label text, p_url text, p_key text, p_secret text)
returns uuid language plpgsql security definer set search_path = '' as $f$
declare v_id uuid := gen_random_uuid(); v_sid uuid;
        v_url text := btrim(coalesce(p_url, '')); v_key text := btrim(coalesce(p_key, '')); v_secret text := btrim(coalesce(p_secret, ''));
        v_label text := btrim(coalesce(p_label, ''));
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if v_url !~ '^wss://[A-Za-z0-9.-]+(:[0-9]+)?/?$' or char_length(v_url) > 200 then
        raise exception 'invalid livekit url' using errcode = 'P0001'; end if;
    if char_length(v_key) not between 3 and 200 or char_length(v_secret) not between 8 and 200 then
        raise exception 'invalid livekit key' using errcode = 'P0001'; end if;
    if char_length(v_label) not between 1 and 40 then v_label := 'LiveKit ' || (select count(*) + 1 from public.livekit_pool); end if;
    if exists (select 1 from public.livekit_pool where url = v_url and api_key = v_key) then
        raise exception 'already in pool' using errcode = 'P0001'; end if;
    if (select count(*) from public.livekit_pool) >= 20 then
        raise exception 'pool full' using errcode = 'P0001'; end if;
    v_sid := vault.create_secret(v_secret, 'livekit_pool_' || v_id::text, 'LiveKit API secret (Gerony pool)');
    insert into public.livekit_pool (id, label, url, api_key, secret_id) values (v_id, v_label, v_url, v_key, v_sid);
    perform public.log_audit('admin_add_pool_livekit', 'livekit_pool', v_id::text);
    return v_id;
end $f$;

create or replace function public.admin_remove_pool_livekit(p_id uuid)
returns void language plpgsql security definer set search_path = '' as $f$
declare v_sid uuid;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select secret_id into v_sid from public.livekit_pool where id = p_id;
    if not found then return; end if;
    -- live matches already pinned to it keep working until they end: only switch it off, delete when unused
    if exists (select 1 from public.matches m where m.lk_source = 'pool:' || p_id::text and m.status = 'live') then
        update public.livekit_pool set active = false where id = p_id;
        raise exception 'in use by a live match: switched off, remove it later' using errcode = 'P0001';
    end if;
    delete from public.livekit_pool where id = p_id;
    delete from vault.secrets where id = v_sid;
    perform public.log_audit('admin_remove_pool_livekit', 'livekit_pool', p_id::text);
end $f$;

create or replace function public.admin_set_pool_active(p_id uuid, p_active boolean)
returns void language plpgsql security definer set search_path = '' as $f$
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    update public.livekit_pool set active = coalesce(p_active, true) where id = p_id;
end $f$;

create or replace function public.admin_pool_status()
returns table(id uuid, label text, url text, active boolean, minutes integer, gb numeric,
              limit_minutes integer, limit_gb integer, used_pct integer)
language plpgsql stable security definer set search_path = '' as $f$
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    return query
        select p.id, p.label, p.url, p.active, round(u.minutes)::integer, round(u.gb, 1),
               p.limit_minutes, p.limit_gb,
               least(999, round(100 * greatest(u.minutes / p.limit_minutes, u.gb / p.limit_gb)))::integer
          from public.livekit_pool p, lateral public._lk_usage('pool:' || p.id::text) u
         order by p.created_at;
end $f$;

-- service role (Edge Function): pin the match to a project (once) and return the pin
create or replace function public.lk_assign_source(p_match uuid)
returns text language plpgsql security definer set search_path = '' as $f$
declare v_src text; v_t uuid; v_org uuid; v_pick uuid;
begin
    select lk_source, tournament_id into v_src, v_t from public.matches where id = p_match for update;
    if v_src is not null then return v_src; end if;
    select created_by into v_org from public.tournaments where id = v_t;
    if exists (select 1 from public.user_livekit where user_id = v_org) then
        v_src := 'own';
    else
        select p.id into v_pick
          from public.livekit_pool p, lateral public._lk_usage('pool:' || p.id::text) u
         where p.active
         order by (u.minutes >= p.limit_minutes * 0.95 or u.gb >= p.limit_gb * 0.95),   -- nearly full ones last
                  greatest(u.minutes / p.limit_minutes, u.gb / p.limit_gb), p.created_at
         limit 1;
        v_src := case when v_pick is null then 'default' else 'pool:' || v_pick::text end;
    end if;
    update public.matches set lk_source = v_src where id = p_match;
    return v_src;
end $f$;

create or replace function public.lk_pool_creds(p_id uuid)
returns table(url text, api_key text, api_secret text) language sql stable security definer set search_path = '' as $f$
    select p.url, p.api_key, d.decrypted_secret
      from public.livekit_pool p join vault.decrypted_secrets d on d.id = p.secret_id
     where p.id = p_id;
$f$;

create or replace function public.lk_log_usage(p_match uuid, p_source text, p_user uuid, p_role text)
returns void language sql security definer set search_path = '' as $f$
    insert into public.livekit_usage (match_id, tournament_id, source, user_id, role)
    select p_match, m.tournament_id, p_source, p_user, p_role from public.matches m where m.id = p_match;
$f$;

revoke all on function public.admin_add_pool_livekit(text, text, text, text), public.admin_remove_pool_livekit(uuid),
    public.admin_set_pool_active(uuid, boolean), public.admin_pool_status(),
    public.lk_assign_source(uuid), public.lk_pool_creds(uuid), public.lk_log_usage(uuid, text, uuid, text)
    from public, anon, authenticated;
grant execute on function public.admin_add_pool_livekit(text, text, text, text), public.admin_remove_pool_livekit(uuid),
    public.admin_set_pool_active(uuid, boolean), public.admin_pool_status() to authenticated;
grant execute on function public.lk_assign_source(uuid), public.lk_pool_creds(uuid), public.lk_log_usage(uuid, text, uuid, text) to service_role;
