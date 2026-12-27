-- gerony - rollback of 0047_tournament_details.sql
drop function if exists public.admin_update_tournament(uuid, text, int, text, text, text, text, text, text, text);
drop function if exists public.admin_create_tournament(text, text, int, text, text, text, text, text, text, text, text);
-- the view back to its 0046 shape
create or replace view public.tournaments_overview as
 select t.id, t.game, t.name, t.description, t.format, t.status, t.starts_at, t.max_participants, t.created_at,
        (select count(*) from public.tournament_participants tp where tp.tournament_id = t.id)::integer as participant_count,
        exists (
            select 1 from public.tournament_participants tp
            left join public.sport_teams st on st.id = tp.team_id
            where tp.tournament_id = t.id and (tp.user_id = (select auth.uid()) or st.owner_id = (select auth.uid()))
        ) as joined_by_me
   from public.tournaments t
  where t.status <> 'draft' or public.is_owner();
alter view public.tournaments_overview set (security_invoker = true);
alter table public.tournaments
    drop constraint if exists tournaments_platform_chk, drop constraint if exists tournaments_match_format_chk,
    drop constraint if exists tournaments_region_chk, drop constraint if exists tournaments_rules_chk,
    drop constraint if exists tournaments_entry_chk, drop constraint if exists tournaments_currency_chk,
    drop constraint if exists tournaments_prize_chk, drop constraint if exists tournaments_sponsor_name_chk,
    drop constraint if exists tournaments_sponsor_det_chk;
alter table public.tournaments
    drop column if exists platform, drop column if exists match_format, drop column if exists region, drop column if exists rules,
    drop column if exists entry_type, drop column if exists entry_fee_cents, drop column if exists currency,
    drop column if exists prize_text, drop column if exists sponsor_name, drop column if exists sponsor_details;
