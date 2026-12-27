// live-scores: live football data from a free public source (ESPN JSON). Nothing is stored.
//   { league: "all" | "eng.1" ... }  -> list of matches (1 day back .. 1 day ahead)
//   { matchId: "eng.1:401879268" }     -> full match details (events, lineups, stats)
// The source is unofficial: if it changes only this function needs updating.
// v7: lineup players also carry goals/assists/cards, substitution minute, "came on for", photo.
// v8: matches and match details also carry homeId / awayId (and leagueId) so the app can follow teams.

const BASE = "https://site.api.espn.com/apis/site/v2/sports/soccer";
const TTL_MS = 40_000;
const DETAIL_TTL_MS = 20_000;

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

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

// deno-lint-ignore no-explicit-any
type Json = any;

type MatchEvent = {
  minute: string;
  type: "goal" | "yellow" | "red";
  team: "home" | "away" | null;
  player: string | null;
  text: string;
};

type Match = {
  id: string;
  leagueId: string;
  leagueName: string;
  homeId: string;
  awayId: string;
  homeName: string;
  awayName: string;
  homeLogo: string | null;
  awayLogo: string | null;
  homeScore: number;
  awayScore: number;
  state: "live" | "finished" | "scheduled" | "postponed";
  clock: string;
  statusText: string;
  kickoff: string;
  events: MatchEvent[];
};

const cache = new Map<string, { at: number; data: Match[] }>();
const detailCache = new Map<string, { at: number; data: Json }>();

function ymd(d: Date): string {
  return d.toISOString().slice(0, 10).replaceAll("-", "");
}

function toInt(v: unknown): number {
  const n = parseInt(String(v ?? "0"), 10);
  return Number.isFinite(n) ? n : 0;
}

function isoOrEmpty(v: unknown): string {
  const d = new Date(String(v ?? ""));
  return Number.isNaN(d.getTime()) ? "" : d.toISOString();
}

function stateOf(type: Json): Match["state"] {
  let state: Match["state"] =
    type?.state === "in" ? "live" : type?.state === "post" ? "finished" : "scheduled";
  if (/POSTPONED|CANCEL|SUSPENDED|ABANDONED/.test(String(type?.name ?? "").toUpperCase())) {
    state = "postponed";
  }
  return state;
}

function sideOf(teamId: string, homeId: string, awayId: string): "home" | "away" | null {
  return teamId && teamId === homeId ? "home" : teamId && teamId === awayId ? "away" : null;
}

function mapDetail(d: Json, homeId: string, awayId: string): MatchEvent | null {
  const text = String(d?.type?.text ?? "");
  const lower = text.toLowerCase();
  let type: MatchEvent["type"] | null = null;
  if (d?.redCard || lower.includes("red card")) type = "red";
  else if (d?.yellowCard || lower.includes("yellow card")) type = "yellow";
  else if (d?.scoringPlay || lower.includes("goal")) type = "goal";
  if (!type) return null;
  const athlete = d?.athletesInvolved?.[0];
  return {
    minute: String(d?.clock?.displayValue ?? ""),
    type,
    team: sideOf(String(d?.team?.id ?? ""), homeId, awayId),
    player: athlete?.displayName ?? athlete?.fullName ?? null,
    text,
  };
}

function parse(json: Json, leagueId: string, leagueName: string): Match[] {
  const out: Match[] = [];
  for (const ev of json?.events ?? []) {
    const comp = ev?.competitions?.[0];
    if (!comp) continue;
    const home = comp.competitors?.find((c: Json) => c.homeAway === "home");
    const away = comp.competitors?.find((c: Json) => c.homeAway === "away");
    if (!home || !away) continue;
    const status = comp.status ?? ev.status ?? {};
    const homeId = String(home.team?.id ?? "");
    const awayId = String(away.team?.id ?? "");
    const events = (comp.details ?? [])
      .map((d: Json) => mapDetail(d, homeId, awayId))
      .filter((e: MatchEvent | null): e is MatchEvent => e !== null);
    out.push({
      id: `${leagueId}:${ev.id}`,
      leagueId,
      leagueName,
      homeId,
      awayId,
      homeName: String(home.team?.displayName ?? home.team?.name ?? "Home"),
      awayName: String(away.team?.displayName ?? away.team?.name ?? "Away"),
      homeLogo: home.team?.logo ?? null,
      awayLogo: away.team?.logo ?? null,
      homeScore: toInt(home.score),
      awayScore: toInt(away.score),
      state: stateOf(status.type),
      clock: String(status.displayClock ?? ""),
      statusText: String(status.type?.shortDetail ?? status.type?.description ?? ""),
      kickoff: isoOrEmpty(comp.date ?? ev.date),
      events,
    });
  }
  return out;
}

