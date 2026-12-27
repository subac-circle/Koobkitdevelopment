-- KoobKit ID: every account has a unique 10-digit number 890xxxxxxx (owner = 8901111111).
-- Used to find a person (chat, referee, later KC coin transfer). Users cannot change it (no UPDATE grant on the column).
alter table public.profiles add column if not exists koob_id text;

create or replace function app_private.gen_koob_id() returns text
language plpgsql volatile set search_path = '' as $$
declare v text; i int := 0;
begin
  loop
    v := '890' || lpad((floor(random() * 10000000))::int::text, 7, '0');
    exit when v <> '8901111111' and not exists (select 1 from public.profiles where koob_id = v);
    i := i + 1; if i > 200 then raise exception 'koob id space exhausted'; end if;
  end loop;
  return v;
end $$;

-- the single owner gets the reserved number first, everybody else a random one
update public.profiles set koob_id = '8901111111'
 where role = 'owner' and koob_id is null
   and id = (select id from public.profiles where role = 'owner' order by created_at limit 1)
   and not exists (select 1 from public.profiles where koob_id = '8901111111');
update public.profiles set koob_id = app_private.gen_koob_id() where koob_id is null;

alter table public.profiles alter column koob_id set not null;
alter table public.profiles add constraint profiles_koob_id_format check (koob_id ~ '^890[0-9]{7}$');
create unique index if not exists profiles_koob_id_key on public.profiles (koob_id);

create or replace function app_private.profiles_set_koob_id() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.koob_id is null then new.koob_id := app_private.gen_koob_id(); end if;
  return new;
end $$;
drop trigger if exists profiles_koob_id on public.profiles;
create trigger profiles_koob_id before insert on public.profiles
  for each row execute function app_private.profiles_set_koob_id();

-- Exact lookup by KoobKit ID or @username. Rows: kind 'exact' (0 or 1) then 'suggestion' (up to 5 nearest, only when no exact).
create or replace function public.find_account(p_query text)
returns table(kind text, user_id uuid, username text, display_name text, avatar_url text, koob_id text)
language plpgsql stable security definer set search_path = '' as $$
declare q text := lower(btrim(coalesce(p_query, ''))); n numeric; hit uuid;
begin
  if (select auth.uid()) is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  q := regexp_replace(q, '^@', '');
  if q = '' then return; end if;
  select p.id into hit from public.profiles p
   where p.banned_at is null and (p.koob_id = q or p.username = q) limit 1;
  if hit is not null then
    return query select 'exact'::text, p.id, p.username, p.display_name, p.avatar_url, p.koob_id
      from public.profiles p where p.id = hit;
    return;
  end if;
  if q ~ '^[0-9]{1,10}$' then
    n := q::numeric;
    return query select 'suggestion'::text, p.id, p.username, p.display_name, p.avatar_url, p.koob_id
      from public.profiles p where p.banned_at is null and p.id <> (select auth.uid())
     order by abs(p.koob_id::numeric - n), p.koob_id limit 5;
  else
    return query select 'suggestion'::text, p.id, p.username, p.display_name, p.avatar_url, p.koob_id
      from public.profiles p where p.banned_at is null and p.id <> (select auth.uid())
     order by (case when starts_with(p.username, left(q, 3)) then 0
                    when position(q in p.username) > 0 or position(p.username in q) > 0 then 1
                    when starts_with(p.username, left(q, 1)) then 2 else 3 end),
              abs(char_length(p.username) - char_length(q)), p.username limit 5;
  end if;
end $$;
revoke all on function public.find_account(text) from public, anon;
grant execute on function public.find_account(text) to authenticated;

-- chat search by ID too (exact 890xxxxxxx) besides username prefix
create or replace function public.chat_find_users(p_query text)
returns table(user_id uuid, username text, display_name text, avatar_url text)
language sql stable security definer set search_path = '' as $$
    select p.id, p.username, p.display_name, p.avatar_url
      from public.profiles p
     where (select auth.uid()) is not null
       and char_length(btrim(coalesce(p_query, ''))) >= 2
       and p.id <> (select auth.uid())
       and p.banned_at is null
       and (starts_with(p.username, lower(btrim(p_query))) or p.koob_id = btrim(p_query))
     order by p.username
     limit 10;
$$;

-- referee: accept the KoobKit ID first
create or replace function public.organizer_add_moderator(p_tournament uuid, p_query text)
returns text language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); t public.tournaments%rowtype;
    q text := lower(btrim(coalesce(p_query, ''))); n int; v_user uuid; v_name text;
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    select * into t from public.tournaments where id = p_tournament;
    if not found then raise exception 'tournament not found' using errcode = 'P0002'; end if;
    if t.created_by is distinct from v_uid and not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501'; end if;
    if t.status not in ('open', 'ongoing') then raise exception 'tournament not open' using errcode = 'P0001'; end if;
    q := regexp_replace(q, '^@', '');
    if char_length(q) < 2 then raise exception 'user not found' using errcode = 'P0001'; end if;

    select id, coalesce(nullif(display_name, ''), username) into v_user, v_name
      from public.profiles where koob_id = q and banned_at is null;
    if v_user is null then
      select id, coalesce(nullif(display_name, ''), username) into v_user, v_name
        from public.profiles where lower(username) = q;
    end if;
    if v_user is null then
        select count(*) into n from public.profiles where lower(email) = q;
        if n = 1 then
            select id, display_name into v_user, v_name from public.profiles where lower(email) = q;
        else
            select count(*) into n from public.profiles where lower(display_name) = q;
            if n = 0 then raise exception 'user not found' using errcode = 'P0001'; end if;
            if n > 1 then raise exception 'several users match' using errcode = 'P0001'; end if;
            select id, display_name into v_user, v_name from public.profiles where lower(display_name) = q;
        end if;
    end if;
    if v_user = t.created_by then raise exception 'cannot add yourself' using errcode = 'P0001'; end if;
    if (select count(*) from public.tournament_moderators where tournament_id = p_tournament) >= 5
       and not exists (select 1 from public.tournament_moderators where tournament_id = p_tournament and user_id = v_user) then
        raise exception 'too many moderators' using errcode = 'P0001'; end if;
    insert into public.tournament_moderators (tournament_id, user_id, added_by)
    values (p_tournament, v_user, v_uid) on conflict do nothing;
    perform public.log_audit('organizer_add_moderator', 'tournaments', p_tournament::text,
        jsonb_build_object('user', v_user));
    return coalesce(v_name, '?');
end $$;
