# livekit-token (Edge Function)

Deployed to project `urbojghiysfhaeekjkrg` (verify_jwt = true).
Input: `{ "matchId": "<uuid>" }`  ->  Output: `{ url, token, role, room }`.

Rules (checked on the server, as the caller, so RLS applies):
- match must be `live` (409 otherwise)
- role `player`  = plays in the match      -> may publish screen share + microphone (the game sound travels on it) and may subscribe (v12; the app only listens to the referee)
- role `referee` = assigned referee/admin  -> subscribe + microphone
- role `viewer`  = anyone else signed in   -> subscribe only
- token lifetime 2 hours; room name `match-<matchId>`

Secrets (Dashboard > Edge Functions > Secrets):
  LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET
They never go in the app or in this repository.

Get the source: `supabase functions download livekit-token`.
