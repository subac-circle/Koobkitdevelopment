-- 0083 Live reactions (❤️ 🔥 😮 👏), match comments (with moderation) and the details of one bracket match.

create table if not exists public.match_reactions (
  id bigint generated always as identity primary key,
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  emoji text not null check (emoji in (E'\u2764\uFE0F', E'\U0001F525', E'\U0001F62E', E'\U0001F44F')),
  created_at timestamptz not null default now()
);
create index if not exists match_reactions_match_idx on public.match_reactions (match_id, created_at desc);
create index if not exists match_reactions_user_idx on public.match_reactions (user_id, created_at desc);
alter table public.match_reactions enable row level security;

create table if not exists public.match_comments (
  id uuid primary key default gen_random_uuid(),
  match_id uuid not null references public.matches(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 200),
  hidden boolean not null default false,
  hidden_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists match_comments_match_idx on public.match_comments (match_id, created_at desc);
create index if not exists match_comments_user_idx on public.match_comments (user_id, created_at desc);
alter table public.match_comments enable row level security;
-- no policies: everything goes through the functions below

-- may the signed-in user see this match (and so react / comment on it)?
create or replace function public._can_see_match(p_match uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.matches m join public.tournaments t on t.id = m.tournament_id
     where m.id = p_match and t.deleted_at is null
       and (t.visibility = 'public' or (t.is_duel and coalesce(m.sharing, false))
            or public._is_player(m.id, (select auth.uid())) or public.can_run_tournament(t.id) or public.is_staff()));
$$;
revoke all on function public._can_see_match(uuid) from public, anon, authenticated;

create or replace function public.match_react(p_match uuid, p_emoji text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if p_emoji not in (E'\u2764\uFE0F', E'\U0001F525', E'\U0001F62E', E'\U0001F44F') then raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into m from public.matches where id = p_match;
  if not found or m.status <> 'live' then raise exception 'match not live' using errcode = 'P0001'; end if;
  if not public._can_see_match(p_match) then raise exception 'forbidden' using errcode = '42501'; end if;
  if (select count(*) from public.match_reactions where user_id = v_uid and created_at > now() - interval '10 seconds') >= 8
     or (select count(*) from public.match_reactions where user_id = v_uid and created_at > now() - interval '1 minute') >= 60 then
    raise exception 'too fast' using errcode = 'P0001'; end if;
  insert into public.match_reactions (match_id, user_id, emoji) values (p_match, v_uid, p_emoji);
end $$;
revoke all on function public.match_react(uuid, text) from public, anon;
grant execute on function public.match_react(uuid, text) to authenticated;

-- {total: {emoji: n}, recent: {emoji: n (last 10 s)}}
create or replace function public.match_reaction_counts(p_match uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
begin
  if (select auth.uid()) is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not public._can_see_match(p_match) then return jsonb_build_object('total', '{}'::jsonb, 'recent', '{}'::jsonb); end if;
  return jsonb_build_object(
    'total', coalesce((select jsonb_object_agg(emoji, n) from (select emoji, count(*) n from public.match_reactions where match_id = p_match group by emoji) a), '{}'::jsonb),
    'recent', coalesce((select jsonb_object_agg(emoji, n) from (select emoji, count(*) n from public.match_reactions where match_id = p_match and created_at > now() - interval '10 seconds' group by emoji) b), '{}'::jsonb));
end $$;
revoke all on function public.match_reaction_counts(uuid) from public, anon;
grant execute on function public.match_reaction_counts(uuid) to authenticated;

create or replace function public.match_comment_add(p_match uuid, p_body text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); m public.matches%rowtype; v_body text := btrim(coalesce(p_body, ''));
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if char_length(v_body) not between 1 and 200 then raise exception 'bad argument' using errcode = 'P0001'; end if;
  select * into m from public.matches where id = p_match;
  if not found or not (m.status = 'live' or (m.status = 'finished' and m.finished_at > now() - interval '24 hours')) then
    raise exception 'comments closed' using errcode = 'P0001'; end if;
  if not public._can_see_match(p_match) then raise exception 'forbidden' using errcode = '42501'; end if;
  if exists (select 1 from public.match_comments where user_id = v_uid and created_at > now() - interval '3 seconds')
     or (select count(*) from public.match_comments where user_id = v_uid and created_at > now() - interval '1 minute') >= 12 then
    raise exception 'too fast' using errcode = 'P0001'; end if;
  insert into public.match_comments (match_id, user_id, body) values (p_match, v_uid, v_body);
end $$;
revoke all on function public.match_comment_add(uuid, text) from public, anon;
grant execute on function public.match_comment_add(uuid, text) to authenticated;

create or replace function public.match_comments_list(p_match uuid, p_limit integer default 50) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_mod boolean;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not public._can_see_match(p_match) then return '[]'::jsonb; end if;
  v_mod := public._can_review(p_match);
  return coalesce((
    select jsonb_agg(x order by (x->>'created_at')) from (
      select jsonb_build_object('id', c.id, 'user_id', c.user_id, 'name', public._duel_name(c.user_id),
               'avatar_url', (select avatar_url from public.profiles where id = c.user_id),
               'body', c.body, 'created_at', c.created_at, 'mine', c.user_id = v_uid, 'can_hide', v_mod or c.user_id = v_uid) x
        from public.match_comments c
       where c.match_id = p_match and not c.hidden
       order by c.created_at desc limit least(greatest(coalesce(p_limit, 50), 1), 100)) t), '[]'::jsonb);
end $$;
revoke all on function public.match_comments_list(uuid, integer) from public, anon;
grant execute on function public.match_comments_list(uuid, integer) to authenticated;

create or replace function public.match_comment_hide(p_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); c public.match_comments%rowtype;
begin
  if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  select * into c from public.match_comments where id = p_id;
  if not found then raise exception 'comment not found' using errcode = 'P0002'; end if;
  if c.user_id <> v_uid and not public._can_review(c.match_id) then raise exception 'forbidden' using errcode = '42501'; end if;
  update public.match_comments set hidden = true, hidden_by = v_uid where id = p_id;
end $$;
revoke all on function public.match_comment_hide(uuid) from public, anon;
grant execute on function public.match_comment_hide(uuid) to authenticated;

-- the bracket pop-up of one match
create or replace function public.match_details(p_match uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare m public.matches%rowtype; t public.tournaments%rowtype;
begin
  select * into m from public.matches where id = p_match;
  if not found then return null; end if;
  select * into t from public.tournaments where id = m.tournament_id;
  if not (t.visibility = 'public' or public._can_see_match(p_match)) then return null; end if;
  return jsonb_build_object(
    'status', m.status, 'is_bye', coalesce(m.is_bye, false), 'sharing', coalesce(m.sharing, false),
    'scheduled_at', m.scheduled_at, 'started_at', m.started_at, 'finished_at', m.finished_at,
    'match_format', t.match_format, 'game', t.game, 'is_duel', t.is_duel,
    'referee', (select public._duel_name(m.referee_id) where m.referee_id is not null),
    'comments', (select count(*) from public.match_comments c where c.match_id = p_match and not c.hidden),
    'can_card', m.status = 'finished' and m.winner_participant_id is not null);
end $$;
revoke all on function public.match_details(uuid) from public, anon;
grant execute on function public.match_details(uuid) to authenticated;

-- old reactions are not kept
do $$
begin
  perform cron.schedule('reactions-cleanup', '17 3 * * *', $c$delete from public.match_reactions where created_at < now() - interval '2 days'$c$);
exception when others then
  raise notice 'pg_cron not available: %', sqlerrm;
end $$;
