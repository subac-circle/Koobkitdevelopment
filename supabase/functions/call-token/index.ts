// call-token: a short-lived LiveKit token for ONE accepted call. Only the caller and the callee may ask,
// and only after the callee accepted. The LiveKit API secret exists only here (Edge Function secrets):
//   LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET   (the same ones as livekit-token)
// Room = "call-<call id>". Voice call: microphone only. Video call: microphone + camera.

import { createClient } from "npm:@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });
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

  let callId = "";
  try {
    callId = String((await req.json())?.callId ?? "");
  } catch (_) {
    return json({ error: "invalid body" }, 400);
  }
  if (!UUID.test(callId)) return json({ error: "invalid call" }, 400);

  // Everything below runs AS the caller, so RLS applies (only my own calls are visible).
  const supa = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: userErr } = await supa.auth.getUser();
  if (userErr || !userData.user) return json({ error: "not authenticated" }, 401);
  const uid = userData.user.id;

  const { data: call } = await supa.from("calls").select("id,kind,status,caller_id,callee_id").eq("id", callId).maybeSingle();
  if (!call) return json({ error: "call not found" }, 404);
  if (call.status !== "accepted") return json({ error: "call not active" }, 409);

  const { data: profile } = await supa.from("profiles").select("display_name,username").eq("id", uid).maybeSingle();

  const room = `call-${call.id}`;
  const sources = call.kind === "video" ? ["microphone", "camera"] : ["microphone"];
  const now = Math.floor(Date.now() / 1000);
  const token = await signJwt(
    {
      iss: apiKey,
      sub: uid,
      nbf: now - 10,
      exp: now + 3 * 60 * 60,
      name: profile?.display_name?.trim() || profile?.username || "user",
      video: {
        roomJoin: true,
        room,
        canPublish: true,
        canSubscribe: true,
        canPublishData: false,
        canPublishSources: sources,
      },
    },
    apiSecret,
  );
  return json({ url: livekitUrl, token, room });
});
