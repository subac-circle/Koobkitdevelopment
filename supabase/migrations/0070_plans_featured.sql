-- 0070_plans_featured (Koobkit 1.5.0): organizer PLANS (Free / Plus / Pro / Max), limits enforced on the server,
-- manual payments (EVC Plus / Zaad / Sahal: the person sends the money, writes the transaction number, the OWNER approves),
-- and FEATURED tournaments (an organizer pays for days of top placement on Home).
-- Limits (checked when a tournament is created / its players or viewers are changed) apply to organizers who use Koobkit's
-- LiveKit pool. Organizers with their OWN LiveKit project (menu > LiveKit-kaaga) pay LiveKit themselves and have no limits.
create table if not exists public.plans (
  id text primary key,
  name text not null,
  price_cents integer not null check (price_cents >= 0),
  max_tournaments_month integer,            -- null = unlimited
  max_players integer,                      -- null = unlimited
  max_viewers integer,                      -- null = unlimited
  sort integer not null default 0
);
insert into public.plans (id, name, price_cents, max_tournaments_month, max_players, max_viewers, sort) values
  ('free', 'Free', 0,    2,    20,  20,   0),
  ('plus', 'Plus', 500,  10,   64,  100,  1),
  ('pro',  'Pro',  1200, 30,   128, 300,  2),
  ('max',  'Max',  2500, null, 256, null, 3)
on conflict (id) do nothing;

create table if not exists public.user_plans (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  plan text not null references public.plans(id),
  expires_at timestamptz not null
);

create table if not exists public.payment_orders (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('plan', 'featured')),
  plan text references public.plans(id),
  months integer check (months between 1 and 12),
  tournament_id uuid references public.tournaments(id) on delete cascade,
  days integer check (days between 1 and 30),
  amount_cents integer not null check (amount_cents >= 0),
  method text not null check (method in ('evc', 'zaad', 'sahal', 'other')),
  reference text not null check (char_length(reference) between 3 and 80),
  status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
  note text,
  created_at timestamptz not null default now(),
  decided_at timestamptz,
  decided_by uuid
);
create index if not exists payment_orders_user_idx on public.payment_orders (user_id, created_at desc);
create index if not exists payment_orders_status_idx on public.payment_orders (status, created_at);

create table if not exists public.payment_settings (key text primary key, value text not null);
insert into public.payment_settings (key, value) values
  ('instructions', 'Lacagta ku dir EVC Plus / Zaad / Sahal lambarka Koobkit (owner-ka ayaa halkan geliya lambarka). Kadib halkan ku qor lambarka tixraaca (transaction ID) oo riix Dir.'),
  ('featured_day_cents', '100')
on conflict (key) do nothing;

alter table public.tournaments add column if not exists featured_until timestamptz;

alter table public.plans enable row level security;
alter table public.user_plans enable row level security;
alter table public.payment_orders enable row level security;
alter table public.payment_settings enable row level security;
drop policy if exists plans_read on public.plans;
create policy plans_read on public.plans for select to anon, authenticated using (true);
drop policy if exists user_plans_own on public.user_plans;
create policy user_plans_own on public.user_plans for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists orders_own on public.payment_orders;
create policy orders_own on public.payment_orders for select to authenticated using (user_id = (select auth.uid()) or public.is_owner());
drop policy if exists settings_read on public.payment_settings;
create policy settings_read on public.payment_settings for select to authenticated using (true);
revoke insert, update, delete on public.plans, public.user_plans, public.payment_orders, public.payment_settings from anon, authenticated;

-- the plan that counts now (a plan that expired = free)
create or replace function public._effective_plan(p_user uuid) returns public.plans
language sql stable security definer set search_path = '' as $$
  select p.* from public.plans p
   where p.id = coalesce((select up.plan from public.user_plans up where up.user_id = p_user and up.expires_at > now()), 'free');
$$;
revoke all on function public._effective_plan(uuid) from public, anon, authenticated;

