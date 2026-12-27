-- gerony - 0047_tournament_details.sql  (A1: tournament card + details; FREE tournaments first)
-- New facts on a tournament: platform, match format (best of N), region, game rules, entry type/fee, prize text and
-- sponsor (name + details). Everything is ADDITIVE: old app versions keep working (new columns have defaults, the old
-- create_tournament / update_tournament functions are untouched).
-- Paid tournaments (entry fee) are only prepared in the data model: admin_create_tournament refuses them until payments exist.
-- Rollback: supabase/rollback/0047_tournament_details.down.sql

alter table public.tournaments
    add column if not exists platform         text not null default 'android_mobile',
    add column if not exists match_format     text not null default 'best_of_1',
    add column if not exists region           text not null default 'open',
    add column if not exists rules            text,
    add column if not exists entry_type       text not null default 'free',
    add column if not exists entry_fee_cents  int  not null default 0,
    add column if not exists currency         text not null default 'USD',
    add column if not exists prize_text       text,
    add column if not exists sponsor_name     text,
    add column if not exists sponsor_details  text;

alter table public.tournaments
    add constraint tournaments_platform_chk     check (platform in ('android_mobile', 'ios_mobile', 'desktop')),
    add constraint tournaments_match_format_chk check (match_format in ('best_of_1', 'best_of_3', 'best_of_5', 'best_of_7')),
    add constraint tournaments_region_chk       check (char_length(region) between 2 and 40),
    add constraint tournaments_rules_chk        check (rules is null or char_length(rules) <= 4000),
    add constraint tournaments_entry_chk        check ((entry_type = 'free' and entry_fee_cents = 0) or (entry_type = 'paid' and entry_fee_cents > 0)),
    add constraint tournaments_currency_chk     check (char_length(currency) = 3),
    add constraint tournaments_prize_chk        check (prize_text is null or char_length(prize_text) <= 200),
    add constraint tournaments_sponsor_name_chk check (sponsor_name is null or char_length(sponsor_name) <= 80),
    add constraint tournaments_sponsor_det_chk  check (sponsor_details is null or char_length(sponsor_details) <= 1000);

-- the app reads this view: new columns are appended at the END (same security as before)
create or replace view public.tournaments_overview as
 select t.id, t.game, t.name, t.description, t.format, t.status, t.starts_at, t.max_participants, t.created_at,
        (select count(*) from public.tournament_participants tp where tp.tournament_id = t.id)::integer as participant_count,
        exists (
            select 1 from public.tournament_participants tp
            left join public.sport_teams st on st.id = tp.team_id
            where tp.tournament_id = t.id and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
        ) as joined_by_me,
        t.platform, t.match_format, t.region, t.rules, t.entry_type, t.entry_fee_cents, t.currency,
        t.prize_text, t.sponsor_name, t.sponsor_details
   from public.tournaments t
  where t.status <> 'draft' or public.is_owner();
alter view public.tournaments_overview set (security_invoker = true);

