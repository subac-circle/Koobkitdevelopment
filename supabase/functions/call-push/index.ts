// call-push: rings (or stops ringing) the callee's phones through Firebase Cloud Messaging (HTTP v1).
// Called by the calls triggers (pg_net) with the shared secret in the private table `app_config`:
//   action "ring" -> a new call: DATA-ONLY, high priority message (no `notification` block), so the app's
//                    messaging service always runs, even when the app is closed, and shows the call screen.
//   action "stop" -> the call left the ringing state (answered / declined / cancelled / missed): every phone stops ringing.
// Secret: FCM_SERVICE_ACCOUNT (same as send-push).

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

let cachedToken: { value: string; exp: number } | null = null;

// deno-lint-ignore no-explicit-any
async function accessToken(sa: any): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (cachedToken && cachedToken.exp > now + 60) return cachedToken.value;
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  }));
  const unsigned = `${header}.${claim}`;
  const pem = String(sa.private_key).replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${unsigned}.${b64url(sig)}`,
    }),
  });
  const data = await res.json();
  if (!res.ok) throw new Error(`oauth failed: ${JSON.stringify(data)}`);
  cachedToken = { value: data.access_token, exp: now + (data.expires_in ?? 3600) };
  return cachedToken.value;
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

  const provided = req.headers.get("x-push-secret") ?? "";
  const { data: cfg } = await db.from("app_config").select("value").eq("key", "push_secret").maybeSingle();
  if (!cfg || !provided || provided !== cfg.value) return json({ error: "unauthorized" }, 401);

  let callId = "";
  let action = "";
  try {
    const body = await req.json();
    callId = String(body?.call_id ?? "");
    action = String(body?.action ?? "");
  } catch (_) {
    return json({ error: "invalid body" }, 400);
  }
  if (!UUID.test(callId) || (action !== "ring" && action !== "stop")) return json({ error: "invalid input" }, 400);

  const { data: call } = await db
    .from("calls")
    .select("id,conversation_id,caller_id,callee_id,kind,status,created_at")
    .eq("id", callId)
    .maybeSingle();
  if (!call) return json({ error: "not found" }, 404);
  if (action === "ring" && call.status !== "ringing") return json({ skipped: "not ringing" });

  const raw = Deno.env.get("FCM_SERVICE_ACCOUNT");
  if (!raw) return json({ skipped: "fcm not configured" });
  let sa;
  try {
    sa = JSON.parse(raw);
  } catch (_) {
    return json({ error: "FCM_SERVICE_ACCOUNT is not valid JSON" }, 500);
  }

  const { data: tokens } = await db.from("device_tokens").select("token").eq("user_id", call.callee_id);
  if (!tokens || tokens.length === 0) return json({ sent: 0, reason: "no device" });

  let data: Record<string, string>;
  if (action === "ring") {
    const { data: caller } = await db
      .from("profiles")
      .select("display_name,username,avatar_url")
      .eq("id", call.caller_id)
      .maybeSingle();
    data = {
      type: "call_invite",
      call_id: call.id,
      kind: call.kind,
      conversation_id: call.conversation_id,
      caller_id: call.caller_id,
      caller_name: (caller?.display_name?.trim() || caller?.username || "?"),
      caller_avatar: caller?.avatar_url ?? "",
      created_at: call.created_at,
    };
  } else {
    data = { type: "call_stop", call_id: call.id, status: call.status };
  }

  let token: string;
  try {
    token = await accessToken(sa);
  } catch (e) {
    return json({ error: String(e) }, 502);
  }

  let sent = 0;
  const dead: string[] = [];
  for (const t of tokens) {
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        message: {
          token: t.token,
          data,
          android: { priority: "HIGH", ttl: "60s" },
        },
      }),
    });
    if (res.ok) {
      sent++;
    } else {
      const err = await res.text();
      if (/UNREGISTERED|NOT_FOUND/.test(err)) dead.push(t.token);
    }
  }
  if (dead.length > 0) await db.from("device_tokens").delete().in("token", dead);
  return json({ sent, removed: dead.length });
});
