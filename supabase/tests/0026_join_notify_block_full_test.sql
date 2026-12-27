-- 0026 test. Run AFTER applying 0026 on a DEV/branch DB (or paste the migration above it in one script).
-- Ends with RAISE EXCEPTION => nothing is committed. Success message starts with "TESTS PASSED".
do $$
declare
  u_owner uuid := gen_random_uuid(); u_ref uuid := gen_random_uuid(); u_p1 uuid := gen_random_uuid();
  u_p2 uuid := gen_random_uuid();    u_rnd uuid := gen_random_uuid();
  t_ef uuid; t_sp uuid; tp1 uuid; tp2 uuid; team uuid; n int;
begin
  alter table public.notifications disable trigger notifications_push;
  insert into auth.users (id, email) values (u_owner,'t_o@test.invalid'),(u_ref,'t_r@test.invalid'),
    (u_p1,'t_1@test.invalid'),(u_p2,'t_2@test.invalid'),(u_rnd,'t_x@test.invalid');
  update public.profiles set role='owner' where id = u_owner;
  update public.profiles set role='referee' where id = u_ref;
  insert into public.tournaments (game, name, status, max_participants) values ('efootball','ZZ T ef','open',2) returning id into t_ef;

  -- first player joins: owner gets the join notification (with participant id in ref); referee does not
  insert into public.tournament_participants (tournament_id, user_id) values (t_ef, u_p1) returning id into tp1;
  select count(*) into n from public.notifications where user_id = u_owner and kind='tournament_join_admin' and ref = tp1::text;
  assert n = 1, 'owner join notification';
  assert (select count(*) from public.notifications where user_id = u_ref and kind='tournament_join_admin') = 0, 'referee must not get join';
  assert (select count(*) from public.notifications where kind='tournament_full' and tournament_id = t_ef) = 0, 'not full yet';

  -- second player joins: tournament is full -> owner AND referee get tournament_full
  insert into public.tournament_participants (tournament_id, user_id) values (t_ef, u_p2) returning id into tp2;
  assert (select count(*) from public.notifications where kind='tournament_full' and tournament_id = t_ef and user_id in (u_owner,u_ref)) = 2, 'full -> owner+referee';

  -- block: random user cannot, referee/owner can
  perform set_config('request.jwt.claims', json_build_object('sub',u_rnd,'role','authenticated')::text, true);
  perform set_config('request.jwt.claim.sub', u_rnd::text, true);
  set local role authenticated;
  begin perform public.block_tournament_participant(tp2); raise exception 'random blocked';
  exception when sqlstate '42501' then null; end;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub',u_owner,'role','authenticated')::text, true);
  perform set_config('request.jwt.claim.sub', u_owner::text, true);
  set local role authenticated;
  perform public.block_tournament_participant(tp2);
  reset role;
  assert not exists (select 1 from public.tournament_participants where id = tp2), 'participant removed';
  assert exists (select 1 from public.tournament_blocks where tournament_id = t_ef and user_id = u_p2), 'block stored';
  assert (select count(*) from public.notifications where user_id = u_p2 and kind='tournament_blocked') = 1, 'blocked notification';

  -- blocked user cannot join again (sport path needs no game account): block the team owner of a sport tournament
  insert into public.tournaments (game, name, status, max_participants) values ('sport','ZZ T sp','open',2) returning id into t_sp;
  insert into public.sport_teams (owner_id, name, coach_name, coach_phone) values (u_p2,'ZZ Team','C','+252611000001') returning id into team;
  insert into public.tournament_blocks (tournament_id, user_id) values (t_sp, u_p2);
  perform set_config('request.jwt.claims', json_build_object('sub',u_p2,'role','authenticated')::text, true);
  perform set_config('request.jwt.claim.sub', u_p2::text, true);
  set local role authenticated;
  begin perform public.join_tournament(t_sp, team); raise exception 'blocked user joined';
  exception when sqlstate '42501' then null; end;
  reset role;

  raise exception 'TESTS PASSED (0026) - rolled back on purpose';
end $$;