-- LIMITS, enforced on the server
create or replace function public.tg_enforce_plan_limits() returns trigger
language plpgsql security definer set search_path = '' as $$
declare pl public.plans; v_count int;
begin
  if (select auth.uid()) is null then return new; end if;                 -- migrations / service role
  if public.is_owner() then return new; end if;                           -- the owner has no limits
  if new.created_by is null then return new; end if;
  if exists (select 1 from public.user_livekit l where l.user_id = new.created_by) then return new; end if;  -- own LiveKit
  pl := public._effective_plan(new.created_by);
  if tg_op = 'INSERT' and pl.max_tournaments_month is not null then
    select count(*) into v_count from public.tournaments t
     where t.created_by = new.created_by and t.created_at >= date_trunc('month', now()) and t.status <> 'cancelled';
    if v_count >= pl.max_tournaments_month then raise exception 'plan limit: tournaments' using errcode = 'P0001'; end if;
  end if;
  if pl.max_players is not null and new.max_participants is not null and new.max_participants > pl.max_players then
    raise exception 'plan limit: players' using errcode = 'P0001';
  end if;
  if pl.max_viewers is not null then
    if new.max_viewers is null then new.max_viewers := pl.max_viewers;      -- "unlimited" becomes the plan's cap
    elsif new.max_viewers > pl.max_viewers then raise exception 'plan limit: viewers' using errcode = 'P0001'; end if;
  end if;
  return new;
end $$;
drop trigger if exists enforce_plan_limits on public.tournaments;
create trigger enforce_plan_limits before insert or update of max_participants, max_viewers on public.tournaments
  for each row execute function public.tg_enforce_plan_limits();

-- my plan + what I used this month
create or replace function public.my_plan() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); pl public.plans; v_exp timestamptz; v_used int; v_own boolean;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  pl := public._effective_plan(v_uid);
  select up.expires_at into v_exp from public.user_plans up where up.user_id = v_uid and up.expires_at > now();
  select count(*) into v_used from public.tournaments t
   where t.created_by = v_uid and t.created_at >= date_trunc('month', now()) and t.status <> 'cancelled';
  v_own := exists (select 1 from public.user_livekit l where l.user_id = v_uid);
  return jsonb_build_object('plan', pl.id, 'name', pl.name, 'expires_at', v_exp,
    'max_tournaments_month', pl.max_tournaments_month, 'max_players', pl.max_players, 'max_viewers', pl.max_viewers,
    'used_tournaments', v_used, 'has_own_livekit', v_own, 'is_owner', public.is_owner());
end $$;
revoke all on function public.my_plan() from public, anon;
grant execute on function public.my_plan() to authenticated;

create or replace function public.payment_info() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'instructions', coalesce((select value from public.payment_settings where key = 'instructions'), ''),
    'featured_day_cents', coalesce((select value::int from public.payment_settings where key = 'featured_day_cents'), 100));
$$;
revoke all on function public.payment_info() from public, anon;
grant execute on function public.payment_info() to authenticated;

create or replace function public._notify_owners(p_title text, p_body text) returns void
language sql security definer set search_path = '' as $$
  insert into public.notifications (user_id, kind, sender, title, body, archived)
  select p.id, 'info', 'Koobkit', p_title, p_body, false from public.profiles p where p.role = 'owner';
$$;
revoke all on function public._notify_owners(text, text) from public, anon, authenticated;

-- a person asks for a plan (after sending the money by EVC Plus / Zaad / Sahal)
create or replace function public.request_plan_order(p_plan text, p_months integer, p_method text, p_reference text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); pl public.plans; v_id uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into pl from public.plans where id = p_plan;
  if not found or pl.price_cents <= 0 then raise exception 'invalid plan' using errcode = 'P0001'; end if;
  if p_months is null or p_months not between 1 and 12 then raise exception 'invalid months' using errcode = 'P0001'; end if;
  if (select count(*) from public.payment_orders where user_id = v_uid and status = 'pending') >= 5 then
    raise exception 'too many pending orders' using errcode = 'P0001'; end if;
  insert into public.payment_orders (user_id, kind, plan, months, amount_cents, method, reference)
  values (v_uid, 'plan', p_plan, p_months, pl.price_cents * p_months, p_method, btrim(p_reference)) returning id into v_id;
  perform public._notify_owners('Dalab lacag-bixin cusub', 'Plan ' || pl.name || ' x' || p_months || ' bilood. Fur Profile > Beddel profile > Admin > Lacag-bixinta.');
  return v_id;
