-- egerony - 0004_games_accounts_media.sql (ALREADY APPLIED to project urbojghiysfhaeekjkrg)
-- Live Sports now comes from an external free source (Edge Function), not from our database.
drop view if exists public.league_top_scorers;
drop view if exists public.league_standings;
drop view if exists public.league_fixtures_view;
drop table if exists public.league_events;
drop table if exists public.league_fixtures;
drop table if exists public.league_teams;
drop table if exists public.leagues;

-- Free Fire joins the game list.
alter table public.tournaments drop constraint if exists tournaments_game_check;
alter table public.tournaments add constraint tournaments_game_check
    check (game in ('efootball','fcmobile','pubg','freefire','sport'));

-- Per-game player accounts.
create table public.game_accounts (
    id           uuid primary key default gen_random_uuid(),
    user_id      uuid not null references auth.users (id) on delete cascade,
    game         text not null check (game in ('efootball','fcmobile','pubg','freefire')),
    in_game_name text not null check (char_length(in_game_name) between 2 and 40),
    phone        text check (phone is null or char_length(phone) between 5 and 20),
    photo_url    text,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    unique (user_id, game)
);
create trigger game_accounts_set_updated_at
    before update on public.game_accounts
    for each row execute function public.set_updated_at();
alter table public.game_accounts enable row level security;
create policy "game_accounts_select" on public.game_accounts for select to authenticated
    using (user_id = (select auth.uid()) or public.is_staff());
revoke all on public.game_accounts from anon, authenticated;
grant select on public.game_accounts to authenticated;

create or replace function public.save_game_account(
    p_game text, p_name text, p_phone text default null, p_photo_url text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'not authenticated' using errcode = '28000'; end if;
    if p_game not in ('efootball','fcmobile','pubg','freefire') then
        raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(trim(p_name)) not between 2 and 40 then
        raise exception 'invalid name' using errcode = 'P0001'; end if;
    insert into public.game_accounts (user_id, game, in_game_name, phone, photo_url)
    values (v_uid, p_game, trim(p_name), nullif(trim(coalesce(p_phone, '')), ''), p_photo_url)
    on conflict (user_id, game) do update
        set in_game_name = excluded.in_game_name,
            phone        = excluded.phone,
            photo_url    = coalesce(excluded.photo_url, public.game_accounts.photo_url);
end; $$;
revoke all on function public.save_game_account(text, text, text, text) from public, anon;
grant execute on function public.save_game_account(text, text, text, text) to authenticated;

create or replace view public.tournament_entries as
select tp.id, tp.tournament_id, tp.user_id, tp.team_id, tp.joined_at,
       coalesce(st.name, ga.in_game_name, nullif(pr.display_name, ''), 'Player') as name,
       coalesce(ga.photo_url, pr.avatar_url) as photo_url
from public.tournament_participants tp
join public.tournaments t on t.id = tp.tournament_id
left join public.sport_teams st on st.id = tp.team_id
left join public.profiles pr on pr.id = tp.user_id
left join public.game_accounts ga on ga.user_id = tp.user_id and ga.game = t.game;

-- join_tournament: digital games now require a game account (full body in the live database;
-- identical to 0002 plus the "game account required" check before the user insert).

create or replace function public.create_tournament(p_game text, p_name text, p_max int)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_id uuid;
begin
    if not public.is_owner() then raise exception 'forbidden' using errcode = '42501'; end if;
    if p_game not in ('efootball','fcmobile','pubg','freefire','sport') then
        raise exception 'invalid game' using errcode = 'P0001'; end if;
    if p_name is null or char_length(trim(p_name)) not between 2 and 80 then
        raise exception 'invalid name' using errcode = 'P0001'; end if;
    if p_max is null or p_max < 2 or p_max > 1024 then
        raise exception 'invalid size' using errcode = 'P0001'; end if;
    insert into public.tournaments (game, name, status, max_participants, created_by)
    values (p_game, trim(p_name), 'open', p_max, (select auth.uid())) returning id into v_id;
    perform public.log_audit('create_tournament', 'tournaments', v_id::text,
        jsonb_build_object('game', p_game, 'max', p_max));
    return v_id;
end; $$;
revoke all on function public.create_tournament(text, text, int) from public, anon;
grant execute on function public.create_tournament(text, text, int) to authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('user-media', 'user-media', true, 2097152, array['image/jpeg','image/png','image/webp'])
on conflict (id) do nothing;
create policy "user_media_select_own" on storage.objects for select to authenticated
    using (bucket_id = 'user-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "user_media_insert_own" on storage.objects for insert to authenticated
    with check (bucket_id = 'user-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "user_media_update_own" on storage.objects for update to authenticated
    using (bucket_id = 'user-media' and (storage.foldername(name))[1] = (select auth.uid())::text)
    with check (bucket_id = 'user-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "user_media_delete_own" on storage.objects for delete to authenticated
    using (bucket_id = 'user-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
