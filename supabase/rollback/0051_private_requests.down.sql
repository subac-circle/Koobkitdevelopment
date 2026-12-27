-- Z2 rollback (join requests / invites are dropped). Run in the SQL editor.
create or replace view public.tournaments_overview as
 SELECT id, game, name, description, format, status, starts_at, max_participants, created_at,
    (( SELECT count(*) FROM tournament_participants tp WHERE tp.tournament_id = t.id))::integer AS participant_count,
    (EXISTS ( SELECT 1 FROM tournament_participants tp LEFT JOIN sport_teams st ON st.id = tp.team_id
              WHERE tp.tournament_id = t.id AND (tp.user_id = (SELECT auth.uid()) OR st.owner_id = (SELECT auth.uid())))) AS joined_by_me,
    platform, match_format, region, rules, entry_type, entry_fee_cents, currency, prize_text,
    sponsor_name, sponsor_details, created_by AS organizer_id, organizer_is_referee
   FROM tournaments t WHERE (status <> 'draft' OR is_owner());
-- NOTE: Postgres cannot drop view columns with CREATE OR REPLACE; if that fails: drop view ...; then re-create + re-grant select to authenticated.
drop policy if exists tournaments_select on public.tournaments;
create policy tournaments_select on public.tournaments for select using ((status <> 'draft') or is_owner());
drop function if exists public.organizer_join_requests(uuid), public.respond_join_request(uuid, boolean),
  public.cancel_join_request(uuid), public.organizer_set_visibility(uuid, text), public.get_invite_code(uuid),
  public.preview_invite(text), public.join_by_code(text, uuid), public.hide_tournament_for_me(uuid),
  public.organizer_delete_tournament(uuid), public._new_invite_code();
drop table if exists public.tournament_join_requests, public.tournament_hidden, public.tournament_invites;
-- also restore join_tournament (migrations <= 0050) and organizer_create_tournament (0049) definitions.
