// chat-media-cleanup: removes Storage files of DELETED chat messages (not those that were reported).
// Called daily by pg_cron (public._run_chat_media_cleanup) with the shared secret kept in `app_config`
// (same mechanism as send-push). verify_jwt = false (the secret is the protection).
import { createClient } from "npm:@supabase/supabase-js@2";

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

  const provided = req.headers.get("x-push-secret") ?? "";
  const { data: cfg } = await db.from("app_config").select("value").eq("key", "push_secret").maybeSingle();
  if (!cfg || !provided || provided !== cfg.value) return json({ error: "unauthorized" }, 401);

  const { data: rows, error } = await db.rpc("chat_media_pending", { p_limit: 200 });
  if (error) return json({ error: error.message }, 500);
  const list = (rows ?? []) as { id: number; media_path: string }[];
  if (list.length === 0) return json({ removed: 0 });

  const { error: rmErr } = await db.storage.from("chat-media").remove(list.map((r) => r.media_path));
  if (rmErr) return json({ error: rmErr.message }, 500);

  const { error: markErr } = await db.rpc("chat_media_mark_removed", { p_ids: list.map((r) => r.id) });
  if (markErr) return json({ error: markErr.message }, 500);
  return json({ removed: list.length });
});
