// livekit-check: read-only health check of the LiveKit credentials used by livekit-token (DEPLOYED, verify_jwt=false).
// Protected by the same shared secret as send-push (x-push-secret). Never returns keys or secrets.
// Use: from SQL  select net.http_post(url:='https://<ref>.supabase.co/functions/v1/livekit-check',
//   headers:=jsonb_build_object('Content-Type','application/json','x-push-secret',(select value from public.app_config where key='push_secret')),
//   body:='{}'::jsonb);   then read net._http_response (kept only a short time - read it quickly).
import { createClient } from "npm:@supabase/supabase-js@2";

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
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
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const provided = req.headers.get("x-push-secret") ?? "";
  const { data: cfg } = await db.from("app_config").select("value").eq("key", "push_secret").maybeSingle();
  if (!cfg || !provided || provided !== cfg.value) return json({ error: "unauthorized" }, 401);

  const url = Deno.env.get("LIVEKIT_URL");
  const key = Deno.env.get("LIVEKIT_API_KEY");
  const secret = Deno.env.get("LIVEKIT_API_SECRET");
  const configured = { url: !!url, key: !!key, secret: !!secret };
  if (!url || !key || !secret) return json({ ok: false, step: "secrets", configured });

  let host = "";
  try { host = new URL(url).host; } catch (_) { return json({ ok: false, step: "url", configured, url_valid: false }); }
  const http = url.replace(/^wss:/, "https:").replace(/^ws:/, "http:").replace(/\/$/, "");
  const now = Math.floor(Date.now() / 1000);
  const token = await signJwt({ iss: key, sub: "health-check", nbf: now - 10, exp: now + 60, video: { roomList: true } }, secret);
  try {
    const res = await fetch(`${http}/twirp/livekit.RoomService/ListRooms`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: "{}",
    });
    let rooms: number | null = null;
    let msg = "";
    const text = await res.text();
    try { const j = JSON.parse(text); rooms = Array.isArray(j.rooms) ? j.rooms.length : 0; msg = j.msg ?? ""; } catch (_) { msg = text.slice(0, 120); }
    return json({ ok: res.ok, step: "livekit-api", status: res.status, host, configured, rooms, msg });
  } catch (e) {
    return json({ ok: false, step: "network", host, configured, error: String(e).slice(0, 160) });
  }
});
