-- 0067_livekit_usage_per_participant (Koobkit 1.0.4)
-- BUG: the usage estimate counted EVERY token request as a separate full session (issue time -> end of match).
-- A player / referee / viewer whose app asks for a fresh token again (reconnect, retry) was counted 2-6 times
-- (one real 20-minute match with 4 people showed 159 min instead of ~65).
-- FIX: count each PARTICIPANT once per match: from his FIRST token until the match finished (max 120 min).
-- Still an estimate (an upper bound: it assumes everybody stayed connected until the end); LiveKit's dashboard is the official number.
create or replace function public._lk_usage(p_source text) returns table(minutes numeric, gb numeric)
language sql stable security definer set search_path = '' as $$
  select coalesce(sum(x.mins), 0), coalesce(sum(x.mins) filter (where x.role = 'viewer'), 0) * 0.011 / 1.0
    from (
      select u.role,
             least(120, greatest(0, extract(epoch from (coalesce(max(m.finished_at), now()) - min(u.issued_at))) / 60)) as mins
        from public.livekit_usage u join public.matches m on m.id = u.match_id
       where u.source = p_source and u.issued_at >= date_trunc('month', now())
       group by u.match_id, u.user_id, u.role
    ) x;
$$;

create or replace function public._lk_usage_own(p_owner uuid) returns table(minutes numeric, gb numeric)
language sql stable security definer set search_path = '' as $$
  select coalesce(sum(x.mins), 0), coalesce(sum(x.mins) filter (where x.role = 'viewer'), 0) * 0.011
    from public.user_livekit l
    cross join lateral public._lk_period(l.period_start) pr
    cross join lateral (
      select u.role,
             least(120, greatest(0, extract(epoch from (coalesce(max(m.finished_at), now()) - min(u.issued_at))) / 60)) as mins
        from public.livekit_usage u
        join public.matches m on m.id = u.match_id
        join public.tournaments t on t.id = m.tournament_id
       where u.source = 'own' and t.created_by = l.user_id and u.issued_at >= pr.p_start
       group by u.match_id, u.user_id, u.role) x
   where l.user_id = p_owner;
$$;
