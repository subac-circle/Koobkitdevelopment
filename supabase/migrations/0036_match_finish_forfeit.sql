-- 0036: finish a LIVE match by the goals the referee wrote, and forfeit (remove a player)
--  * finish_match_by_goals(p_match): the player with MORE goals wins, the written score is the result.
--    A tie raises 'tie' (the referee picks the winner by hand, e.g. after penalties).
--  * forfeit_match(p_match, p_loser): the other player wins. The goals already written count; if the
--    winner is not ahead, his score is set to the loser's goals + 1 so the result is consistent.
-- Both only for staff (referee / owner), only while the match is live, and both end through
-- publish_result(), so the bracket advances exactly as for a normal result.

create or replace function public.finish_match_by_goals(p_match uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare m public.matches%rowtype; h int; a int; w uuid;
begin
    if (select auth.uid()) is null or not public.is_staff() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    h := coalesce(m.home_score, 0);
    a := coalesce(m.away_score, 0);
    if h = a then raise exception 'tie' using errcode = 'P0001'; end if;
    w := case when h > a then m.home_participant_id else m.away_participant_id end;
    perform public.publish_result(p_match, w, h, a);
    perform public.log_audit('finish_match_by_goals', 'matches', p_match::text,
        jsonb_build_object('winner', w, 'home', h, 'away', a));
end $$;

create or replace function public.forfeit_match(p_match uuid, p_loser uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare m public.matches%rowtype; h int; a int; w uuid;
begin
    if (select auth.uid()) is null or not public.is_staff() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    select * into m from public.matches where id = p_match for update;
    if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
    if m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
    if p_loser is distinct from m.home_participant_id and p_loser is distinct from m.away_participant_id then
        raise exception 'loser must be a participant' using errcode = 'P0001'; end if;
    h := coalesce(m.home_score, 0);
    a := coalesce(m.away_score, 0);
    if p_loser = m.home_participant_id then
        w := m.away_participant_id;
        if a <= h then a := h + 1; end if;
    else
        w := m.home_participant_id;
        if h <= a then h := a + 1; end if;
    end if;
    perform public.publish_result(p_match, w, h, a);
    perform public.log_audit('forfeit_match', 'matches', p_match::text,
        jsonb_build_object('loser', p_loser, 'winner', w, 'home', h, 'away', a));
end $$;

revoke all on function public.finish_match_by_goals(uuid) from public, anon;
revoke all on function public.forfeit_match(uuid, uuid) from public, anon;
grant execute on function public.finish_match_by_goals(uuid) to authenticated;
grant execute on function public.forfeit_match(uuid, uuid) to authenticated;
