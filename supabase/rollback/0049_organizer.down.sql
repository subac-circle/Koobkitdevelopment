-- gerony - rollback of 0049_organizer.sql
drop function if exists public.can_run_tournament(uuid);
drop function if exists public.organizer_cancel_tournament(uuid);
drop function if exists public.organizer_update_tournament(uuid, text, int, text, text, text, text, text, text, text, boolean);
drop function if exists public.organizer_create_tournament(text, text, int, text, text, text, text, text, text, text, boolean);
-- the view back to its 0047 shape (drops organizer_id / organizer_is_referee), then the column
drop view if exists public.tournaments_overview;
create view public.tournaments_overview as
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
grant select on public.tournaments_overview to authenticated;
alter table public.tournaments drop column if exists organizer_is_referee;