end $$;
revoke all on function public.request_plan_order(text, integer, text, text) from public, anon;
grant execute on function public.request_plan_order(text, integer, text, text) to authenticated;

-- the organizer asks to FEATURE his tournament for some days
create or replace function public.request_featured_order(p_tournament uuid, p_days integer, p_method text, p_reference text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); t public.tournaments%rowtype; v_day int; v_id uuid;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.tournaments where id = p_tournament;
  if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
  if t.created_by is distinct from v_uid then raise exception 'forbidden' using errcode = '42501'; end if;
  if t.status not in ('open', 'ongoing') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
  if p_days is null or p_days not between 1 and 30 then raise exception 'invalid days' using errcode = 'P0001'; end if;
  if (select count(*) from public.payment_orders where user_id = v_uid and status = 'pending') >= 5 then
    raise exception 'too many pending orders' using errcode = 'P0001'; end if;
  select coalesce((select value::int from public.payment_settings where key = 'featured_day_cents'), 100) into v_day;
  insert into public.payment_orders (user_id, kind, tournament_id, days, amount_cents, method, reference)
  values (v_uid, 'featured', p_tournament, p_days, v_day * p_days, p_method, btrim(p_reference)) returning id into v_id;
  perform public._notify_owners('Dalab lacag-bixin cusub', 'Tartan la soo bandhigo: ' || t.name || ' x' || p_days || ' maalmood.');
  return v_id;
end $$;
revoke all on function public.request_featured_order(uuid, integer, text, text) from public, anon;
grant execute on function public.request_featured_order(uuid, integer, text, text) to authenticated;

-- OWNER: the orders (newest first) with the person's name
create or replace function public.owner_orders(p_status text default 'pending')
returns table(id uuid, kind text, plan text, months integer, tournament_name text, days integer, amount_cents integer,
              method text, reference text, status text, created_at timestamptz, username text, display_name text)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  return query
    select o.id, o.kind, o.plan, o.months, t.name, o.days, o.amount_cents, o.method, o.reference, o.status, o.created_at, p.username, p.display_name
      from public.payment_orders o
      join public.profiles p on p.id = o.user_id
      left join public.tournaments t on t.id = o.tournament_id
     where (p_status is null or o.status = p_status)
     order by o.created_at desc limit 200;
end $$;
revoke all on function public.owner_orders(text) from public, anon;
grant execute on function public.owner_orders(text) to authenticated;

-- OWNER: approve (the plan / the featured days start now) or reject
create or replace function public.owner_decide_order(p_order uuid, p_approve boolean, p_note text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); o public.payment_orders%rowtype; v_active timestamptz; v_start timestamptz; pl_name text;
begin
  if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  select * into o from public.payment_orders where id = p_order for update;
  if not found then raise exception 'order not found' using errcode = 'P0002'; end if;
  if o.status <> 'pending' then raise exception 'order already decided' using errcode = 'P0001'; end if;
  if p_approve then
    if o.kind = 'plan' then
      select expires_at into v_active from public.user_plans where user_id = o.user_id and plan = o.plan and expires_at > now();
      v_start := coalesce(v_active, now());
      insert into public.user_plans (user_id, plan, expires_at) values (o.user_id, o.plan, v_start + o.months * interval '30 days')
      on conflict (user_id) do update set plan = excluded.plan, expires_at = excluded.expires_at;
      select name into pl_name from public.plans where id = o.plan;
    else
      update public.tournaments set featured_until = greatest(coalesce(featured_until, now()), now()) + o.days * interval '1 day'
       where id = o.tournament_id;
    end if;
  end if;
  update public.payment_orders set status = case when p_approve then 'approved' else 'rejected' end,
         note = p_note, decided_at = now(), decided_by = v_uid where id = p_order;
  insert into public.notifications (user_id, kind, sender, title, body, archived)
  values (o.user_id, 'info', 'Koobkit',
          case when p_approve then 'Lacag-bixintaada waa la ansixiyay' else 'Lacag-bixintaada waa la diiday' end,
          case when p_approve then
                 case when o.kind = 'plan' then 'Plan ' || coalesce(pl_name, '') || ' waa furan yahay ' || o.months * 30 || ' maalmood.'
                      else 'Tartankaaga waa la soo bandhigay ' || o.days || ' maalmood.' end
               else coalesce(p_note, 'Lambarka tixraaca lama xaqiijin. Hubi oo mar kale isku day.') end,
          false);
  perform public.log_audit('owner_decide_order', 'payment_orders', p_order::text, jsonb_build_object('approve', p_approve));
