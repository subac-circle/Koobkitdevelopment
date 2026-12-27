// livekit-token: issues a short-lived LiveKit access token for ONE live match.
// The LiveKit API secret exists only here (Edge Function secrets / Supabase Vault) - never in the app.
//
// Default secrets (Koobkit's own LiveKit project), Supabase > Edge Functions > Secrets:
//   LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET
//
// Roles (decided on the server, not by the app):
//   player  = plays in this match  -> may publish screen share; its game sound travels on the
//             microphone track (Android mixes it there), so "microphone" is allowed; may subscribe
//             (the app only listens to the referee's microphone)
//   referee = assigned referee, admin, or the organizer-referee of this tournament -> may subscribe and publish microphone
//   viewer  = anyone else signed in -> subscribe only
//
// v12 (phase 5z4): player canSubscribe = true and may publish "microphone" (game sound).
// v13 (Z1b): the organizer who made himself referee (can_run_tournament) gets the referee role.
// v14 (Z2): a private tournament's LIVE needs access to the tournament (invite) - others get 403.
// v16 (Z6a2): every match is pinned to ONE project at its first token (matches.lk_source): the organizer's own,
//            else the least-used project of Koobkit's pool, else the default secrets. A switch never interrupts a live match.
//            Each token is logged (livekit_usage) for the usage estimate.
// v15 (Z6a): if the organizer of the tournament saved his OWN LiveKit project (menu > LiveKit-kaaga),
//            the token is signed with HIS url/key/secret (read from Vault by the service role); else Koobkit's.
// v17 (Koobkit 0.73.0): VIEWER LIMIT. tournaments.max_viewers (NULL = unlimited, else 2..100000). Players and referees never
//            count. A viewer who is not in yet and finds the live FULL gets HTTP 429 {"error":"live full"}; a viewer who
//            already got in (token in the last 2 h) may reconnect. The check + the usage log is ONE atomic rpc (lk_log_viewer).

// v19 (Koobkit 1.13.1): Quick Match duels that are being screen-shared can be watched by any signed-in viewer (see below).
// v18 (Koobkit 1.4.0): the viewer limit counts the viewers who are IN the LiveKit room right now (RoomService.ListParticipants),
//            so a viewer who left frees his place. If LiveKit cannot be asked, the old database rule (lk_log_viewer) is used.

import { createClient } from "npm:@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

function b64url(input: string | Uint8Array): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let bin = "";
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

async function signJwt(payload: Record<string, unknown>, secret: string): Promise<string> {
  const enc = new TextEncoder();
  const header = b64url(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const body = b64url(JSON.stringify(payload));
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(`${header}.${body}`)));
  return `${header}.${body}.${b64url(sig)}`;
}

