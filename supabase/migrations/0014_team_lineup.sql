-- 0014: team lineup (formation + draggable positions; bench = no position). Only the team owner (coach) can save.
alter table public.sport_teams
  add column formation text not null default '4-4-2'
  check (formation ~ '^[1-6](-[1-6]){2,3}$');

alter table public.sport_players
  add column pos_x real,
  add column pos_y real,
  add constraint sport_players_pos_chk check (
    (pos_x is null and pos_y is null)
    or (pos_x between 0 and 1 and pos_y between 0 and 1)
  );

create function public.save_team_lineup(p_team uuid, p_formation text, p_players jsonb) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := (select auth.uid()); n_pitch int; n_total int; n_ok int; n_distinct int;
begin
  if me is null then raise exception 'not authenticated' using errcode = '28000'; end if;
  if not exists (select 1 from public.sport_teams where id = p_team and owner_id = me) then
    raise exception 'not your team' using errcode = '42501';
  end if;
  if p_formation is null or p_formation !~ '^[1-6](-[1-6]){2,3}$' then
    raise exception 'invalid formation' using errcode = '22023';
  end if;
  if p_players is null or jsonb_typeof(p_players) <> 'array' or jsonb_array_length(p_players) > 40 then
    raise exception 'invalid lineup' using errcode = '22023';
  end if;

  select count(*), count(*) filter (where t.x is not null and t.y is not null),
         count(*) filter (where exists (select 1 from public.sport_players sp where sp.id = t.id and sp.team_id = p_team)),
         count(distinct t.id)
    into n_total, n_pitch, n_ok, n_distinct
    from jsonb_to_recordset(p_players) as t(id uuid, x real, y real);
  if n_ok <> n_total or n_distinct <> n_total then
    raise exception 'invalid lineup players' using errcode = '22023';
  end if;
  if n_pitch > 11 then raise exception 'too many starters' using errcode = '22023'; end if;
  if exists (select 1 from jsonb_to_recordset(p_players) as t(id uuid, x real, y real)
             where (t.x is null) <> (t.y is null) or t.x not between 0 and 1 or t.y not between 0 and 1) then
    raise exception 'invalid position' using errcode = '22023';
  end if;

  update public.sport_teams set formation = p_formation where id = p_team;
  update public.sport_players sp set pos_x = t.x, pos_y = t.y
    from jsonb_to_recordset(p_players) as t(id uuid, x real, y real)
    where sp.id = t.id and sp.team_id = p_team;
end $$;
revoke execute on function public.save_team_lineup(uuid, text, jsonb) from public, anon;
grant execute on function public.save_team_lineup(uuid, text, jsonb) to authenticated;