end $$;
revoke all on function public.owner_decide_order(uuid, boolean, text) from public, anon;
grant execute on function public.owner_decide_order(uuid, boolean, text) to authenticated;

-- OWNER: the text people see ("send the money to ...") and the price of one featured day
create or replace function public.owner_set_payment_info(p_instructions text, p_featured_day_cents integer) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  if p_featured_day_cents is null or p_featured_day_cents not between 0 and 100000 then raise exception 'invalid price' using errcode = 'P0001'; end if;
  insert into public.payment_settings (key, value) values ('instructions', left(btrim(coalesce(p_instructions, '')), 600))
    on conflict (key) do update set value = excluded.value;
  insert into public.payment_settings (key, value) values ('featured_day_cents', p_featured_day_cents::text)
    on conflict (key) do update set value = excluded.value;
end $$;
revoke all on function public.owner_set_payment_info(text, integer) from public, anon;
grant execute on function public.owner_set_payment_info(text, integer) to authenticated;

-- the overview view gets featured_until at the END
create or replace view public.tournaments_overview with (security_invoker = true) as
 SELECT id, game, name, description, format, status, starts_at, max_participants, created_at,
    (( SELECT count(*) AS count FROM tournament_participants tp WHERE tp.tournament_id = t.id))::integer AS participant_count,
    (EXISTS ( SELECT 1 FROM tournament_participants tp
             LEFT JOIN sport_teams st ON st.id = tp.team_id
          WHERE tp.tournament_id = t.id AND (tp.user_id = (( SELECT auth.uid() AS uid)) OR st.owner_id = (( SELECT auth.uid() AS uid))))) AS joined_by_me,
    platform, match_format, region, rules, entry_type, entry_fee_cents, currency, prize_text, sponsor_name, sponsor_details,
    created_by AS organizer_id, organizer_is_referee, visibility, requires_approval,
    ( SELECT r.status FROM tournament_join_requests r
          WHERE r.tournament_id = t.id AND r.user_id = (( SELECT auth.uid() AS uid))) AS my_request_status,
        CASE
            WHEN created_by = (( SELECT auth.uid() AS uid)) THEN ( SELECT count(*) AS count FROM tournament_join_requests r
              WHERE r.tournament_id = t.id AND r.status = 'pending'::text)
            ELSE 0::bigint
        END::integer AS pending_requests,
    rr_legs, registration_closed,
    ( SELECT p.display_name FROM public_profiles p WHERE p.id = t.created_by) AS organizer_name,
    ( SELECT p.username FROM public_profiles p WHERE p.id = t.created_by) AS organizer_username,
    loser_refund_bp, prize_kind, prize_value, max_viewers, run_mode, featured_until
   FROM tournaments t
  WHERE (status <> 'draft'::text OR is_owner()) AND NOT (EXISTS ( SELECT 1 FROM tournament_hidden h
          WHERE h.tournament_id = t.id AND h.user_id = (( SELECT auth.uid() AS uid))));
