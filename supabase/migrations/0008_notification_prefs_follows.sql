-- Phase 3a: notification preferences, football follows, dedupe log, new notification kinds.
-- Additive. Rollback: supabase/rollback/0008_notification_prefs_follows.down.sql

-- 1) new kinds + a free-text reference (e.g. the football match key "uefa.champions:401915418")
alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind = any (array[
  'match_ready','match_scheduled','match_rescheduled','match_live','match_result','info',
  'match_reminder','tournament_reminder','tournament_started','tournament_finished',
  'tournament_joined','tournament_cancelled',
  'football_start','football_goal','football_result'
]));
alter table public.notifications add column if not exists ref text
  check (ref is null or char_length(ref) <= 80);

-- 2) per-user switches (no row = everything on)
create table if not exists public.notification_prefs (
  user_id uuid primary key references auth.users(id) on delete cascade,
  tournament_matches boolean not null default true,
  tournament_updates boolean not null default true,
  football_start     boolean not null default true,
  football_goals     boolean not null default true,
  football_results   boolean not null default true,
  updated_at timestamptz not null default now()
);
alter table public.notification_prefs enable row level security;
revoke all on public.notification_prefs from anon;
grant select, insert, update on public.notification_prefs to authenticated;
drop policy if exists prefs_select_own on public.notification_prefs;
drop policy if exists prefs_insert_own on public.notification_prefs;
drop policy if exists prefs_update_own on public.notification_prefs;
create policy prefs_select_own on public.notification_prefs for select to authenticated
  using (user_id = (select auth.uid()));
create policy prefs_insert_own on public.notification_prefs for insert to authenticated
  with check (user_id = (select auth.uid()));
create policy prefs_update_own on public.notification_prefs for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
drop trigger if exists notification_prefs_updated_at on public.notification_prefs;
create trigger notification_prefs_updated_at before update on public.notification_prefs
  for each row execute function public.set_updated_at();

-- 3) teams / leagues a user follows (football alerts go only to followers)
create table if not exists public.football_follows (
  user_id uuid not null references auth.users(id) on delete cascade,
  follow_type text not null check (follow_type in ('team','league')),
  ref_id text not null check (char_length(ref_id) between 1 and 40),
  name text not null check (char_length(name) between 1 and 80),
  logo text check (logo is null or char_length(logo) <= 300),
  created_at timestamptz not null default now(),
  primary key (user_id, follow_type, ref_id)
);
create index if not exists football_follows_ref_idx on public.football_follows (follow_type, ref_id);
alter table public.football_follows enable row level security;
revoke all on public.football_follows from anon;
grant select, insert, delete on public.football_follows to authenticated;
drop policy if exists follows_select_own on public.football_follows;
drop policy if exists follows_insert_own on public.football_follows;
drop policy if exists follows_delete_own on public.football_follows;
create policy follows_select_own on public.football_follows for select to authenticated
  using (user_id = (select auth.uid()));
create policy follows_insert_own on public.football_follows for insert to authenticated
  with check (user_id = (select auth.uid()));
create policy follows_delete_own on public.football_follows for delete to authenticated
  using (user_id = (select auth.uid()));

create or replace function public._football_follows_limit() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if (select count(*) from public.football_follows where user_id = new.user_id) >= 60 then
    raise exception 'follow limit reached (60)' using errcode = 'check_violation';
  end if;
  return new;
end $$;
revoke execute on function public._football_follows_limit() from public, anon, authenticated;
drop trigger if exists football_follows_limit on public.football_follows;
create trigger football_follows_limit before insert on public.football_follows
  for each row execute function public._football_follows_limit();

-- 4) "already sent" memory so a cron run never sends the same alert twice (server only)
create table if not exists public.football_alert_log (
  event_key text primary key check (char_length(event_key) <= 200),
  created_at timestamptz not null default now()
);
alter table public.football_alert_log enable row level security;
revoke all on public.football_alert_log from anon, authenticated;

-- 5) one gate for every producer: a notification the user switched off is simply not created
create or replace function public._notifications_prefs_gate() returns trigger
language plpgsql security definer set search_path = '' as $$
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
end $$;
revoke execute on function public._notifications_prefs_gate() from public, anon, authenticated;
drop trigger if exists notifications_prefs_gate on public.notifications;
create trigger notifications_prefs_gate before insert on public.notifications
  for each row execute function public._notifications_prefs_gate();
