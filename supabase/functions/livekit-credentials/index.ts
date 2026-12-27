// livekit-credentials (Z6a): an organizer brings his own LiveKit Cloud project.
// Input  { url, key, secret }  ->  Output { ok: true } or { ok: false, error: "<code>" }.
// 1) the credentials are TESTED against the LiveKit API (ListRooms) so a typo never gets saved,
// 2) then saved through the RPC save_my_livekit AS THE CALLER (secret goes to Supabase Vault, encrypted).
// The secret is never logged and never returned. Deploy with verify_jwt = true.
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

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ ok: false, error: "method" }, 405);
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return json({ ok: false, error: "auth" }, 401);

  let url = "", key = "", secret = "", mode = "own", label = "";
  try {
    const b = await req.json();
    url = String(b?.url ?? "").trim();
    key = String(b?.key ?? "").trim();
    secret = String(b?.secret ?? "").trim();
    mode = b?.mode === "pool" ? "pool" : "own";   // "pool" = the owner adds a project to Koobkit's pool
    label = String(b?.label ?? "").trim().slice(0, 40);
  } catch (_) {
    return json({ ok: false, error: "body" });
  }
  if (!/^wss:\/\/[A-Za-z0-9.-]+(:[0-9]+)?\/?$/.test(url) || url.length > 200) return json({ ok: false, error: "url" });
  if (key.length < 3 || key.length > 200 || secret.length < 8 || secret.length > 200) return json({ ok: false, error: "key" });

  const supa = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: userErr } = await supa.auth.getUser();
  if (userErr || !userData.user) return json({ ok: false, error: "auth" }, 401);

  // test against the LiveKit API
  const http = url.replace(/^wss:/, "https:").replace(/\/$/, "");
  const now = Math.floor(Date.now() / 1000);
  const token = await signJwt({ iss: key, sub: "koobkit-check", nbf: now - 10, exp: now + 60, video: { roomList: true } }, secret);
  try {
    const res = await fetch(`${http}/twirp/livekit.RoomService/ListRooms`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: "{}",
    });
    if (res.status === 401 || res.status === 403) return json({ ok: false, error: "rejected" });
    if (!res.ok) return json({ ok: false, error: "unreachable" });
  } catch (_) {
    return json({ ok: false, error: "unreachable" });
  }

  if (mode === "pool") {
    // only the owner may add to the pool (checked again inside the RPC)
    const { error } = await supa.rpc("admin_add_pool_livekit", { p_label: label, p_url: url, p_key: key, p_secret: secret });
    if (error) return json({ ok: false, error: /already in pool/.test(error.message) ? "duplicate" : /forbidden/.test(error.message) ? "forbidden" : "save" });
    return json({ ok: true });
  }
  const { error } = await supa.rpc("save_my_livekit", { p_url: url, p_key: key, p_secret: secret, p_label: label });
  if (error) return json({ ok: false, error: "save" });
  return json({ ok: true });
});
