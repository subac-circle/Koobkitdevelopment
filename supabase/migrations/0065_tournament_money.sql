-- 0065_tournament_money (Koobkit v0.73.0, part 1 of 2)
-- 1) JOINING FEE (replaces "entry fee"): tournaments.entry_fee_cents (+ entry_type 'paid' when > 0, as the old check wants).
-- 2) LOSER REFUND: loser_refund_bp = 0 (nothing) or 50..5000 basis points (0.5 % .. 50 %) of the fee a beaten player paid.
-- 3) WINNER PRIZE: prize_kind 'none' | 'percent' (prize_value = basis points of ALL fees, 1..10000) | 'fixed' (prize_value = cents, e.g. 1000 = $10).
-- NOTE: the app only RECORDS and SHOWS these numbers; it does not collect or pay out money.
alter table public.tournaments
  add column if not exists loser_refund_bp integer not null default 0,
  add column if not exists prize_kind text not null default 'none',
  add column if not exists prize_value integer not null default 0;

alter table public.tournaments drop constraint if exists tournaments_money_chk;
alter table public.tournaments add constraint tournaments_money_chk check (
  entry_fee_cents between 0 and 100000
  and (loser_refund_bp = 0 or loser_refund_bp between 50 and 5000)
  and (loser_refund_bp = 0 or entry_fee_cents > 0)
  and ((prize_kind = 'none' and prize_value = 0)
    or (prize_kind = 'percent' and prize_value between 1 and 10000 and entry_fee_cents > 0)
    or (prize_kind = 'fixed' and prize_value between 1 and 10000000))
);

-- the overview view gets the new columns at the END (existing columns keep their order)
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
    loser_refund_bp, prize_kind, prize_value
   FROM tournaments t
  WHERE (status <> 'draft'::text OR is_owner()) AND NOT (EXISTS ( SELECT 1 FROM tournament_hidden h
          WHERE h.tournament_id = t.id AND h.user_id = (( SELECT auth.uid() AS uid))));

-- the organizer (or the owner) sets the money terms (joining fee, loser refund, winner prize) of ONE tournament
create or replace function public.set_tournament_money(
  p_id uuid, p_fee_cents integer, p_refund_bp integer, p_prize_kind text, p_prize_value integer
) returns void language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := (select auth.uid());
  t public.tournaments%rowtype;
  v_joined int; v_pool numeric; v_refunds numeric;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into t from public.tournaments where id = p_id;
  if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
  if t.created_by is distinct from v_uid and not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
  if t.status in ('finished', 'cancelled') then raise exception 'tournament not open' using errcode = 'P0001'; end if;

  if p_fee_cents is null or p_fee_cents not between 0 and 100000 then raise exception 'invalid fee' using errcode = 'P0001'; end if;
  if p_refund_bp is null or not (p_refund_bp = 0 or p_refund_bp between 50 and 5000) then raise exception 'invalid refund' using errcode = 'P0001'; end if;
  if p_prize_kind not in ('none', 'percent', 'fixed') or p_prize_value is null
     or (p_prize_kind = 'none' and p_prize_value <> 0)
     or (p_prize_kind = 'percent' and p_prize_value not between 1 and 10000)
     or (p_prize_kind = 'fixed' and p_prize_value not between 1 and 10000000) then
    raise exception 'invalid prize' using errcode = 'P0001';
  end if;
  -- refund and percent prize only make sense when there is a fee
  if p_fee_cents = 0 and (p_refund_bp > 0 or p_prize_kind = 'percent') then raise exception 'invalid fee plan' using errcode = 'P0001'; end if;
  -- the plan must not pay out more than all the fees together (everybody pays; all but the winner get the refund)
  if p_fee_cents > 0 and coalesce(t.max_participants, 0) >= 2 then
    v_pool := p_fee_cents::numeric * t.max_participants;
    v_refunds := p_fee_cents::numeric * p_refund_bp / 10000 * (t.max_participants - 1);
    if p_prize_kind = 'percent' and (v_pool * p_prize_value / 10000 + v_refunds) > v_pool then raise exception 'invalid fee plan' using errcode = 'P0001'; end if;
    if p_prize_kind = 'fixed' and (p_prize_value + v_refunds) > v_pool then raise exception 'invalid fee plan' using errcode = 'P0001'; end if;
  end if;
  -- money terms are locked once somebody joined
  select count(*) into v_joined from public.tournament_participants where tournament_id = p_id;
  if v_joined > 0 and (p_fee_cents <> t.entry_fee_cents or p_refund_bp <> t.loser_refund_bp
                       or p_prize_kind <> t.prize_kind or p_prize_value <> t.prize_value) then
    raise exception 'fees locked' using errcode = 'P0001';
  end if;

  update public.tournaments set
    entry_type = case when p_fee_cents > 0 then 'paid' else 'free' end,
    entry_fee_cents = p_fee_cents, loser_refund_bp = p_refund_bp,
    prize_kind = p_prize_kind, prize_value = p_prize_value
  where id = p_id;
  perform public.log_audit('set_tournament_money', 'tournaments', p_id::text);
end $$;
revoke all on function public.set_tournament_money(uuid, integer, integer, text, integer) from public, anon;
grant execute on function public.set_tournament_money(uuid, integer, integer, text, integer) to authenticated;
