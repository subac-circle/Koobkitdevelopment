// livekit-viewers: how many VIEWERS are watching each LIVE match right now.
// The caller sends {"matchIds": [uuid, ...]} (max 30); the answer is {"counts": {"<matchId>": 12 | null}}.
// null = unknown (LiveKit could not be asked). Only matches the caller may see (RLS) and that are LIVE are counted.
// Counting = LiveKit RoomService.ListParticipants of room "match-<id>", on the project the match is pinned to
// (organizer's own, Koobkit pool, or default secrets), participants whose token metadata says {"role":"viewer"}.
// v1 (Koobkit 1.4.0)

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
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(`${header}.${body}`)));
  return `${header}.${body}.${b64url(sig)}`;
}

type Creds = { url: string; key: string; secret: string };

async function listViewers(c: Creds, room: string): Promise<number | null> {
  try {
    const host = c.url.replace(/^wss:/, "https:").replace(/^ws:/, "http:").replace(/\/$/, "");
    const now = Math.floor(Date.now() / 1000);
    const jwt = await signJwt({ iss: c.key, nbf: now - 10, exp: now + 60, video: { roomAdmin: true, room } }, c.secret);
    const res = await fetch(`${host}/twirp/livekit.RoomService/ListParticipants`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${jwt}` },
      body: JSON.stringify({ room }),
    });
    if (!res.ok) return null;
    const data = await res.json();
    const ids = new Set<string>();
    for (const p of data?.participants ?? []) {
      let role = "";
      try {
        role = JSON.parse(p?.metadata || "{}")?.role ?? "";
      } catch (_) {
        role = "";
      }
      const active = p?.state === undefined || p?.state === "ACTIVE" || p?.state === 2;
      if (role === "viewer" && active && p?.identity) ids.add(String(p.identity));
    }
    return ids.size;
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

  let ids: string[] = [];
  try {
    const body = await req.json();
    ids = (Array.isArray(body?.matchIds) ? body.matchIds : []).map(String).filter((x: string) => UUID.test(x)).slice(0, 30);
  } catch (_) {
    return json({ error: "invalid body" }, 400);
  }
  if (ids.length === 0) return json({ counts: {} });

  // as the caller (RLS decides which matches he may see)
  const supa = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: userErr } = await supa.auth.getUser();
  if (userErr || !userData.user) return json({ error: "not authenticated" }, 401);

  const { data: rows } = await supa.from("matches").select("id,status,tournament_id").in("id", ids);
  const live = (rows ?? []).filter((m: { status: string }) => m.status === "live") as { id: string; tournament_id: string }[];

  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const defaults: Creds | null = Deno.env.get("LIVEKIT_URL") && Deno.env.get("LIVEKIT_API_KEY") && Deno.env.get("LIVEKIT_API_SECRET")
    ? { url: Deno.env.get("LIVEKIT_URL")!, key: Deno.env.get("LIVEKIT_API_KEY")!, secret: Deno.env.get("LIVEKIT_API_SECRET")! }
    : null;

  const counts: Record<string, number | null> = {};
  await Promise.all(live.map(async (m) => {
    try {
      let creds: Creds | null = defaults;
      const { data: pinned } = await admin.rpc("lk_assign_source", { p_match: m.id });
      if (typeof pinned === "string") {
        let row: { url?: string; api_key?: string; api_secret?: string } | undefined;
        if (pinned === "own") {
          const { data } = await admin.rpc("livekit_creds_for_tournament", { p_tournament: m.tournament_id });
          row = Array.isArray(data) ? data[0] : data;
        } else if (pinned.startsWith("pool:")) {
          const { data } = await admin.rpc("lk_pool_creds", { p_id: pinned.slice(5) });
          row = Array.isArray(data) ? data[0] : data;
        }
        if (row?.url && row?.api_key && row?.api_secret) creds = { url: row.url, key: row.api_key, secret: row.api_secret };
      }
      counts[m.id] = creds ? await listViewers(creds, `match-${m.id}`) : null;
    } catch (_) {
      counts[m.id] = null;
    }
  }));

  return json({ counts });
});
