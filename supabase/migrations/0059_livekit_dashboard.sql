-- Z6b-lite: LiveKit dashboard (name, usage estimate, who is in LIVE sessions now).

alter table public.user_livekit add column if not exists label text check (label is null or char_length(label) <= 40);

-- the old 3-argument version is replaced by one with an optional name
drop function if exists public.save_my_livekit(text, text, text);
create or replace function public.save_my_livekit(p_url text, p_key text, p_secret text, p_label text default null)
returns void language plpgsql security definer set search_path = '' as $f$
declare
    v_uid uuid := (select auth.uid());
    v_url text := btrim(coalesce(p_url, ''));
    v_key text := btrim(coalesce(p_key, ''));
    v_secret text := btrim(coalesce(p_secret, ''));
    v_label text := nullif(left(btrim(coalesce(p_label, '')), 40), '');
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
        insert into public.user_livekit (user_id, url, api_key, secret_id, label) values (v_uid, v_url, v_key, v_sid, v_label);
    else
        perform vault.update_secret(v_sid, v_secret);
        update public.user_livekit set url = v_url, api_key = v_key, label = v_label where user_id = v_uid;
    end if;
    perform public.log_audit('save_my_livekit', 'user_livekit', v_uid::text);
end $f$;
revoke all on function public.save_my_livekit(text, text, text, text) from public, anon;
grant execute on function public.save_my_livekit(text, text, text, text) to authenticated;

-- people holding a token of a LIVE match right now (token life 2 h): players / referees / viewers.
-- p_owner: only the matches of that organizer's tournaments (several organizers share the source name 'own').
create or replace function public._lk_live(p_source text, p_owner uuid default null)
returns table(players integer, referees integer, viewers integer) language sql stable security definer set search_path = '' as $f$
    select count(distinct u.user_id) filter (where u.role = 'player')::integer,
           count(distinct u.user_id) filter (where u.role = 'referee')::integer,
           count(distinct u.user_id) filter (where u.role = 'viewer')::integer
      from public.livekit_usage u
      join public.matches m on m.id = u.match_id
      join public.tournaments t on t.id = m.tournament_id
     where m.status = 'live' and u.source = p_source and u.issued_at > now() - interval '2 hours'
       and (p_owner is null or t.created_by = p_owner);
$f$;
revoke all on function public._lk_live(text, uuid) from public, anon, authenticated;

-- usage estimate (current month) of one organizer's own project
create or replace function public._lk_usage_own(p_owner uuid)
returns table(minutes numeric, gb numeric) language sql stable security definer set search_path = '' as $f$
    select coalesce(sum(x.mins), 0), coalesce(sum(x.mins) filter (where x.role = 'viewer'), 0) * 0.011
      from (
        select u.role,
               least(120, greatest(0, extract(epoch from (coalesce(m.finished_at, now()) - u.issued_at)) / 60)) as mins
          from public.livekit_usage u
          join public.matches m on m.id = u.match_id
          join public.tournaments t on t.id = m.tournament_id
         where u.source = 'own' and t.created_by = p_owner and u.issued_at >= date_trunc('month', now())
      ) x;
$f$;
revoke all on function public._lk_usage_own(uuid) from public, anon, authenticated;

create or replace function public.my_livekit_dashboard()
returns table(name text, url text, minutes integer, gb numeric, limit_minutes integer, limit_gb integer,
              players integer, referees integer, viewers integer)
language sql stable security definer set search_path = '' as $f$
    select coalesce(l.label, regexp_replace(l.url, '^wss://|/$', '', 'g')), l.url,
           round(u.minutes)::integer, round(u.gb, 1), 5000, 50, c.players, c.referees, c.viewers
      from public.user_livekit l,
           lateral public._lk_usage_own(l.user_id) u,
           lateral public._lk_live('own', l.user_id) c
     where l.user_id = (select auth.uid());
$f$;
revoke all on function public.my_livekit_dashboard() from public, anon;
grant execute on function public.my_livekit_dashboard() to authenticated;

-- owner: pool status now also shows who is live on each project
drop function if exists public.admin_pool_status();
create or replace function public.admin_pool_status()
returns table(id uuid, label text, url text, active boolean, minutes integer, gb numeric,
              limit_minutes integer, limit_gb integer, used_pct integer,
              players integer, referees integer, viewers integer)
language plpgsql stable security definer set search_path = '' as $f$
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    return query
        select p.id, p.label, p.url, p.active, round(u.minutes)::integer, round(u.gb, 1),
               p.limit_minutes, p.limit_gb,
               least(999, round(100 * greatest(u.minutes / p.limit_minutes, u.gb / p.limit_gb)))::integer,
               c.players, c.referees, c.viewers
          from public.livekit_pool p,
               lateral public._lk_usage('pool:' || p.id::text) u,
               lateral public._lk_live('pool:' || p.id::text) c
         order by p.created_at;
end $f$;
revoke all on function public.admin_pool_status() from public, anon;
grant execute on function public.admin_pool_status() to authenticated;
