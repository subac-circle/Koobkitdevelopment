-- restore the is_staff() versions from migrations <= 0048, then:
drop function if exists public.organizer_start_tournament(uuid);
drop function if exists public._can_run_match(uuid);
