-- 0037: "Notify me" for a match (goal + full-time notifications)
--  * match_follows: which matches a person asked to be notified about (own rows only, max 30)
--  * follow_match(p_match, p_on): follow / unfollow (a finished or cancelled match cannot be followed)
--  * trigger on matches: every goal that goes UP in a live match notifies the followers
--    (a -1 correction does not); when the match finishes the followers (who are not players) get the
--    result, and the follows of that match are removed
--  * new notifications.kind 'match_goal' (counts as "tournament matches" in the person's notification settings)

create table if not exists public.match_follows (
  user_id    uuid not null default auth.uid() references auth.users (id) on delete cascade,
  match_id   uuid not null references public.matches (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, match_id)
);
create index if not exists match_follows_match_idx on public.match_follows (match_id);

alter table public.match_follows enable row level security;
revoke all on public.match_follows from anon, authenticated;
grant select on public.match_follows to authenticated;
create policy match_follows_select_own on public.match_follows
  for select to authenticated using (user_id = (select auth.uid()));
-- no insert/update/delete policy: rows are written only by follow_match() and the trigger

alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
  'chat_message','tournament_join_admin','tournament_full','tournament_blocked','match_goal'
]::text[]));

create or replace function public._notifications_prefs_gate()
returns trigger
language plpgsql
security definer
set search_path to ''
as $function$
declare p public.notification_prefs; allowed boolean := true;
begin
  select * into p from public.notification_prefs where user_id = new.user_id;
  if found then
    allowed := case
      when new.kind in ('match_ready','match_scheduled','match_rescheduled','match_live',
                        'match_result','match_reminder','match_goal') then p.tournament_matches
      when new.kind in ('tournament_reminder','tournament_started','tournament_finished',
                        'tournament_joined','tournament_cancelled') then p.tournament_updates
      when new.kind = 'football_start' then p.football_start
      when new.kind = 'football_goal' then p.football_goals
      when new.kind = 'football_result' then p.football_results
      else true end;
  end if;
  if not allowed then return null; end if;
  return new;
exception when others then
  return new;
end $function$;

create or replace function public.follow_match(p_match uuid, p_on boolean default true)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare me uuid := (select auth.uid()); st text;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not p_on then
    delete from public.match_follows where user_id = me and match_id = p_match;
    return;
  end if;
  select status into st from public.matches where id = p_match;
  if not found then raise exception 'match not found' using errcode = 'P0002'; end if;
  if st not in ('ready', 'scheduled', 'live') then
    raise exception 'match not followable' using errcode = 'P0001'; end if;
  if (select count(*) from public.match_follows where user_id = me) >= 30
     and not exists (select 1 from public.match_follows where user_id = me and match_id = p_match) then
    raise exception 'follow limit reached (30)' using errcode = 'P0001'; end if;
  insert into public.match_follows (user_id, match_id) values (me, p_match) on conflict do nothing;
end $$;
revoke all on function public.follow_match(uuid, boolean) from public, anon;
grant execute on function public.follow_match(uuid, boolean) to authenticated;

create or replace function public._notify_match_goal()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  t_name text; home_n text; away_n text; scorer text; r record; hs int; aw int; txt text;
begin
  if new.is_bye then return new; end if;

  -- a goal went up in a live match
  if new.status = 'live' and old.status = 'live'
     and (coalesce(new.home_score, 0) > coalesce(old.home_score, 0)
          or coalesce(new.away_score, 0) > coalesce(old.away_score, 0))
     and exists (select 1 from public.match_follows f where f.match_id = new.id) then
    select name into t_name from public.tournaments where id = new.tournament_id;
    select name into home_n from public.tournament_entries where id = new.home_participant_id;
    select name into away_n from public.tournament_entries where id = new.away_participant_id;
    hs := coalesce(new.home_score, 0);
    aw := coalesce(new.away_score, 0);
    scorer := case when hs > coalesce(old.home_score, 0) then home_n else away_n end;
    for r in select f.user_id from public.match_follows f where f.match_id = new.id loop
      insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
      values (r.user_id, 'match_goal', 'LIVE',
              chr(9917) || ' GOAL! ' || coalesce(scorer, '?'),
              coalesce(home_n, '?') || ' ' || hs || ' - ' || aw || ' ' || coalesce(away_n, '?')
                || coalesce(' (' || t_name || ')', ''),
              new.id, new.tournament_id);
    end loop;
  end if;

  -- the match ended: followers (who are not players) get the result; follows are cleaned up
  if new.status in ('finished', 'cancelled') and old.status is distinct from new.status then
    if new.status = 'finished' then
      select name into t_name from public.tournaments where id = new.tournament_id;
      select name into home_n from public.tournament_entries where id = new.home_participant_id;
      select name into away_n from public.tournament_entries where id = new.away_participant_id;
      txt := coalesce(home_n, '?') || ' ' || coalesce(new.home_score::text, '-') || ' - '
             || coalesce(new.away_score::text, '-') || ' ' || coalesce(away_n, '?');
      for r in select f.user_id from public.match_follows f
                where f.match_id = new.id
                  and f.user_id not in (select u.user_id from public._match_users(new.id) u) loop
        insert into public.notifications (user_id, kind, sender, title, body, match_id, tournament_id)
        values (r.user_id, 'match_result', 'LIVE', chr(127937) || ' Ciyaarta waa dhammaatay', txt
                  || coalesce(' (' || t_name || ')', ''), new.id, new.tournament_id);
      end loop;
    end if;
    delete from public.match_follows where match_id = new.id;
  end if;
  return new;
exception when others then
  return new; -- a notification problem must never block the referee's score or result
end $$;

create trigger matches_notify_goal
  after update of home_score, away_score, status on public.matches
  for each row execute function public._notify_match_goal();
