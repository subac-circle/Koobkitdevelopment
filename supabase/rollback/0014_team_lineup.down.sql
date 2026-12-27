drop function if exists public.save_team_lineup(uuid, text, jsonb);
alter table public.sport_players drop constraint if exists sport_players_pos_chk, drop column if exists pos_x, drop column if exists pos_y;
alter table public.sport_teams drop column if exists formation;
