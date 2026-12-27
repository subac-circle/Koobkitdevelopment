drop function if exists public.live_duels(), public.duel_history(integer), public.duel_shot_add(uuid, text);
drop policy if exists duel_shots_insert on storage.objects;
drop function if exists public._duel_can_shoot(text);
drop table if exists public.duel_shots;
-- the "duel-shots" bucket must be emptied and removed from Storage > Buckets by hand
-- (_duel_start / _duel_json keep their new definitions: harmless)
