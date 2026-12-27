-- 1.19.1: the screenshots of a FINISHED match are visible to everyone who can see the match (public tournaments).
grant execute on function public._can_see_match(uuid) to authenticated;

create or replace function public._evidence_visible(p_match uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select public._can_review(p_match) or public._is_player(p_match, (select auth.uid()))
      or exists (select 1 from public.matches m where m.id = p_match and m.status = 'finished' and public._can_see_match(m.id));
$$;
revoke all on function public._evidence_visible(uuid) from public, anon;
grant execute on function public._evidence_visible(uuid) to authenticated;

create or replace function public.match_evidence_list(p_match uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
begin
  if (select auth.uid()) is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not public._evidence_visible(p_match) then return '[]'::jsonb; end if;
  return public.tournament_evidence((select tournament_id from public.matches where id = p_match), p_match);
end $$;
revoke all on function public.match_evidence_list(uuid) from public, anon;
grant execute on function public.match_evidence_list(uuid) to authenticated;

-- all screenshots of a tournament (or only one match), oldest round first
create or replace function public.tournament_evidence(p_tournament uuid, p_match uuid default null) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
begin
  if (select auth.uid()) is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  return coalesce((select jsonb_agg(jsonb_build_object(
      'id', e.id, 'match_id', e.match_id, 'round', m.round, 'path', e.path, 'kind', e.kind, 'subject_name', e.subject_name,
      'reported_home', e.reported_home, 'reported_away', e.reported_away, 'created_at', e.created_at,
      'home_name', (select x.name from public.tournament_entries x where x.id = m.home_participant_id),
      'away_name', (select x.name from public.tournament_entries x where x.id = m.away_participant_id))
      order by m.round, m.match_index, e.created_at)
    from public.match_evidence e join public.matches m on m.id = e.match_id
   where m.tournament_id = p_tournament and (p_match is null or m.id = p_match) and public._evidence_visible(m.id)), '[]'::jsonb);
end $$;
revoke all on function public.tournament_evidence(uuid, uuid) from public, anon;
grant execute on function public.tournament_evidence(uuid, uuid) to authenticated;

drop policy if exists match_evidence_select on storage.objects;
create policy match_evidence_select on storage.objects for select to authenticated
  using (bucket_id = 'match-evidence' and public._evidence_visible(((storage.foldername(name))[1])::uuid));

-- watch time in the details page
do $$
declare o text; d text;
begin
  o := pg_get_functiondef('public.tournament_result_details(uuid)'::regprocedure);
  d := replace(o, '''viewers'', c.viewers_total,', '''viewers'', c.viewers_total, ''watch_minutes'', c.watch_minutes,');
  if d = o then raise exception 'no change'; end if;
  execute d;
end $$;
