-- 1.24.0: country (ISO-2) + language (so/en/ar) on profiles; flag/code shown next to players in tournaments.
alter table public.profiles add column if not exists country text check (country is null or country ~ '^[A-Z]{2}$');
alter table public.profiles add column if not exists language text check (language is null or language in ('so','en','ar'));

create or replace function public.set_my_locale(p_country text, p_language text)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'not signed in'; end if;
  p_country := upper(nullif(btrim(coalesce(p_country,'')), ''));
  p_language := lower(nullif(btrim(coalesce(p_language,'')), ''));
  if p_country is not null and p_country !~ '^[A-Z]{2}$' then raise exception 'bad country'; end if;
  if p_language is not null and p_language not in ('so','en','ar') then raise exception 'bad language'; end if;
  update public.profiles set country = coalesce(p_country, country), language = coalesce(p_language, language) where id = auth.uid();
end $$;
revoke all on function public.set_my_locale(text, text) from public, anon;
grant execute on function public.set_my_locale(text, text) to authenticated;

create or replace function public.my_locale()
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('country', country, 'language', language) from public.profiles where id = auth.uid();
$$;
revoke all on function public.my_locale() from public, anon;
grant execute on function public.my_locale() to authenticated;

-- tournament_entries: same columns as before + country (appended last)
create or replace view public.tournament_entries as
 SELECT tp.id, tp.tournament_id, tp.user_id, tp.team_id, tp.joined_at,
    COALESCE(st.name, ga.in_game_name, NULLIF(pr.display_name, ''::text), 'Player'::text) AS name,
    COALESCE(ga.photo_url, pr.avatar_url) AS photo_url,
    pr.country AS country
   FROM ((((tournament_participants tp
     JOIN tournaments t ON ((t.id = tp.tournament_id)))
     LEFT JOIN sport_teams st ON ((st.id = tp.team_id)))
     LEFT JOIN profiles pr ON ((pr.id = tp.user_id)))
     LEFT JOIN game_accounts ga ON (((ga.user_id = tp.user_id) AND (ga.game = t.game))));
