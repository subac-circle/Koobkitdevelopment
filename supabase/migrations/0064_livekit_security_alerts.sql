-- 0064_livekit_security_alerts (Koobkit v0.72.0): LiveKit security warnings, builds on the 'livekit_ownership' migration (Z12).
-- 1) ONE LiveKit project = ONE account: a second account that tries the same URL (even with a different key or secret)
--    is refused ('in_use'); the first account gets a warning (kind 'claim_request' when url + key + secret all match,
--    kind 'attempt' when only the URL matches). A unique index makes this race-proof.
-- 2) Usage warnings at 70 / 80 / 90 / 95 / 100 % of the plan limit (free = 5,000 minutes or 50 GB), once per billing period.
-- Warnings are read in the app: Menu > LiveKit-kaaga > top-right icon (rpc my_livekit_warnings*), and also sent as push.

-- ---------------------------------------------------------------- warning kinds
do $$ declare c text; begin
  for c in select conname from pg_constraint
            where conrelid = 'public.livekit_warnings'::regclass and contype = 'c'
              and pg_get_constraintdef(oid) like '%usage_80%' loop
    execute format('alter table public.livekit_warnings drop constraint %I', c);
  end loop;
end $$;
alter table public.livekit_warnings add constraint livekit_warnings_kind_check check (kind in (
  'usage_70','usage_80','usage_90','usage_95','usage_100','claim_request','attempt','transferred','reported'));

-- one URL = one account (normalised: lower case, no trailing slash)
create unique index if not exists user_livekit_url_uq
  on public.user_livekit (lower(regexp_replace(url, '/$', '')));

