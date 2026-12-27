# live-scores (Edge Function)

Deployed to project `urbojghiysfhaeekjkrg` (verify_jwt = true).
Fetches live football scores from a free public source (ESPN scoreboard JSON), normalizes them
and returns `{ updatedAt, leagues, matches, errors }`. Nothing is stored in the database.
Matches: 1 day back to 1 day ahead. Cached ~40 s per league/day inside the function.

Get the source:  `supabase functions download live-scores`  (or Dashboard > Edge Functions).
The source is unofficial: if it changes, update only this function; the app keeps working.
