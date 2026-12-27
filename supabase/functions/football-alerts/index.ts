// football-alerts: called every minute by pg_cron (through _run_football_alerts()).
// Looks at live football (free public ESPN JSON), and for every match that has followers
// (teams / leagues in `football_follows`) creates notifications for: start, goals, full time.
// Each alert is "claimed" in football_alert_log first, so a run never sends the same alert twice.
// Protected by the shared secret in app_config (same pattern as send-push). No JWT.
//
// Body (all optional):  { "dryRun": true, "ignoreFollows": true }
//   dryRun        = send nothing, claim nothing; just report what would be sent
//   ignoreFollows = (dry run only) report events even when nobody follows the match
//   dates         = (dry run only) e.g. ["20261014"] to inspect other days
//   maxAgeHours   = (dry run only) how old a finished match may be for the full-time alert (default 4)

import { createClient } from "npm:@supabase/supabase-js@2";

const BASE = "https://site.api.espn.com/apis/site/v2/sports/soccer";
const LEAGUES = [
  { id: "eng.1", name: "Premier League" },
  { id: "esp.1", name: "LaLiga" },
  { id: "ita.1", name: "Serie A" },
  { id: "ger.1", name: "Bundesliga" },
  { id: "fra.1", name: "Ligue 1" },
  { id: "uefa.champions", name: "Champions League" },
  { id: "uefa.europa", name: "Europa League" },
  { id: "ksa.1", name: "Saudi Pro League" },
  { id: "club.friendly", name: "Club Friendlies" },
];

// deno-lint-ignore no-explicit-any
type Json = any;

type Goal = { minute: number | null; minuteText: string; teamId: string; player: string | null; own: boolean; pen: boolean };
type M = {
  key: string; leagueId: string; leagueName: string;
  homeId: string; awayId: string; homeName: string; awayName: string;
  homeScore: number; awayScore: number;
  state: "live" | "finished"; clock: string; kickoffMs: number; goals: Goal[];
};
type Planned = {
  key: string; kind: "football_start" | "football_goal" | "football_result";
  title: string; body: string; ref: string; users: Set<string>; silent: boolean;
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}
const toInt = (v: unknown) => { const n = parseInt(String(v ?? "0"), 10); return Number.isFinite(n) ? n : 0; };
const ymd = (d: Date) => d.toISOString().slice(0, 10).replaceAll("-", "");
function minuteOf(v: unknown): number | null {
  const m = String(v ?? "").match(/^(\d+)/);
  return m ? parseInt(m[1], 10) : null;
}

