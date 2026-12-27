-- DEMO tournaments for testing (safe to delete in the dashboard). Run in the SQL Editor.
-- Admin can also create tournaments in the app: Profile > Create tournament.
insert into public.tournaments (game, name, status, max_participants) values
 ('efootball', 'eFootball Championship', 'open', 10),
 ('fcmobile',  'FC Mobile Cup',          'open', 16),
 ('pubg',      'PUBG Mobile Cup',        'open', 32),
 ('freefire',  'Free Fire Cup',          'open', 12),
 ('sport',     'District Cup',           'open', 5);