async function getJson(url: string): Promise<Json> {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 8000);
  try {
    const res = await fetch(url, {
      signal: ctrl.signal,
      headers: { "User-Agent": "Mozilla/5.0 (koobkit live-scores)" },
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function fetchDay(league: { id: string; name: string }, date: string): Promise<Match[]> {
  const key = `${league.id}:${date}`;
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < TTL_MS) return hit.data;
  try {
    const data = parse(await getJson(`${BASE}/${league.id}/scoreboard?dates=${date}`), league.id, league.name);
    cache.set(key, { at: Date.now(), data });
    return data;
  } catch (e) {
    if (hit) return hit.data;
    throw e;
  }
}

// One lineup player, with the extras the pitch view needs.
function mapPlayer(p: Json): Json {
  const stat = (name: string): number =>
    toInt((p?.stats ?? []).find((s: Json) => s?.name === name)?.displayValue);
  const subPlay = (p?.plays ?? []).find((x: Json) => x?.substitution);
  return {
    name: String(p?.athlete?.displayName ?? p?.athlete?.fullName ?? ""),
    shortName: String(p?.athlete?.shortName ?? ""),
    jersey: String(p?.jersey ?? p?.athlete?.jersey ?? ""),
    position: String(p?.position?.abbreviation ?? ""),
    starter: !!p?.starter,
    subbedIn: !!p?.subbedIn,
    subbedOut: !!p?.subbedOut,
    formationPlace: toInt(p?.formationPlace),
    goals: stat("totalGoals"),
    assists: stat("goalAssists"),
    yellow: stat("yellowCards"),
    red: stat("redCards"),
    ownGoals: stat("ownGoals"),
    subMinute: String(subPlay?.clock?.displayValue ?? ""),
    subbedInFor: p?.subbedInFor?.athlete?.displayName ?? null,
    photo: p?.athlete?.headshot?.href ?? null,
  };
}

// ---- match details: events (scorer + assist), lineups, stats ----
async function matchDetail(matchId: string): Promise<Json> {
  const idx = matchId.indexOf(":");
  const leagueId = matchId.slice(0, idx);
  const eventId = matchId.slice(idx + 1);
  if (idx < 1 || !LEAGUES.some((l) => l.id === leagueId) || !/^\d+$/.test(eventId)) {
    throw new Error("bad match id");
  }
  const hit = detailCache.get(matchId);
  if (hit && Date.now() - hit.at < DETAIL_TTL_MS) return hit.data;

  try {
    const json = await getJson(`${BASE}/${leagueId}/summary?event=${eventId}`);
    const comp = json?.header?.competitions?.[0] ?? {};
    const home = comp.competitors?.find((c: Json) => c.homeAway === "home");
    const away = comp.competitors?.find((c: Json) => c.homeAway === "away");
    const homeId = String(home?.team?.id ?? home?.id ?? "");
    const awayId = String(away?.team?.id ?? away?.id ?? "");
    const status = comp.status ?? {};

    const match = {
      id: matchId,
      leagueId,
      homeId,
      awayId,
      leagueName: LEAGUES.find((l) => l.id === leagueId)?.name ?? "",
      homeName: String(home?.team?.displayName ?? home?.team?.name ?? "Home"),
      awayName: String(away?.team?.displayName ?? away?.team?.name ?? "Away"),
      homeLogo: home?.team?.logos?.[0]?.href ?? home?.team?.logo ?? null,
      awayLogo: away?.team?.logos?.[0]?.href ?? away?.team?.logo ?? null,
      homeScore: toInt(home?.score),
      awayScore: toInt(away?.score),
      state: stateOf(status.type),
      clock: String(status.displayClock ?? ""),
      statusText: String(status.type?.shortDetail ?? status.type?.description ?? ""),
      kickoff: isoOrEmpty(comp.date),
      venue: json?.gameInfo?.venue?.fullName ?? null,
      attendance: json?.gameInfo?.attendance ?? null,
    };

    const events: Json[] = [];
    for (const e of json?.keyEvents ?? []) {
      const kind = `${e?.type?.type ?? ""} ${e?.type?.text ?? ""}`.toLowerCase();
      const text = String(e?.text ?? e?.shortText ?? "");
      let type: string | null = null;
      if (/red.?card/.test(kind)) type = "red";
      else if (/yellow.?card/.test(kind)) type = "yellow";
      else if (/substitution/.test(kind)) type = "sub";
      else if (e?.scoringPlay || /goal|penalty.*scor/.test(kind)) type = "goal";
      if (!type) continue;

      const parts = e?.participants ?? [];
      const player = parts[0]?.athlete?.displayName ?? null;
      let assist: string | null = null;
      if (type === "goal") {
        const m = text.match(/assisted by ([^.]+?)(?:\s+with\b|\s+following\b|\.|$)/i);
        assist = m ? m[1].trim() : (parts[1]?.athlete?.displayName ?? null);
      }
      events.push({
        minute: String(e?.clock?.displayValue ?? ""),
        type,
        team: sideOf(String(e?.team?.id ?? ""), homeId, awayId),
        player,
        assist,
        ownGoal: /own goal/i.test(kind + " " + text),
        penalty: /penalty/i.test(kind + " " + text),
        text,
      });
    }

    const lineups: Record<string, Json> = { home: null, away: null };
    for (const r of json?.rosters ?? []) {
      const side = r?.homeAway === "home" || r?.homeAway === "away"
        ? r.homeAway
        : sideOf(String(r?.team?.id ?? ""), homeId, awayId);
      if (!side) continue;
      lineups[side] = {
        formation: r?.formation?.summary ?? (typeof r?.formation === "string" ? r.formation : null),
        players: (r?.roster ?? []).map(mapPlayer),
      };
    }

    const statMap = new Map<string, { label: string; home: string; away: string }>();
    for (const t of json?.boxscore?.teams ?? []) {
      const side = t?.homeAway === "home" || t?.homeAway === "away"
        ? t.homeAway
        : sideOf(String(t?.team?.id ?? ""), homeId, awayId);
      if (!side) continue;
      for (const s of t?.statistics ?? []) {
        const label = String(s?.label ?? s?.name ?? "");
        if (!label) continue;
        const row = statMap.get(label) ?? { label, home: "-", away: "-" };
        row[side as "home" | "away"] = String(s?.displayValue ?? "-");
        statMap.set(label, row);
      }
    }

    const data = { match, events, lineups, stats: [...statMap.values()].slice(0, 16) };
    detailCache.set(matchId, { at: Date.now(), data });
    return data;
  } catch (e) {
    if (hit) return hit.data;
    throw e;
  }
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  let leagueFilter = "all";
  let matchId = "";
  try {
    const body = await req.json();
    if (typeof body?.league === "string") leagueFilter = body.league;
    if (typeof body?.matchId === "string") matchId = body.matchId;
  } catch (_) {
    // no body = all leagues
  }

  if (matchId) {
    try {
      return json(await matchDetail(matchId));
    } catch (e) {
      return json({ error: String(e) }, 502);
    }
  }

  const leagues = leagueFilter === "all" ? LEAGUES : LEAGUES.filter((l) => l.id === leagueFilter);
  const now = Date.now();
  const dates = [-1, 0, 1].map((d) => ymd(new Date(now + d * 86_400_000)));

  const jobs = leagues.flatMap((l) =>
    dates.map(async (date) => {
      try {
        return { league: l.id, ok: true, matches: await fetchDay(l, date) };
      } catch (e) {
        return { league: l.id, ok: false, matches: [] as Match[], error: String(e) };
      }
    })
  );
  const results = await Promise.all(jobs);

  const seen = new Set<string>();
  const matches: Match[] = [];
  for (const r of results) {
    for (const m of r.matches) {
      if (seen.has(m.id)) continue;
      seen.add(m.id);
      matches.push(m);
    }
  }
  matches.sort((a, b) => a.kickoff.localeCompare(b.kickoff));

  const errors = leagues
    .filter((l) => results.filter((r) => r.league === l.id).every((r) => !r.ok))
    .map((l) => l.id);

  return json({ updatedAt: new Date().toISOString(), leagues: LEAGUES, matches, errors });
});