-- ---------------------------------------------------------------- admin: create (free tournaments)
create or replace function public.admin_create_tournament(
    p_game text, p_name text, p_max int,
    p_description text default null, p_match_format text default 'best_of_1', p_region text default 'open',
    p_rules text default null, p_prize_text text default null,
    p_sponsor_name text default null, p_sponsor_details text default null,
    p_entry_type text default 'free'
) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_id uuid; v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if p_game not in ('efootball','fcmobile','pubg','freefire','sport') then raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(btrim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    if p_max is null or p_max < 1 or p_max > 1024 then raise exception 'invalid size' using errcode = 'P0001'; end if;
    if coalesce(p_entry_type, 'free') <> 'free' then raise exception 'paid tournaments are not available yet' using errcode = 'P0001'; end if;
    if p_match_format not in ('best_of_1','best_of_3','best_of_5','best_of_7') then raise exception 'invalid match format' using errcode = 'P0001'; end if;
    if char_length(v_region) not between 2 and 40 then raise exception 'invalid region' using errcode = 'P0001'; end if;
    if char_length(coalesce(p_rules, '')) > 4000 or char_length(coalesce(p_prize_text, '')) > 200
       or char_length(coalesce(p_sponsor_name, '')) > 80 or char_length(coalesce(p_sponsor_details, '')) > 1000 then
        raise exception 'text too long' using errcode = 'P0001';
    end if;

    insert into public.tournaments (game, name, description, status, max_participants, created_by,
                                    match_format, region, rules, prize_text, sponsor_name, sponsor_details)
    values (p_game, btrim(p_name), nullif(btrim(coalesce(p_description, '')), ''), 'open', p_max, (select auth.uid()),
            p_match_format, v_region, nullif(btrim(coalesce(p_rules, '')), ''), nullif(btrim(coalesce(p_prize_text, '')), ''),
            nullif(btrim(coalesce(p_sponsor_name, '')), ''), nullif(btrim(coalesce(p_sponsor_details, '')), ''))
    returning id into v_id;

    perform public.log_audit('create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max, 'match_format', p_match_format, 'region', v_region, 'entry', 'free'));
    return v_id;
end $$;
revoke all on function public.admin_create_tournament(text, text, int, text, text, text, text, text, text, text, text) from public, anon;
grant execute on function public.admin_create_tournament(text, text, int, text, text, text, text, text, text, text, text) to authenticated;

-- ---------------------------------------------------------------- admin: edit the details of an OPEN tournament
create or replace function public.admin_update_tournament(
    p_id uuid, p_name text, p_max int, p_description text, p_match_format text, p_region text,
    p_rules text, p_prize_text text, p_sponsor_name text, p_sponsor_details text
) returns void
language plpgsql security definer set search_path = '' as $$
declare v_status text; v_count int; v_region text := coalesce(nullif(btrim(p_region), ''), 'open');
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    select status into v_status from public.tournaments where id = p_id;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if v_status <> 'open' then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    if p_name is null or char_length(btrim(p_name)) not between 2 and 80 then raise exception 'invalid name' using errcode = 'P0001'; end if;
    select count(*) into v_count from public.tournament_participants where tournament_id = p_id;
    if p_max is null or p_max < 1 or p_max > 1024 or p_max < v_count then raise exception 'invalid size' using errcode = 'P0001'; end if;
    if p_match_format not in ('best_of_1','best_of_3','best_of_5','best_of_7') then raise exception 'invalid match format' using errcode = 'P0001'; end if;
    if char_length(v_region) not between 2 and 40 then raise exception 'invalid region' using errcode = 'P0001'; end if;
    if char_length(coalesce(p_rules, '')) > 4000 or char_length(coalesce(p_prize_text, '')) > 200
       or char_length(coalesce(p_sponsor_name, '')) > 80 or char_length(coalesce(p_sponsor_details, '')) > 1000 then
        raise exception 'text too long' using errcode = 'P0001';
    end if;

    update public.tournaments set
        name = btrim(p_name), max_participants = p_max,
        description = nullif(btrim(coalesce(p_description, '')), ''),
        match_format = p_match_format, region = v_region,
        rules = nullif(btrim(coalesce(p_rules, '')), ''),
        prize_text = nullif(btrim(coalesce(p_prize_text, '')), ''),
        sponsor_name = nullif(btrim(coalesce(p_sponsor_name, '')), ''),
        sponsor_details = nullif(btrim(coalesce(p_sponsor_details, '')), '')
    where id = p_id;
    perform public.log_audit('update_tournament', 'tournaments', p_id::text);
end $$;
revoke all on function public.admin_update_tournament(uuid, text, int, text, text, text, text, text, text, text) from public, anon;
grant execute on function public.admin_update_tournament(uuid, text, int, text, text, text, text, text, text, text) to authenticated;
