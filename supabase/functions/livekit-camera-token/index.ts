// livekit-camera-token: publish-only LiveKit token for the CAMERA person of a physical-sport match.
// Separate from `livekit-token` (esports + watching) so that one is not touched. Same secrets and the same
// HS256 signing as livekit-token (LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET). verify_jwt = true.
// Input {matchId} -> {url, token, role:"camera", room}. The DATABASE decides who may film (match_live_info).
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
    "raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(`${header}.${body}`)));
  return `${header}.${body}.${b64url(sig)}`;
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const livekitUrl = Deno.env.get("LIVEKIT_URL");
  const apiKey = Deno.env.get("LIVEKIT_API_KEY");
  const apiSecret = Deno.env.get("LIVEKIT_API_SECRET");
  if (!livekitUrl || !apiKey || !apiSecret) return json({ error: "livekit not configured" }, 500);

  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return json({ error: "not authenticated" }, 401);

  let matchId = "";
  try {
    matchId = String((await req.json())?.matchId ?? "");
  } catch (_) {
    return json({ error: "invalid body" }, 400);
  }
  if (!UUID.test(matchId)) return json({ error: "invalid match" }, 400);

  // Everything below runs AS the caller.
  const supa = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: authHeader } } },
  );
  const { data: userData, error: userErr } = await supa.auth.getUser();
  if (userErr || !userData.user) return json({ error: "not authenticated" }, 401);
  const uid = userData.user.id;

  const { data, error } = await supa.rpc("match_live_info", { p_match: matchId });
  const row = Array.isArray(data) ? data[0] : null;
  if (error || !row) return json({ error: "match not found" }, 404);
  if (row.live_mode !== "physical_sport_camera" || row.can_broadcast !== true) {
    return json({ error: "forbidden" }, 403);
  }
  if (row.match_status !== "live") return json({ error: "match not live" }, 409);

  const room = `match-${matchId}`;
  const now = Math.floor(Date.now() / 1000);
  const token = await signJwt(
    {
      iss: apiKey,
      sub: uid,
      nbf: now - 10,
      exp: now + 2 * 60 * 60,
      name: "Kaamarada garoonka",
      metadata: JSON.stringify({ role: "camera" }),
      video: {
        roomJoin: true,
        room,
        canPublishData: false,
        canPublish: true,
        canSubscribe: false,
        canPublishSources: ["camera", "microphone"],
      },
    },
    apiSecret,
  );
  return json({ url: livekitUrl, token, role: "camera", room });
});
