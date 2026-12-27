create or replace view public.tournament_entries as
 SELECT tp.id, tp.tournament_id, tp.user_id, tp.team_id, tp.joined_at,
    COALESCE(st.name, ga.in_game_name, NULLIF(pr.display_name, ''::text), 'Player'::text) AS name,
    COALESCE(ga.photo_url, pr.avatar_url) AS photo_url
   FROM ((((tournament_participants tp
     JOIN tournaments t ON ((t.id = tp.tournament_id)))
     LEFT JOIN sport_teams st ON ((st.id = tp.team_id)))
     LEFT JOIN profiles pr ON ((pr.id = tp.user_id)))
     LEFT JOIN game_accounts ga ON (((ga.user_id = tp.user_id) AND (ga.game = t.game))));
drop function if exists public.my_locale();
drop function if exists public.set_my_locale(text, text);
alter table public.profiles drop column if exists language;
alter table public.profiles drop column if exists country;
