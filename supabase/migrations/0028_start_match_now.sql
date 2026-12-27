-- gerony - 0028_start_match_now.sql  (phase 5t)
-- Owner/referee starts a READY or SCHEDULED match RIGHT NOW (LIVE) without scheduling a time and a referee first.
-- The referee becomes the caller (if none), and the normal match-live notification goes to both players.
-- Needed because a tournament whose bracket was generated the old way ends with matches in status 'ready'
-- and start_match() only accepts 'scheduled'.
-- Rollback: supabase/rollback/0028_start_match_now.down.sql

create or replace function public.start_match_now(p_match uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare m public.matches%rowtype;
begin
    if not public.is_staff() then raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status not in ('ready', 'scheduled') then
        raise exception 'match not ready' using errcode = 'P0001'; end if;
    if m.is_bye or m.home_participant_id is null or m.away_participant_id is null then
        raise exception 'both players required' using errcode = 'P0001'; end if;

    update public.matches
       set status = 'live', started_at = now(),
           scheduled_at = coalesce(scheduled_at, now()),
           referee_id = coalesce(referee_id, (select auth.uid()))
     where id = p_match;
    perform public.log_audit('start_match_now', 'matches', p_match::text);
end $$;
revoke all on function public.start_match_now(uuid) from public, anon;
grant execute on function public.start_match_now(uuid) to authenticated;
