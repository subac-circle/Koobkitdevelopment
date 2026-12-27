-- rollback of 0037
drop trigger if exists matches_notify_goal on public.matches;
drop function if exists public._notify_match_goal();
drop function if exists public.follow_match(uuid, boolean);
drop table if exists public.match_follows;

delete from public.notifications where kind = 'match_goal';
alter table public.notifications drop constraint notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info','match_reminder',
  'tournament_reminder','tournament_started','tournament_finished','tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result','team_added','account_banned','account_unbanned',
  'chat_message','tournament_join_admin','tournament_full','tournament_blocked'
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
                        'match_result','match_reminder') then p.tournament_matches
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