async function getJson(url: string): Promise<Json> {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 8000);
  try {
    const res = await fetch(url, { signal: ctrl.signal, headers: { "User-Agent": "Mozilla/5.0 (koobkit football-alerts)" } });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

function parse(j: Json, league: { id: string; name: string }): M[] {
  const out: M[] = [];
  for (const ev of j?.events ?? []) {
    const comp = ev?.competitions?.[0];
    const home = comp?.competitors?.find((c: Json) => c.homeAway === "home");
    const away = comp?.competitors?.find((c: Json) => c.homeAway === "away");
    if (!comp || !home || !away) continue;
    const st = comp.status?.type?.state ?? ev.status?.type?.state;
    const name = String(comp.status?.type?.name ?? "").toUpperCase();
    if (/POSTPONED|CANCEL|SUSPENDED|ABANDONED/.test(name)) continue;
    const state = st === "in" ? "live" : st === "post" ? "finished" : null;
    if (!state) continue;
    const kick = new Date(String(comp.date ?? ev.date ?? "")).getTime();
    const goals: Goal[] = (comp.details ?? [])
      .filter((d: Json) => d?.scoringPlay)
      .map((d: Json) => ({
        minute: minuteOf(d?.clock?.displayValue),
        minuteText: String(d?.clock?.displayValue ?? ""),
        teamId: String(d?.team?.id ?? ""),
        player: d?.athletesInvolved?.[0]?.displayName ?? null,
        own: !!d?.ownGoal || /own/i.test(String(d?.type?.text ?? "")),
        pen: !!d?.penaltyKick || /penalty/i.test(String(d?.type?.text ?? "")),
      }));
    out.push({
      key: `${league.id}:${ev.id}`, leagueId: league.id, leagueName: league.name,
      homeId: String(home.team?.id ?? ""), awayId: String(away.team?.id ?? ""),
      homeName: String(home.team?.displayName ?? home.team?.name ?? "Home"),
      awayName: String(away.team?.displayName ?? away.team?.name ?? "Away"),
      homeScore: toInt(home.score), awayScore: toInt(away.score),
      state, clock: String(comp.status?.displayClock ?? ev.status?.displayClock ?? ""),
      kickoffMs: Number.isNaN(kick) ? 0 : kick, goals,
    });
  }
  return out;
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

  const provided = req.headers.get("x-push-secret") ?? "";
  const { data: cfg } = await db.from("app_config").select("value").eq("key", "push_secret").maybeSingle();
  if (!cfg || !provided || provided !== cfg.value) return json({ error: "unauthorized" }, 401);

  let body: Json = {};
  try { body = await req.json(); } catch (_) { /* empty body is fine */ }
  const dryRun = body?.dryRun === true;
  const ignoreFollows = dryRun && body?.ignoreFollows === true;

  // 1) who follows what (paged, the API returns at most 1000 rows per request)
  const teamUsers = new Map<string, Set<string>>();
  const leagueUsers = new Map<string, Set<string>>();
  let followCount = 0;
  for (let from = 0; from < 100_000; from += 1000) {
    const { data, error } = await db.from("football_follows").select("user_id,follow_type,ref_id")
      .order("user_id").order("ref_id").range(from, from + 999);
    if (error) return json({ error: `follows: ${error.message}` }, 500);
    for (const f of data ?? []) {
      const map = f.follow_type === "team" ? teamUsers : leagueUsers;
      if (!map.has(f.ref_id)) map.set(f.ref_id, new Set());
      map.get(f.ref_id)!.add(f.user_id);
      followCount++;
    }
    if (!data || data.length < 1000) break;
  }
  if (followCount === 0 && !ignoreFollows) return json({ skipped: "no followers" });

  // 2) today's matches (and yesterday's in the first hours of the UTC day, for late finishes)
  const now = new Date();
  let dates = [ymd(now)];
  if (now.getUTCHours() < 6) dates.push(ymd(new Date(now.getTime() - 86_400_000)));
  if (dryRun && Array.isArray(body?.dates)) {
    dates = body.dates.map(String).filter((d: string) => /^\d{8}$/.test(d)).slice(0, 3);
  }
  const maxAgeMs = (dryRun && Number(body?.maxAgeHours) > 0 ? Math.min(Number(body.maxAgeHours), 72) : 4) * 3_600_000;
  const results = await Promise.all(LEAGUES.flatMap((l) => dates.map(async (d) => {
    try { return { ok: true, matches: parse(await getJson(`${BASE}/${l.id}/scoreboard?dates=${d}`), l) }; }
    catch (_) { return { ok: false, matches: [] as M[] }; }
  })));
  const seen = new Set<string>();
  const matches: M[] = [];
  for (const r of results) for (const m of r.matches) if (!seen.has(m.key)) { seen.add(m.key); matches.push(m); }

  // 3) decide which alerts exist right now
  const nowMs = now.getTime();
  const planned: Planned[] = [];
  for (const m of matches) {
    const users = new Set<string>([
      ...(teamUsers.get(m.homeId) ?? []), ...(teamUsers.get(m.awayId) ?? []), ...(leagueUsers.get(m.leagueId) ?? []),
    ]);
    if (users.size === 0 && !ignoreFollows) continue;
    const cur = minuteOf(m.clock);
    const vs = `${m.homeName} vs ${m.awayName}`;
    const score = `${m.homeName} ${m.homeScore}-${m.awayScore} ${m.awayName}`;

    if (m.state === "live" && (cur === null || cur <= 10)) {
      planned.push({ key: `start:${m.key}`, kind: "football_start", title: "Ciyaarta waa bilaabatay",
        body: `${vs} (${m.leagueName})`, ref: m.key, users, silent: false });
    }
    if (m.state === "live") {
      m.goals.forEach((g, i) => {
        // Only goals from the last ~3 minutes are announced; older ones are just marked as seen.
        const fresh = g.minute !== null && cur !== null && g.minute >= cur - 3;
        const who = g.player ? `${g.player}${g.minuteText ? ` (${g.minuteText})` : ""}` : (g.minuteText || "Gool");
        const tag = g.own ? " - gool naftiisa" : g.pen ? " - rigoore" : "";
        planned.push({ key: `goal:${m.key}:${i + 1}`, kind: "football_goal", title: `Gool! ${score}`,
          body: `${who}${tag}. ${m.leagueName}`, ref: m.key, users, silent: !fresh });
      });
    }
    if (m.state === "finished" && m.kickoffMs > 0 && nowMs - m.kickoffMs <= maxAgeMs) {
      planned.push({ key: `ft:${m.key}`, kind: "football_result", title: `Dhammaad: ${score}`,
        body: m.leagueName, ref: m.key, users, silent: false });
    }
  }

  if (dryRun) {
    return json({
      dryRun: true, matches: matches.length, followers: followCount,
      planned: planned.map((p) => ({ key: p.key, kind: p.kind, title: p.title, body: p.body, silent: p.silent, recipients: p.users.size })),
    });
  }

  // 4) claim each alert once, then create the notifications (push is sent by the existing trigger)
  let claimedCount = 0, notifications = 0;
  const errors: string[] = [];
  for (const p of planned) {
    const { data: claimed, error } = await db.from("football_alert_log")
      .upsert({ event_key: p.key }, { onConflict: "event_key", ignoreDuplicates: true }).select("event_key");
    if (error) { errors.push(`claim ${p.key}: ${error.message}`); continue; }
    if (!claimed || claimed.length === 0) continue; // already handled in an earlier run
    claimedCount++;
    if (p.silent || p.users.size === 0) continue;

    const rows = [...p.users].map((uid) => ({
      user_id: uid, kind: p.kind, sender: "Live Sports", title: p.title, body: p.body, ref: p.ref,
    }));
    let failed = false;
    for (let i = 0; i < rows.length; i += 200) {
      const { error: insErr } = await db.from("notifications").insert(rows.slice(i, i + 200));
      if (insErr) { failed = true; errors.push(`insert ${p.key}: ${insErr.message}`); break; }
      notifications += Math.min(200, rows.length - i);
    }
    if (failed) await db.from("football_alert_log").delete().eq("event_key", p.key); // allow a retry
  }

  return json({ matches: matches.length, planned: planned.length, claimed: claimedCount, notifications, errors });
});