-- ---------------------------------------------------------------- usage thresholds
create or replace function public._lk_check_usage(p_owner uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare l public.user_livekit%rowtype; u record; lim record; pr record; pct numeric; k text; th int; ttl text; msg text;
begin
  select * into l from public.user_livekit where user_id = p_owner;
  if not found then return; end if;
  select * into u from public._lk_usage_own(p_owner);
  select * into lim from public.lk_plan_limits(l.plan);
  select * into pr from public._lk_period(l.period_start);
  pct := greatest(u.minutes / lim.minutes, u.gb / lim.gb) * 100;
  foreach k in array array['usage_70', 'usage_80', 'usage_90', 'usage_95', 'usage_100'] loop
    th := case k when 'usage_70' then 70 when 'usage_80' then 80 when 'usage_90' then 90 when 'usage_95' then 95 else 100 end;
    if pct >= th then
      ttl := case th when 100 then 'LiveKit: xadkaagii waa dhammaaday' else 'LiveKit: ' || th || '% la isticmaalay' end;
      msg := case th
        when 100 then 'Waxaad isticmaashay xadkaaga billaha ee LiveKit (' || round(u.minutes) || ' daqiiqo / ' || round(u.gb, 1) || ' GB). Tartan cusub ma samayn kartid ilaa ' || to_char(pr.p_end, 'FMDD FMMonth YYYY') || ' ama upgrade.'
        else 'LiveKit-gaagu wuxuu gaaray ' || th || '% xadka billaha (' || round(u.minutes) || ' / ' || lim.minutes || ' daqiiqo, ' || round(u.gb, 1) || ' / ' || lim.gb || ' GB).' end;
      insert into public.livekit_warnings(user_id, kind, title, body, period_start)
      values (p_owner, k, ttl, msg, pr.p_start) on conflict do nothing;
      if found then perform public._lk_notify(p_owner, ttl, msg); end if;
    end if;
  end loop;
end $$;

-- ---------------------------------------------------------------- one LiveKit = one account
create or replace function public.save_my_livekit(p_url text, p_key text, p_secret text, p_label text default null) returns text
language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := (select auth.uid());
  v_url text := btrim(coalesce(p_url, ''));
  v_key text := btrim(coalesce(p_key, ''));
  v_secret text := btrim(coalesce(p_secret, ''));
  v_label text := nullif(left(btrim(coalesce(p_label, '')), 40), '');
  v_sid uuid; v_owner uuid; v_osid uuid; v_okey text; v_osec text; v_claim uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if v_url !~ '^wss://[A-Za-z0-9.-]+(:[0-9]+)?/?$' or char_length(v_url) > 200 then
    raise exception 'invalid livekit url' using errcode = 'P0001'; end if;
  if char_length(v_key) not between 3 and 200 or char_length(v_secret) not between 8 and 200 then
    raise exception 'invalid livekit key' using errcode = 'P0001'; end if;
  if exists (select 1 from public.livekit_bans where user_id = v_uid) then
    raise exception 'livekit blocked' using errcode = 'P0001'; end if;

  -- is this LiveKit project (same URL) already saved by ANOTHER account?
  select l.user_id, l.secret_id, l.api_key into v_owner, v_osid, v_okey from public.user_livekit l
   where lower(regexp_replace(l.url, '/$', '')) = lower(regexp_replace(v_url, '/$', '')) and l.user_id <> v_uid limit 1;
  if v_owner is not null then
    select decrypted_secret into v_osec from vault.decrypted_secrets where id = v_osid;
    if v_okey = v_key and v_osec is not distinct from v_secret then
      -- url + key + secret all equal: the owner can approve a transfer ("it is me") or report
      if exists (select 1 from public.livekit_claims where owner_id = v_owner and requester_id = v_uid and status = 'pending') then
        return 'in_use'; end if;
      if (select count(*) from public.livekit_claims where requester_id = v_uid and created_at > now() - interval '24 hours') >= 3 then
        raise exception 'too many requests' using errcode = 'P0001'; end if;
      v_sid := vault.create_secret(v_secret, 'livekit_claim_' || gen_random_uuid()::text, 'pending LiveKit claim');
      insert into public.livekit_claims(owner_id, requester_id, url, api_key, secret_id)
      values (v_owner, v_uid, v_url, v_key, v_sid) returning id into v_claim;
      insert into public.livekit_warnings(user_id, kind, title, body, claim_id)
      values (v_owner, 'claim_request', 'Isku-day gelitaan aan la oggolayn',
              'Qof kale ayaa isku dayay inuu ku daro LiveKit-gaaga (isla URL, Key iyo Secret). Ma adigaa?', v_claim);
      perform public._lk_notify(v_owner, 'Digniin: LiveKit-gaaga', 'Qof ayaa rabo inuu isticmaalo LiveKit-gaaga. Fur Menu > LiveKit-gaaga > ⚠️');
    else
      -- only the URL (or url + one of key / secret) is the same: refused, the owner is warned (max one warning per 6 hours)
      if not exists (select 1 from public.livekit_warnings
                      where user_id = v_owner and kind = 'attempt' and created_at > now() - interval '6 hours') then
        insert into public.livekit_warnings(user_id, kind, title, body)
        values (v_owner, 'attempt', 'Waxaa la ogaaday isku-day gelitaan ah',
                'Akoon kale ayaa isku dayay inuu isla LiveKit-gaaga (URL) ku daro; waa la diiday. Haddii aadan ogayn, beddel Key iyo Secret-ka LiveKit-gaaga.');
        perform public._lk_notify(v_owner, 'Digniin: LiveKit-gaaga', 'Akoon kale ayaa isku dayay inuu isticmaalo LiveKit-gaaga. Fur Menu > LiveKit-gaaga > ⚠️');
      end if;
    end if;
    return 'in_use';
  end if;

  select secret_id into v_sid from public.user_livekit where user_id = v_uid;
  if v_sid is null then
    v_sid := vault.create_secret(v_secret, 'livekit_' || v_uid::text, 'LiveKit API secret of an organizer');
    insert into public.user_livekit (user_id, url, api_key, secret_id, label) values (v_uid, v_url, v_key, v_sid, v_label);
  else
    perform vault.update_secret(v_sid, v_secret);
    update public.user_livekit set url = v_url, api_key = v_key, label = v_label where user_id = v_uid;
  end if;
  perform public.log_audit('save_my_livekit', 'user_livekit', v_uid::text);
  return 'saved';
end $$;