// Identities of the viewers who are in the room right now (metadata {"role":"viewer"}). null = LiveKit could not be asked.
async function listViewers(url: string, key: string, secret: string, room: string): Promise<Set<string> | null> {
  try {
    const host = url.replace(/^wss:/, "https:").replace(/^ws:/, "http:").replace(/\/$/, "");
    const now = Math.floor(Date.now() / 1000);
    const jwt = await signJwt({ iss: key, nbf: now - 10, exp: now + 60, video: { roomAdmin: true, room } }, secret);
    const res = await fetch(`${host}/twirp/livekit.RoomService/ListParticipants`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${jwt}` },
      body: JSON.stringify({ room }),
    });
    if (!res.ok) return null;
    const data = await res.json();
    const set = new Set<string>();
    for (const p of data?.participants ?? []) {
      let role = "";
      try {
        role = JSON.parse(p?.metadata || "{}")?.role ?? "";
      } catch (_) {
        role = "";
      }
      const active = p?.state === undefined || p?.state === "ACTIVE" || p?.state === 2;
      if (role === "viewer" && active && p?.identity) set.add(String(p.identity));
    }
    return set;
  } catch (_) {
    return null;
  }
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return json({ error: "not authenticated" }, 401);

  let matchId = "";
  try {
    const body = await req.json();
    matchId = String(body?.matchId ?? "");
  } catch (_) {
    return json({ error: "invalid body" }, 400);
  }
  if (!UUID.test(matchId)) return json({ error: "invalid match" }, 400);

  // Everything below runs AS the caller, so RLS applies.
  const supa = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: authHeader } } },
  );

  const { data: userData, error: userErr } = await supa.auth.getUser();
  if (userErr || !userData.user) return json({ error: "not authenticated" }, 401);
  const uid = userData.user.id;

  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

  type MatchRow = { id: string; status: string; referee_id: string | null; tournament_id: string };
  let { data: match } = await supa
    .from("matches")
    .select("id,status,referee_id,tournament_id")
    .eq("id", matchId)
    .maybeSingle() as { data: MatchRow | null };
  // private tournaments: RLS hides them from people who never got the invite -> no token
  let visible = false;
  if (match) {
    const { data: tour } = await supa.from("tournaments").select("id").eq("id", match.tournament_id).maybeSingle();
    visible = !!tour;
  }
  if (!match || !visible) {
    // v19 (Koobkit 1.13.1): a Quick Match duel (hidden 2-player tournament) whose players are SCREEN-SHARING is open to every signed-in viewer
    const { data: dm } = await admin
      .from("matches")
      .select("id,status,referee_id,tournament_id,sharing")
      .eq("id", matchId)
      .maybeSingle();
    if (dm) {
      const { data: dt } = await admin.from("tournaments").select("is_duel").eq("id", dm.tournament_id).maybeSingle();
      if (dt?.is_duel === true && dm.sharing === true) {
        match = dm as MatchRow;
        visible = true;
      }
    }
  }
  if (!match) return json({ error: "match not found" }, 404);
  if (match.status !== "live") return json({ error: "match not live" }, 409);
  if (!visible) return json({ error: "forbidden" }, 403);

  // LiveKit project: pinned per match (own / pool / default). Koobkit's default secrets are the last resort.
  let livekitUrl = Deno.env.get("LIVEKIT_URL");
  let apiKey = Deno.env.get("LIVEKIT_API_KEY");
  let apiSecret = Deno.env.get("LIVEKIT_API_SECRET");
  let source = "default";
  try {
    const { data: pinned } = await admin.rpc("lk_assign_source", { p_match: matchId });
    if (typeof pinned === "string") {
      let row: { url?: string; api_key?: string; api_secret?: string } | undefined;
      if (pinned === "own") {
        const { data } = await admin.rpc("livekit_creds_for_tournament", { p_tournament: match.tournament_id });
        row = Array.isArray(data) ? data[0] : data;
      } else if (pinned.startsWith("pool:")) {
        const { data } = await admin.rpc("lk_pool_creds", { p_id: pinned.slice(5) });
        row = Array.isArray(data) ? data[0] : data;
      }
      if (row?.url && row?.api_key && row?.api_secret) {
        livekitUrl = row.url;
        apiKey = row.api_key;
        apiSecret = row.api_secret;
        source = pinned;
      }
    }
  } catch (_) {
    // keep Koobkit's default project
  }
  if (!livekitUrl || !apiKey || !apiSecret) {
    return json({ error: "livekit not configured" }, 500);
  }

  const { data: profile } = await supa
    .from("profiles")
    .select("role,display_name")
    .eq("id", uid)
    .maybeSingle();

  let role: "player" | "referee" | "viewer" = "viewer";
  // organizers who made themselves referee of their own tournament run the match too
  const { data: canRun } = await supa.rpc("can_run_tournament", { p_tournament: match.tournament_id });
  if (profile?.role === "owner" || match.referee_id === uid || canRun === true) {
    role = "referee";
  } else {
    const { data: mine } = await supa.from("my_matches").select("id").eq("id", matchId).maybeSingle();
    if (mine) role = "player";
  }

  const video: Record<string, unknown> = {
    roomJoin: true,
    room: `match-${matchId}`,
    canPublishData: false,
  };
  if (role === "player") {
    video.canPublish = true;
    video.canSubscribe = true;
    video.canPublishSources = ["screen_share", "screen_share_audio", "microphone"];
  } else if (role === "referee") {
    video.canPublish = true;
    video.canSubscribe = true;
    video.canPublishSources = ["microphone"];
  } else {
    video.canPublish = false;
    video.canSubscribe = true;
  }

  // usage log (never blocks a token). Viewers also go through the viewer limit of the tournament.
  if (role === "viewer") {
    const { data: limitRow } = await admin.from("tournaments").select("max_viewers").eq("id", match.tournament_id).maybeSingle();
    const maxViewers = (limitRow as { max_viewers?: number | null } | null)?.max_viewers ?? null;
    let allowed: boolean | null = null;
    if (maxViewers !== null) {
      // who is in the room RIGHT NOW (a viewer who left has freed his place)
      const present = await listViewers(livekitUrl, apiKey, apiSecret, `match-${matchId}`);
      if (present) {
        allowed = present.has(uid) || present.size < maxViewers;
        if (allowed) {
          try {
            await admin.rpc("lk_log_usage", { p_match: matchId, p_source: source, p_user: uid, p_role: role });
          } catch (_) {
            // usage logging must never block a token
          }
        }
      }
    }
    if (allowed === null) {
      // no limit, or LiveKit could not be asked: the database rule (atomic check + usage log)
      try {
        const { data, error } = await admin.rpc("lk_log_viewer", { p_match: matchId, p_source: source, p_user: uid });
        if (!error && typeof data === "boolean") allowed = data;
      } catch (_) {
        allowed = null;
      }
      if (allowed === null) {
        try {
          await admin.rpc("lk_log_usage", { p_match: matchId, p_source: source, p_user: uid, p_role: role });
        } catch (_) {
          // ignore
        }
      }
    }
    if (allowed === false) return json({ error: "live full" }, 429);
  } else {
    try {
      await admin.rpc("lk_log_usage", { p_match: matchId, p_source: source, p_user: uid, p_role: role });
    } catch (_) {
      // usage logging must never block a token
    }
  }

  const now = Math.floor(Date.now() / 1000);
  const token = await signJwt(
    {
      iss: apiKey,
      sub: uid,
      nbf: now - 10,
      exp: now + 2 * 60 * 60,
      name: profile?.display_name || "player",
      metadata: JSON.stringify({ role }),
      video,
    },
    apiSecret,
  );

  return json({ url: livekitUrl, token, role, room: `match-${matchId}` });
});
