/**
 * SetPlay Va3 — Zero-Dependency Cloudflare Worker Live Edge Proxy.
 *
 * Isolates upstream API keys server-side and coalesces up to 100k+ daily client polls
 * into a single upstream request per 45-second edge cache window via `caches.default`.
 *
 * Routes:
 *   GET /v1/health   -> Edge readiness & configured provider flags (never exposes secrets)
 *   GET /v1/live     -> 45s edge-cached canonical live football delta with ETag/304 support
 *   GET /v1/schedule -> 30m edge-cached proxy for SetPlay's static GitHub Pages schedule window
 */

export interface Env {
  API_FOOTBALL_KEY?: string;
  FOOTBALL_DATA_KEY?: string;
  KICKOFF_KV?: KVNamespace;
}

interface CanonicalLiveMatch {
  canonicalId: string;
  tournamentId: string;
  tournamentName: string;
  tournamentRegion: string;
  kickoffEpochMs: number;
  status: "UPCOMING" | "LIVE" | "HALFTIME" | "FINISHED" | "POSTPONED" | "CANCELLED";
  liveMinuteOrBadge: string;
  homeTeamId: string;
  homeTeamName: string;
  homeTeamBadge: string;
  homeScore: number | null;
  awayTeamId: string;
  awayTeamName: string;
  awayTeamBadge: string;
  awayScore: number | null;
  apiFootballFixtureId: string;
  espnEventId: string;
}

interface CompetitionDef {
  tournamentId: string;
  tournamentName: string;
  tournamentRegion: string;
  espnSlug: string;
  apiFootballIds: number[];
}

const STATIC_SCHEDULE_URL =
  "https://MPadberg-svg.github.io/SetPlay/kickoff/schedule_window.json";
const LIVE_CACHE_TTL_SECONDS = 45;
const SCHEDULE_CACHE_TTL_SECONDS = 1800;
const KV_LIVE_KEY = "live:v1";
const KV_HEALTH_KEY = "health:v1";
const KV_LIVE_FRESHNESS_MS = 10 * 60 * 1000; // 10 minutes
const KV_HEALTH_WRITE_MIN_INTERVAL_MS = 10 * 60 * 1000; // <= 144 writes/day
const KV_IDLE_LIVE_WRITE_MIN_INTERVAL_MS = 4 * 60 * 1000; // keeps total KV writes well under 1K/day free tier
const API_FOOTBALL_DAILY_QUOTA_CAP = 85; // safely under 100/day free-tier limit
const STALE_LIVE_MAX_AGE_MS = 210 * 60 * 1000; // 3.5 hours guard against stuck live feeds

const FOOTBALL_DATA_CODE_TO_TOURNAMENT: Record<string, string> = {
  CL: "uefa_cl",
  PL: "premier_league",
  PD: "laliga",
  SA: "serie_a",
  BL1: "bundesliga",
  FL1: "ligue_1",
};

interface ProviderRunStatus {
  status: "healthy" | "degraded" | "rate_limited" | "budget_capped" | "unconfigured";
  matchCount: number;
  rateLimited?: boolean;
}

interface QuotaBudgetSnapshot {
  utcDate: string;
  apiFootballUsed: number;
  apiFootballLimit: number;
}

interface StoredLivePayload {
  schemaVersion: number;
  generatedAtEpochMs: number;
  sourceProvider: string;
  stale: boolean;
  etag: string;
  providerStatus: Record<string, ProviderRunStatus>;
  quotaBudget: QuotaBudgetSnapshot;
  matches: CanonicalLiveMatch[];
}

interface StoredHealthPayload {
  ok: boolean;
  version: string;
  kvBound: boolean;
  generatedAtEpochMs: number;
  etag: string;
  providersConfigured: {
    apiFootball: boolean;
    footballData: boolean;
  };
  providerStatus: Record<string, ProviderRunStatus>;
  quotaBudget: QuotaBudgetSnapshot;
  liveMatchCount: number;
  stale: boolean;
}

const COMPETITIONS: CompetitionDef[] = [
  {
    tournamentId: "uefa_cl",
    tournamentName: "UEFA Champions League",
    tournamentRegion: "Europe",
    espnSlug: "uefa.champions",
    apiFootballIds: [2],
  },
  {
    tournamentId: "uefa_el",
    tournamentName: "UEFA Europa League",
    tournamentRegion: "Europe",
    espnSlug: "uefa.europa",
    apiFootballIds: [3],
  },
  {
    tournamentId: "premier_league",
    tournamentName: "Premier League",
    tournamentRegion: "England",
    espnSlug: "eng.1",
    apiFootballIds: [39],
  },
  {
    tournamentId: "laliga",
    tournamentName: "LaLiga EA Sports",
    tournamentRegion: "Spain",
    espnSlug: "esp.1",
    apiFootballIds: [140],
  },
  {
    tournamentId: "serie_a",
    tournamentName: "Serie A",
    tournamentRegion: "Italy",
    espnSlug: "ita.1",
    apiFootballIds: [135],
  },
  {
    tournamentId: "bundesliga",
    tournamentName: "Bundesliga",
    tournamentRegion: "Germany",
    espnSlug: "ger.1",
    apiFootballIds: [78],
  },
  {
    tournamentId: "ligue_1",
    tournamentName: "Ligue 1 McDonald's",
    tournamentRegion: "France",
    espnSlug: "fra.1",
    apiFootballIds: [61],
  },
  {
    tournamentId: "botola_pro",
    tournamentName: "Botola Pro Inwi",
    tournamentRegion: "Morocco",
    espnSlug: "mar.1",
    apiFootballIds: [200],
  },
  {
    tournamentId: "saudi_pro",
    tournamentName: "Roshn Saudi League",
    tournamentRegion: "Saudi Arabia",
    espnSlug: "ksa.1",
    apiFootballIds: [307],
  },
  {
    tournamentId: "caf_cl",
    tournamentName: "CAF Champions League",
    tournamentRegion: "Africa",
    espnSlug: "caf.champions",
    apiFootballIds: [12],
  },
  {
    tournamentId: "caf_confed",
    tournamentName: "CAF Confederation Cup",
    tournamentRegion: "Africa",
    espnSlug: "caf.confed",
    apiFootballIds: [20],
  },
  {
    tournamentId: "intl_official",
    tournamentName: "International Official Fixtures",
    tournamentRegion: "International",
    espnSlug: "fifa.worldq.caf",
    apiFootballIds: [1, 4, 5, 6, 7, 9, 15, 29, 30, 31, 32, 34, 36],
  },
  {
    tournamentId: "intl_friendly",
    tournamentName: "International Friendlies",
    tournamentRegion: "International",
    espnSlug: "fifa.friendly",
    apiFootballIds: [10],
  },
];

const COMP_BY_API_FOOTBALL_ID = new Map<number, CompetitionDef>();
for (const comp of COMPETITIONS) {
  for (const id of comp.apiFootballIds) {
    COMP_BY_API_FOOTBALL_ID.set(id, comp);
  }
}

const AMBIGUOUS_PREFIXES = new Set([
  "inter",
  "real",
  "sporting",
  "atletico",
  "athletic",
  "olympique",
  "olympic",
  "united",
  "city",
  "dynamo",
  "dinamo",
  "borussia",
  "al hilal",
  "al ahli",
  "al ahly",
  "al itti",
  "al ittihad",
  "al nasr",
  "al nassr",
  "al wahda",
  "al ain",
  "al shabab",
  "club",
  "racing",
  "union",
  "nacional",
  "independiente",
  "america",
  "stade",
  "as",
  "fc",
  "sc",
  "ac",
  "al",
]);

const CLUB_ALIASES: Record<string, string> = {
  // Disambiguated Inter / Internacional
  inter: "inter_milan",
  "inter milan": "inter_milan",
  "inter milano": "inter_milan",
  internazionale: "inter_milan",
  "internazionale milano": "inter_milan",
  "fc internazionale": "inter_milan",
  "fc internazionale milano": "inter_milan",
  "inter miami": "inter_miami",
  "inter miami cf": "inter_miami",
  "sc internacional": "internacional_br",
  "internacional porto alegre": "internacional_br",

  // Disambiguated Al Hilal (KSA vs Sudan) & Al Ahly/Ahli (Egypt vs KSA)
  "al hilal": "al_hilal_ksa",
  "al hilal fc": "al_hilal_ksa",
  "al hilal sfc": "al_hilal_ksa",
  "al hilal riyadh": "al_hilal_ksa",
  "al hilal saudi": "al_hilal_ksa",
  hilal: "al_hilal_ksa",
  "الهلال": "al_hilal_ksa",
  "al hilal omdurman": "al_hilal_sudan",
  "al hilal sudan": "al_hilal_sudan",
  "hilal omdurman": "al_hilal_sudan",
  "hilal sudan": "al_hilal_sudan",
  "al ahly": "al_ahly_egypt",
  "al ahly sc": "al_ahly_egypt",
  "al ahly cairo": "al_ahly_egypt",
  "al ahly egypt": "al_ahly_egypt",
  ahly: "al_ahly_egypt",
  "الأهلي": "al_ahly_egypt",
  "الاهلي": "al_ahly_egypt",
  "al ahli": "al_ahli_ksa",
  "ahli": "al_ahli_ksa",
  "al ahli jeddah": "al_ahli_ksa",
  "al ahli saudi": "al_ahli_ksa",
  "al ahli saudi fc": "al_ahli_ksa",
  "ahli jeddah": "al_ahli_ksa",
  "ahli saudi": "al_ahli_ksa",

  // Morocco / Botola Pro & CAF
  raja: "raja_casablanca",
  "raja ca": "raja_casablanca",
  "raja casablanca": "raja_casablanca",
  "raja club athletic": "raja_casablanca",
  "الرجاء": "raja_casablanca",
  wydad: "wydad_casablanca",
  "wydad ac": "wydad_casablanca",
  "wydad casablanca": "wydad_casablanca",
  "الوداد": "wydad_casablanca",
  "rs berkane": "rs_berkane",
  "rsb berkane": "rs_berkane",
  "renaissance berkane": "rs_berkane",
  berkane: "rs_berkane",
  "نهضة بركان": "rs_berkane",
  "far rabat": "as_far_rabat",
  "as far": "as_far_rabat",
  "as far rabat": "as_far_rabat",
  far: "as_far_rabat",
  "الجيش الملكي": "as_far_rabat",
  "ittihad tanger": "ittihad_tanger",
  "ir tanger": "ittihad_tanger",
  zamalek: "zamalek",
  "zamalek sc": "zamalek",
  "esperance de tunis": "esperance_tunis",
  "mamelodi sundowns": "mamelodi_sundowns",

  // Saudi Pro League
  "al nassr": "al_nassr_ksa",
  "al nassr fc": "al_nassr_ksa",
  "al nassr riyadh": "al_nassr_ksa",
  nassr: "al_nassr_ksa",
  "al ittihad": "al_ittihad_ksa",
  "al ittihad club": "al_ittihad_ksa",
  "al ittihad jeddah": "al_ittihad_ksa",
  "ittihad jeddah": "al_ittihad_ksa",
  ittihad: "al_ittihad_ksa",
  "al qadsiah": "al_qadsiah",
  "al qadsiyah": "al_qadsiah",
  "al qadisiya": "al_qadsiah",
  qadsiah: "al_qadsiah",
  qadsiyah: "al_qadsiah",
  qadisiya: "al_qadsiah",
  "al fayha": "al_fayha",
  "al feiha": "al_fayha",
  fayha: "al_fayha",
  feiha: "al_fayha",
  "al khaleej": "al_khaleej",
  "al khaleej club": "al_khaleej",
  khaleej: "al_khaleej",
  "al kholood": "al_kholood",
  kholood: "al_kholood",
  "al taawoun": "al_taawoun",
  "al taawon": "al_taawoun",
  taawoun: "al_taawoun",
  taawon: "al_taawoun",
  "al ettifaq": "al_ettifaq",
  ettifaq: "al_ettifaq",
  "al shabab": "al_shabab_ksa",
  "al shabab riyadh": "al_shabab_ksa",
  shabab: "al_shabab_ksa",
  "al raed": "al_raed",
  raed: "al_raed",
  "al faisaly": "al_faisaly",
  faisaly: "al_faisaly",
  "al okhdood": "al_okhdood",
  "al akhdoud": "al_okhdood",
  "al orobah": "al_orobah",
  damac: "damac",

  // Core European & International
  "real madrid": "real_madrid",
  "real madrid cf": "real_madrid",
  "real sociedad": "real_sociedad",
  "real betis": "real_betis",
  barcelona: "barcelona",
  "fc barcelona": "barcelona",
  barca: "barcelona",
  "atletico madrid": "atletico_madrid",
  "atletico de madrid": "atletico_madrid",
  "club atletico de madrid": "atletico_madrid",
  "athletic bilbao": "athletic_bilbao",
  "athletic club": "athletic_bilbao",
  psg: "paris_saint_germain",
  "paris sg": "paris_saint_germain",
  "paris saint germain": "paris_saint_germain",
  "paris saint germain fc": "paris_saint_germain",
  "man city": "manchester_city",
  "manchester city": "manchester_city",
  "man united": "manchester_united",
  "man utd": "manchester_united",
  "manchester united": "manchester_united",
  spurs: "tottenham_hotspur",
  tottenham: "tottenham_hotspur",
  "tottenham hotspur": "tottenham_hotspur",
  "ac milan": "ac_milan",
  milan: "ac_milan",
  bayern: "bayern_munich",
  "bayern munich": "bayern_munich",
  "bayern munchen": "bayern_munich",
  "borussia dortmund": "borussia_dortmund",
  dortmund: "borussia_dortmund",
  bvb: "borussia_dortmund",
  "bayer leverkusen": "bayer_leverkusen",
  leverkusen: "bayer_leverkusen",
  "rb leipzig": "rb_leipzig",
  "sporting cp": "sporting_cp",
  "sporting lisbon": "sporting_cp",
  "sporting gijon": "sporting_gijon",
  feyenoord: "feyenoord",
  "feyenoord rotterdam": "feyenoord",
  "olympique marseille": "marseille",
  "olympique de marseille": "marseille",
  "olympique lyonnais": "lyon",
};

const STRIP_TOKENS = new Set([
  "fc",
  "cf",
  "sc",
  "ac",
  "afc",
  "cfc",
  "sfc",
  "rc",
  "cd",
  "ud",
  "sd",
  "fk",
  "sk",
  "bk",
  "ik",
  "sv",
  "tsg",
  "vfb",
  "vfl",
  "fsv",
  "rb",
  "ssc",
  "as",
  "us",
  "ss",
  "ogc",
  "osc",
  "losc",
  "aj",
  "estac",
  "rcd",
  "ca",
  "rs",
  "sl",
  "bc",
  "acf",
  "gnk",
  "bsc",
  "kv",
  "krc",
  "club",
  "sporting",
  "athletic",
  "de",
  "la",
  "el",
  "al",
  "the",
  "football",
  "futbol",
  "calcio",
  "1",
  "04",
  "05",
  "1899",
]);

function isUsableSecret(raw?: string): boolean {
  if (!raw) return false;
  const val = raw.trim();
  if (!val) return false;
  const upper = val.toUpperCase();
  return upper !== "NULL" && !upper.startsWith("YOUR_") && !upper.startsWith("MY_");
}

function foldArabic(input: string): string {
  return input
    .replace(/[\u064B-\u065F\u0670]/g, "")
    .replace(/[أإآ]/g, "ا")
    .replace(/ى/g, "ي")
    .replace(/ة/g, "ه")
    .trim();
}

function normalizeTeamName(raw: string): string {
  const hasArabic = /[\u0600-\u06FF]/.test(raw);
  const base = hasArabic
    ? raw.replace(/[\u064B-\u065F\u0670]/g, "")
    : raw.normalize("NFD").replace(/[\u0300-\u036f]/g, "");
  const cleaned = base
    .toLowerCase()
    .replace(/&/g, " and ")
    .replace(/[^a-z0-9\u0600-\u06FF]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (!cleaned) return "";
  if (CLUB_ALIASES[cleaned]) return CLUB_ALIASES[cleaned];
  const folded = foldArabic(cleaned);
  if (CLUB_ALIASES[folded]) return CLUB_ALIASES[folded];
  const reduced =
    cleaned
      .split(" ")
      .filter((tok) => tok && !STRIP_TOKENS.has(tok))
      .join(" ")
      .trim() || cleaned;
  return CLUB_ALIASES[reduced] ?? CLUB_ALIASES[foldArabic(reduced)] ?? reduced;
}

function buildCanonicalId(
  tournamentId: string,
  kickoffEpochMs: number,
  homeName: string,
  awayName: string
): string {
  const isoDate =
    kickoffEpochMs > 0
      ? new Date(kickoffEpochMs).toISOString().slice(0, 10)
      : new Date().toISOString().slice(0, 10);
  return `${tournamentId.toLowerCase()}|${isoDate}|${normalizeTeamName(homeName)}|${normalizeTeamName(awayName)}`;
}

async function computeWeakEtag(body: string): Promise<string> {
  const encoded = new TextEncoder().encode(body);
  const digest = await crypto.subtle.digest("SHA-256", encoded);
  const hex = Array.from(new Uint8Array(digest))
    .slice(0, 12)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
  return `W/"${hex}"`;
}

function mapApiFootballStatus(
  shortCode: string,
  elapsed: unknown
): { status: CanonicalLiveMatch["status"]; badge: string } {
  const s = (shortCode || "").toUpperCase();
  if (s === "HT") return { status: "HALFTIME", badge: "HT" };
  if (["1H", "2H", "ET", "P", "BT", "LIVE"].includes(s)) {
    const label = typeof elapsed === "number" && elapsed > 0 ? `${elapsed}'` : s;
    return { status: "LIVE", badge: label };
  }
  if (["FT", "AET", "PEN"].includes(s)) return { status: "FINISHED", badge: s };
  if (["PST", "SUSP", "INT"].includes(s)) return { status: "POSTPONED", badge: "PPD" };
  if (["CANC", "ABD", "AWD", "WO"].includes(s)) return { status: "CANCELLED", badge: "CANC" };
  return { status: "UPCOMING", badge: "" };
}

function extractApiFootballErrors(rawErrors: unknown): string[] {
  if (!rawErrors) return [];
  if (Array.isArray(rawErrors)) {
    return rawErrors
      .map((entry) => String(entry ?? "").trim())
      .filter((msg) => msg.length > 0);
  }
  if (typeof rawErrors === "object") {
    return Object.values(rawErrors as Record<string, unknown>)
      .map((entry) => String(entry ?? "").trim())
      .filter((msg) => msg.length > 0);
  }
  if (typeof rawErrors === "string" && rawErrors.trim().length > 0) {
    return [rawErrors.trim()];
  }
  return [];
}

async function fetchLiveFromApiFootball(
  apiKey: string
): Promise<{ ok: boolean; rateLimited: boolean; matches: CanonicalLiveMatch[] }> {
  try {
    const resp = await fetch("https://v3.football.api-sports.io/fixtures?live=all", {
      headers: {
        "x-apisports-key": apiKey,
        Accept: "application/json",
      },
    });
    if (resp.status === 429) {
      return { ok: false, rateLimited: true, matches: [] };
    }
    if (!resp.ok) {
      return { ok: false, rateLimited: false, matches: [] };
    }
    const payload = (await resp.json()) as {
      errors?: unknown;
      response?: Array<Record<string, any>>;
    };
    const errorMessages = extractApiFootballErrors(payload.errors);
    if (errorMessages.length > 0) {
      const lowerErr = errorMessages.join(" ").toLowerCase();
      const rateLimited =
        lowerErr.includes("limit") ||
        lowerErr.includes("rate") ||
        lowerErr.includes("quota") ||
        lowerErr.includes("requests");
      return { ok: false, rateLimited, matches: [] };
    }
    const items = Array.isArray(payload.response) ? payload.response : [];
    const matches: CanonicalLiveMatch[] = [];

    for (const item of items) {
      const leagueId = Number(item?.league?.id ?? 0);
      const comp = COMP_BY_API_FOOTBALL_ID.get(leagueId);
      if (!comp) continue;

      const fixture = item?.fixture ?? {};
      const teams = item?.teams ?? {};
      const goals = item?.goals ?? {};
      const home = teams?.home ?? {};
      const away = teams?.away ?? {};
      const homeName = String(home?.name ?? "").trim();
      const awayName = String(away?.name ?? "").trim();
      if (!homeName || !awayName) continue;

      const parsedDate = Date.parse(String(fixture?.date ?? ""));
      const kickoffEpochMs = Number.isFinite(parsedDate)
        ? parsedDate
        : typeof fixture?.timestamp === "number"
          ? fixture.timestamp * 1000
          : 0;
      const { status, badge } = mapApiFootballStatus(
        String(fixture?.status?.short ?? ""),
        fixture?.status?.elapsed
      );

      matches.push({
        canonicalId: buildCanonicalId(comp.tournamentId, kickoffEpochMs, homeName, awayName),
        tournamentId: comp.tournamentId,
        tournamentName: comp.tournamentName,
        tournamentRegion: comp.tournamentRegion,
        kickoffEpochMs,
        status,
        liveMinuteOrBadge: badge,
        homeTeamId: String(home?.id ?? ""),
        homeTeamName: homeName,
        homeTeamBadge: String(home?.logo ?? ""),
        homeScore: typeof goals?.home === "number" ? goals.home : null,
        awayTeamId: String(away?.id ?? ""),
        awayTeamName: awayName,
        awayTeamBadge: String(away?.logo ?? ""),
        awayScore: typeof goals?.away === "number" ? goals.away : null,
        apiFootballFixtureId: String(fixture?.id ?? ""),
        espnEventId: "",
      });
    }

    return { ok: true, rateLimited: false, matches };
  } catch {
    return { ok: false, rateLimited: false, matches: [] };
  }
}

function formatEstCompactDate(date: Date): string {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/New_York",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  return formatter.format(date).replace(/-/g, "");
}

async function fetchLiveFromEspnFallback(): Promise<{
  ok: boolean;
  matches: CanonicalLiveMatch[];
}> {
  const now = new Date();
  const todayEst = formatEstCompactDate(now);
  const yesterdayEst = formatEstCompactDate(new Date(now.getTime() - 86_400_000));
  const estDates = Array.from(new Set([yesterdayEst, todayEst]));

  const settled = await Promise.allSettled(
    COMPETITIONS.map(async (comp): Promise<{ ok: boolean; matches: CanonicalLiveMatch[] }> => {
      const seenEventIds = new Set<string>();
      const events: Array<Record<string, any>> = [];
      let anyOk = false;

      for (const compactDate of estDates) {
        const url = `https://site.api.espn.com/apis/site/v2/sports/soccer/${comp.espnSlug}/scoreboard?dates=${compactDate}`;
        const resp = await fetch(url, {
          headers: {
            Accept: "application/json",
            "User-Agent":
              "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
          },
        });
        if (!resp.ok) continue;
        anyOk = true;
        const payload = (await resp.json()) as { events?: Array<Record<string, any>> };
        const dayEvents = Array.isArray(payload.events) ? payload.events : [];
        for (const ev of dayEvents) {
          const evId = String(ev?.id ?? "");
          if (evId && seenEventIds.has(evId)) continue;
          if (evId) seenEventIds.add(evId);
          events.push(ev);
        }
      }
      if (!anyOk) return { ok: false, matches: [] };
      const liveMatches: CanonicalLiveMatch[] = [];

      for (const ev of events) {
        const c0 = Array.isArray(ev?.competitions) ? ev.competitions[0] : null;
        if (!c0) continue;
        const statusObj = c0?.status ?? ev?.status ?? {};
        const statusType = statusObj?.type ?? {};
        const state = String(statusType?.state ?? "").toLowerCase();
        const name = String(statusType?.name ?? "").toUpperCase();
        const shortDetail = String(statusType?.shortDetail ?? "").trim();
        const shortUpper = shortDetail.toUpperCase();
        const displayClock = String(statusObj?.displayClock ?? "").trim();

        const isHalftime = name.includes("HALFTIME") || shortUpper === "HT";
        const isFinished =
          state === "post" ||
          Boolean(statusType?.completed) ||
          name.includes("FINAL") ||
          name.includes("FULL_TIME");
        const isPostponed = name.includes("POSTPONED") || shortUpper === "PPD";
        const isCancelled =
          name.includes("CANCELED") ||
          name.includes("CANCELLED") ||
          shortUpper === "CANC";
        const isInPlay = state === "in" || isHalftime;

        // Emit active live/halftime, finished, postponed, or cancelled matches; skip pre-match/UPCOMING
        if (!isInPlay && !isFinished && !isPostponed && !isCancelled) {
          continue;
        }

        const competitors = Array.isArray(c0?.competitors) ? c0.competitors : [];
        const homeEntry = competitors.find((c: any) => c?.homeAway === "home");
        const awayEntry = competitors.find((c: any) => c?.homeAway === "away");
        if (!homeEntry || !awayEntry) continue;

        const homeTeam = homeEntry?.team ?? {};
        const awayTeam = awayEntry?.team ?? {};
        const homeName = String(
          homeTeam?.shortDisplayName ?? homeTeam?.displayName ?? homeTeam?.name ?? ""
        ).trim();
        const awayName = String(
          awayTeam?.shortDisplayName ?? awayTeam?.displayName ?? awayTeam?.name ?? ""
        ).trim();
        if (!homeName || !awayName) continue;

        const parsedDate = Date.parse(String(c0?.date ?? ev?.date ?? ""));
        const kickoffEpochMs = Number.isFinite(parsedDate) ? parsedDate : 0;
        const parsedHome = Number.parseInt(String(homeEntry?.score ?? ""), 10);
        const parsedAway = Number.parseInt(String(awayEntry?.score ?? ""), 10);

        let canonicalStatus: CanonicalLiveMatch["status"];
        let badge: string;
        if (isPostponed) {
          canonicalStatus = "POSTPONED";
          badge = "PPD";
        } else if (isCancelled) {
          canonicalStatus = "CANCELLED";
          badge = "CANC";
        } else if (isFinished) {
          canonicalStatus = "FINISHED";
          badge = shortUpper.includes("PEN")
            ? "PEN"
            : shortUpper.includes("AET")
              ? "AET"
              : "FT";
        } else if (isHalftime) {
          canonicalStatus = "HALFTIME";
          badge = "HT";
        } else {
          canonicalStatus = "LIVE";
          badge = displayClock || shortDetail || "LIVE";
        }

        liveMatches.push({
          canonicalId: buildCanonicalId(comp.tournamentId, kickoffEpochMs, homeName, awayName),
          tournamentId: comp.tournamentId,
          tournamentName: comp.tournamentName,
          tournamentRegion: comp.tournamentRegion,
          kickoffEpochMs,
          status: canonicalStatus,
          liveMinuteOrBadge: badge,
          homeTeamId: String(homeTeam?.id ?? ""),
          homeTeamName: homeName,
          homeTeamBadge: String(homeTeam?.logo ?? ""),
          homeScore: Number.isNaN(parsedHome) ? null : parsedHome,
          awayTeamId: String(awayTeam?.id ?? ""),
          awayTeamName: awayName,
          awayTeamBadge: String(awayTeam?.logo ?? ""),
          awayScore: Number.isNaN(parsedAway) ? null : parsedAway,
          apiFootballFixtureId: "",
          espnEventId: String(ev?.id ?? ""),
        });
      }
      return { ok: true, matches: liveMatches };
    })
  );

  let anySucceeded = false;
  const deduped = new Map<string, CanonicalLiveMatch>();
  for (const res of settled) {
    if (res.status !== "fulfilled" || !res.value.ok) continue;
    anySucceeded = true;
    for (const match of res.value.matches) {
      if (!deduped.has(match.canonicalId)) {
        deduped.set(match.canonicalId, match);
      }
    }
  }
  return { ok: anySucceeded, matches: Array.from(deduped.values()) };
}

function getUtcDateKey(nowMs: number = Date.now()): string {
  return new Date(nowMs).toISOString().slice(0, 10);
}

function apiFootballQuotaKvKey(nowMs: number = Date.now()): string {
  return `quota:api_football:${getUtcDateKey(nowMs)}`;
}

async function readApiFootballDailyUsage(env: Env, nowMs: number): Promise<number> {
  if (!env.KICKOFF_KV) return 0;
  try {
    const raw = await env.KICKOFF_KV.get(apiFootballQuotaKvKey(nowMs));
    const parsed = Number.parseInt(String(raw ?? "0"), 10);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
  } catch {
    return 0;
  }
}

async function consumeApiFootballDailyBudget(
  env: Env,
  nowMs: number
): Promise<{ allowed: boolean; used: number; limit: number }> {
  const limit = API_FOOTBALL_DAILY_QUOTA_CAP;
  if (!env.KICKOFF_KV) {
    return { allowed: true, used: 0, limit };
  }
  const key = apiFootballQuotaKvKey(nowMs);
  const currentUsed = await readApiFootballDailyUsage(env, nowMs);
  if (currentUsed >= limit) {
    return { allowed: false, used: currentUsed, limit };
  }
  const nextUsed = currentUsed + 1;
  try {
    await env.KICKOFF_KV.put(key, String(nextUsed), { expirationTtl: 172800 });
  } catch {
    // Non-fatal if KV quota counter write temporarily fails
  }
  return { allowed: true, used: nextUsed, limit };
}

async function fetchLiveFromFootballData(
  apiKey: string
): Promise<{ ok: boolean; rateLimited: boolean; matches: CanonicalLiveMatch[] }> {
  try {
    const todayUtc = getUtcDateKey();
    const resp = await fetch(
      `https://api.football-data.org/v4/matches?status=IN_PLAY,PAUSED,FINISHED,POSTPONED&dateFrom=${todayUtc}&dateTo=${todayUtc}`,
      {
        headers: {
          "X-Auth-Token": apiKey,
          Accept: "application/json",
        },
      }
    );
    if (resp.status === 429) {
      return { ok: false, rateLimited: true, matches: [] };
    }
    if (!resp.ok) {
      return { ok: false, rateLimited: false, matches: [] };
    }
    const payload = (await resp.json()) as { matches?: Array<Record<string, any>> };
    const items = Array.isArray(payload.matches) ? payload.matches : [];
    const compById = new Map<string, CompetitionDef>(
      COMPETITIONS.map((c) => [c.tournamentId, c])
    );
    const matches: CanonicalLiveMatch[] = [];

    for (const item of items) {
      const code = String(item?.competition?.code ?? "").toUpperCase();
      const tournamentId = FOOTBALL_DATA_CODE_TO_TOURNAMENT[code];
      if (!tournamentId) continue;
      const comp = compById.get(tournamentId);
      if (!comp) continue;

      const homeName = String(item?.homeTeam?.shortName ?? item?.homeTeam?.name ?? "").trim();
      const awayName = String(item?.awayTeam?.shortName ?? item?.awayTeam?.name ?? "").trim();
      if (!homeName || !awayName) continue;

      const parsedDate = Date.parse(String(item?.utcDate ?? ""));
      const kickoffEpochMs = Number.isFinite(parsedDate) ? parsedDate : 0;
      const rawStatus = String(item?.status ?? "").toUpperCase();
      const fullTime = item?.score?.fullTime ?? {};
      const minute = typeof item?.minute === "number" && item.minute > 0 ? `${item.minute}'` : "";

      let status: CanonicalLiveMatch["status"];
      let liveMinuteOrBadge: string;
      if (rawStatus === "FINISHED") {
        status = "FINISHED";
        liveMinuteOrBadge = "FT";
      } else if (rawStatus === "POSTPONED") {
        status = "POSTPONED";
        liveMinuteOrBadge = "PPD";
      } else if (rawStatus === "PAUSED") {
        status = "HALFTIME";
        liveMinuteOrBadge = "HT";
      } else {
        status = "LIVE";
        liveMinuteOrBadge = minute || "LIVE";
      }

      matches.push({
        canonicalId: buildCanonicalId(comp.tournamentId, kickoffEpochMs, homeName, awayName),
        tournamentId: comp.tournamentId,
        tournamentName: comp.tournamentName,
        tournamentRegion: comp.tournamentRegion,
        kickoffEpochMs,
        status,
        liveMinuteOrBadge,
        homeTeamId: String(item?.homeTeam?.id ?? ""),
        homeTeamName: homeName,
        homeTeamBadge: String(item?.homeTeam?.crest ?? ""),
        homeScore: typeof fullTime?.home === "number" ? fullTime.home : null,
        awayTeamId: String(item?.awayTeam?.id ?? ""),
        awayTeamName: awayName,
        awayTeamBadge: String(item?.awayTeam?.crest ?? ""),
        awayScore: typeof fullTime?.away === "number" ? fullTime.away : null,
        apiFootballFixtureId: "",
        espnEventId: "",
      });
    }

    return { ok: true, rateLimited: false, matches };
  } catch {
    return { ok: false, rateLimited: false, matches: [] };
  }
}

function isStaleLiveMatch(m: CanonicalLiveMatch, nowMs: number): boolean {
  return (
    (m.status === "LIVE" || m.status === "HALFTIME") &&
    m.kickoffEpochMs > 0 &&
    nowMs - m.kickoffEpochMs > STALE_LIVE_MAX_AGE_MS &&
    !/\b(ET|PEN)\b/i.test(m.liveMinuteOrBadge)
  );
}

function mergeProviderMatchNonRegressing(
  existing: CanonicalLiveMatch,
  incoming: CanonicalLiveMatch,
  preferIncomingLiveState: boolean
): CanonicalLiveMatch {
  // Never let LIVE/HALFTIME/UPCOMING regress an existing FINISHED match
  if (existing.status === "FINISHED" && incoming.status !== "FINISHED") {
    return {
      ...existing,
      apiFootballFixtureId: existing.apiFootballFixtureId || incoming.apiFootballFixtureId,
      espnEventId: existing.espnEventId || incoming.espnEventId,
      homeTeamBadge: existing.homeTeamBadge || incoming.homeTeamBadge,
      awayTeamBadge: existing.awayTeamBadge || incoming.awayTeamBadge,
    };
  }

  // Always promote existing to FINISHED if the incoming provider reports FINISHED
  if (incoming.status === "FINISHED" && existing.status !== "FINISHED") {
    return {
      ...existing,
      status: "FINISHED",
      liveMinuteOrBadge: incoming.liveMinuteOrBadge || "FT",
      homeScore: incoming.homeScore ?? existing.homeScore,
      awayScore: incoming.awayScore ?? existing.awayScore,
      apiFootballFixtureId: incoming.apiFootballFixtureId || existing.apiFootballFixtureId,
      espnEventId: existing.espnEventId || incoming.espnEventId,
      homeTeamBadge: existing.homeTeamBadge || incoming.homeTeamBadge,
      awayTeamBadge: existing.awayTeamBadge || incoming.awayTeamBadge,
    };
  }

  if (preferIncomingLiveState) {
    return {
      ...incoming,
      espnEventId: existing.espnEventId || incoming.espnEventId,
      homeTeamBadge: incoming.homeTeamBadge || existing.homeTeamBadge,
      awayTeamBadge: incoming.awayTeamBadge || existing.awayTeamBadge,
    };
  }

  return {
    ...existing,
    homeScore: incoming.homeScore ?? existing.homeScore,
    awayScore: incoming.awayScore ?? existing.awayScore,
    liveMinuteOrBadge:
      existing.liveMinuteOrBadge && existing.liveMinuteOrBadge !== "LIVE"
        ? existing.liveMinuteOrBadge
        : incoming.liveMinuteOrBadge,
  };
}

async function aggregateMultiProviderLiveMatches(
  env: Env,
  nowMs: number
): Promise<{
  upstreamOk: boolean;
  sourceProvider: string;
  matches: CanonicalLiveMatch[];
  providerStatus: Record<string, ProviderRunStatus>;
  quotaBudget: QuotaBudgetSnapshot;
}> {
  const providerStatus: Record<string, ProviderRunStatus> = {};
  const merged = new Map<string, CanonicalLiveMatch>();

  // 1. Keyless ESPN primary fetch — API-Football shared-IP suspensions NEVER take down live.json
  const espnResult = await fetchLiveFromEspnFallback();
  providerStatus.espn_soccer = {
    status: espnResult.ok ? "healthy" : "degraded",
    matchCount: espnResult.matches.length,
  };
  for (const m of espnResult.matches) {
    if (isStaleLiveMatch(m, nowMs)) continue;
    merged.set(m.canonicalId, m);
  }

  // 2. Optional Football-Data v4 live enrichment (never logs raw keys)
  let footballDataOk = false;
  if (isUsableSecret(env.FOOTBALL_DATA_KEY)) {
    const fdResult = await fetchLiveFromFootballData(env.FOOTBALL_DATA_KEY!.trim());
    footballDataOk = fdResult.ok;
    providerStatus.football_data = {
      status: fdResult.ok ? "healthy" : fdResult.rateLimited ? "rate_limited" : "degraded",
      matchCount: fdResult.matches.length,
      rateLimited: fdResult.rateLimited,
    };
    for (const m of fdResult.matches) {
      if (isStaleLiveMatch(m, nowMs)) continue;
      const existing = merged.get(m.canonicalId);
      if (!existing) {
        merged.set(m.canonicalId, m);
      } else {
        merged.set(m.canonicalId, mergeProviderMatchNonRegressing(existing, m, false));
      }
    }
  } else {
    providerStatus.football_data = { status: "unconfigured", matchCount: 0 };
  }

  // 3. Optional API-Football v3 enrichment guarded by UTC-day KV quota cap (85/day)
  let apiFootballOk = false;
  let quotaUsed = await readApiFootballDailyUsage(env, nowMs);
  if (isUsableSecret(env.API_FOOTBALL_KEY)) {
    const budget = await consumeApiFootballDailyBudget(env, nowMs);
    quotaUsed = budget.used;
    if (!budget.allowed) {
      providerStatus.api_football = {
        status: "budget_capped",
        matchCount: 0,
        rateLimited: true,
      };
    } else {
      const apiResult = await fetchLiveFromApiFootball(env.API_FOOTBALL_KEY!.trim());
      apiFootballOk = apiResult.ok;
      providerStatus.api_football = {
        status: apiResult.ok ? "healthy" : apiResult.rateLimited ? "rate_limited" : "degraded",
        matchCount: apiResult.matches.length,
        rateLimited: apiResult.rateLimited,
      };
      for (const m of apiResult.matches) {
        if (isStaleLiveMatch(m, nowMs)) continue;
        const existing = merged.get(m.canonicalId);
        if (!existing) {
          merged.set(m.canonicalId, m);
        } else {
          merged.set(m.canonicalId, mergeProviderMatchNonRegressing(existing, m, true));
        }
      }
    }
  } else {
    providerStatus.api_football = { status: "unconfigured", matchCount: 0 };
  }

  const upstreamOk = espnResult.ok || footballDataOk || apiFootballOk;
  const sourceProvider = apiFootballOk
    ? "multi_provider_kv"
    : footballDataOk
      ? "espn_football_data"
      : "espn_soccer";

  return {
    upstreamOk,
    sourceProvider,
    matches: Array.from(merged.values()),
    providerStatus,
    quotaBudget: {
      utcDate: getUtcDateKey(nowMs),
      apiFootballUsed: quotaUsed,
      apiFootballLimit: API_FOOTBALL_DAILY_QUOTA_CAP,
    },
  };
}

async function runScheduledAggregation(
  _event: ScheduledEvent,
  env: Env
): Promise<void> {
  if (!env.KICKOFF_KV) {
    return;
  }

  const nowMs = Date.now();
  const agg = await aggregateMultiProviderLiveMatches(env, nowMs);

  let existingLive: StoredLivePayload | null = null;
  try {
    const rawExisting = await env.KICKOFF_KV.get(KV_LIVE_KEY);
    if (rawExisting) {
      existingLive = JSON.parse(rawExisting) as StoredLivePayload;
    }
  } catch {
    existingLive = null;
  }

  // Non-empty guard: never overwrite non-empty last-good live:v1 with empty matches on degraded errors
  let finalMatches = agg.matches;
  let finalStale = !agg.upstreamOk;
  let finalSourceProvider = agg.sourceProvider;
  if (
    finalMatches.length === 0 &&
    !agg.upstreamOk &&
    existingLive &&
    Array.isArray(existingLive.matches) &&
    existingLive.matches.length > 0
  ) {
    finalMatches = existingLive.matches;
    finalStale = true;
    finalSourceProvider = existingLive.sourceProvider || agg.sourceProvider;
  }

  const contentForEtag = JSON.stringify({
    sourceProvider: finalSourceProvider,
    stale: finalStale,
    matches: finalMatches,
  });
  const liveEtag = await computeWeakEtag(contentForEtag);

  const livePayload: StoredLivePayload = {
    schemaVersion: 1,
    generatedAtEpochMs: nowMs,
    sourceProvider: finalSourceProvider,
    stale: finalStale,
    etag: liveEtag,
    providerStatus: agg.providerStatus,
    quotaBudget: agg.quotaBudget,
    matches: finalMatches,
  };

  const prevLiveAgeMs = existingLive
    ? nowMs - (existingLive.generatedAtEpochMs || 0)
    : Number.POSITIVE_INFINITY;
  const hasActiveLiveMatches = finalMatches.some(
    (m) => m.status === "LIVE" || m.status === "HALFTIME"
  );
  const activeLiveMatchCount = finalMatches.filter(
    (m) => m.status === "LIVE" || m.status === "HALFTIME"
  ).length;
  const shouldWriteLive =
    !existingLive ||
    existingLive.etag !== liveEtag ||
    hasActiveLiveMatches ||
    prevLiveAgeMs >= KV_IDLE_LIVE_WRITE_MIN_INTERVAL_MS;

  if (shouldWriteLive) {
    await env.KICKOFF_KV.put(KV_LIVE_KEY, JSON.stringify(livePayload));
  }

  let existingHealth: StoredHealthPayload | null = null;
  try {
    const rawHealth = await env.KICKOFF_KV.get(KV_HEALTH_KEY);
    if (rawHealth) {
      existingHealth = JSON.parse(rawHealth) as StoredHealthPayload;
    }
  } catch {
    existingHealth = null;
  }

  const healthBodySeed = JSON.stringify({
    providerStatus: agg.providerStatus,
    stale: finalStale,
    liveMatchCount: activeLiveMatchCount,
    apiFootballUsed: agg.quotaBudget.apiFootballUsed,
  });
  const healthEtag = await computeWeakEtag(healthBodySeed);
  const prevHealthAgeMs = existingHealth
    ? nowMs - (existingHealth.generatedAtEpochMs || 0)
    : Number.POSITIVE_INFINITY;

  if (
    !existingHealth ||
    existingHealth.etag !== healthEtag ||
    prevHealthAgeMs >= KV_HEALTH_WRITE_MIN_INTERVAL_MS
  ) {
    const healthPayload: StoredHealthPayload = {
      ok: true,
      version: "Va4",
      kvBound: true,
      generatedAtEpochMs: nowMs,
      etag: healthEtag,
      providersConfigured: {
        apiFootball: isUsableSecret(env.API_FOOTBALL_KEY),
        footballData: isUsableSecret(env.FOOTBALL_DATA_KEY),
      },
      providerStatus: agg.providerStatus,
      quotaBudget: agg.quotaBudget,
      liveMatchCount: activeLiveMatchCount,
      stale: finalStale,
    };
    await env.KICKOFF_KV.put(KV_HEALTH_KEY, JSON.stringify(healthPayload));
  }
}

const LAST_GOOD_LIVE_TTL_SECONDS = 900;

async function handleLiveRequest(
  request: Request,
  env: Env,
  ctx: ExecutionContext
): Promise<Response> {
  const clientIfNoneMatch = request.headers.get("If-None-Match")?.trim();

  // 1. KV-first zero-upstream-call fast path: serve pre-aggregated "live:v1" when < 10 min fresh
  if (env.KICKOFF_KV) {
    try {
      const rawKvLive = await env.KICKOFF_KV.get(KV_LIVE_KEY);
      if (rawKvLive) {
        const kvPayload = JSON.parse(rawKvLive) as StoredLivePayload;
        const ageMs = Date.now() - Number(kvPayload.generatedAtEpochMs ?? 0);
        if (ageMs >= 0 && ageMs < KV_LIVE_FRESHNESS_MS) {
          const kvEtag = kvPayload.etag || (await computeWeakEtag(rawKvLive));
          if (clientIfNoneMatch && clientIfNoneMatch === kvEtag) {
            return new Response(null, {
              status: 304,
              headers: {
                ETag: kvEtag,
                "Cache-Control": `public, max-age=${LIVE_CACHE_TTL_SECONDS}, s-maxage=${LIVE_CACHE_TTL_SECONDS}`,
                "X-SetPlay-Edge-Cache": "KV-HIT-304",
              },
            });
          }
          return new Response(rawKvLive, {
            status: 200,
            headers: {
              "Content-Type": "application/json; charset=utf-8",
              "Cache-Control": `public, max-age=${LIVE_CACHE_TTL_SECONDS}, s-maxage=${LIVE_CACHE_TTL_SECONDS}`,
              ETag: kvEtag,
              "X-SetPlay-Edge-Cache": "KV-HIT",
            },
          });
        }
      }
    } catch {
      // Fall through cleanly to caches.default path if KV read fails
    }
  }

  const cache = caches.default;
  const cacheKey = new Request(new URL("/v1/live", request.url).toString(), {
    method: "GET",
  });
  const lastGoodCacheKey = new Request(
    new URL("/v1/live?last_good=1", request.url).toString(),
    { method: "GET" }
  );

  const cached = await cache.match(cacheKey);
  if (cached) {
    const cachedEtag = cached.headers.get("ETag")?.trim();
    if (clientIfNoneMatch && cachedEtag && clientIfNoneMatch === cachedEtag) {
      return new Response(null, {
        status: 304,
        headers: {
          ETag: cachedEtag,
          "Cache-Control": `public, max-age=${LIVE_CACHE_TTL_SECONDS}, s-maxage=${LIVE_CACHE_TTL_SECONDS}`,
          "X-SetPlay-Edge-Cache": "HIT-304",
        },
      });
    }
    const clonedHeaders = new Headers(cached.headers);
    clonedHeaders.set("X-SetPlay-Edge-Cache", "HIT");
    return new Response(cached.body, { status: cached.status, headers: clonedHeaders });
  }

  let sourceProvider = "espn_soccer";
  let matches: CanonicalLiveMatch[] = [];
  let upstreamOk = false;

  if (isUsableSecret(env.API_FOOTBALL_KEY)) {
    const apiResult = await fetchLiveFromApiFootball(env.API_FOOTBALL_KEY!.trim());
    if (apiResult.ok) {
      sourceProvider = "api_football";
      matches = apiResult.matches;
      upstreamOk = true;
    } else {
      const espnResult = await fetchLiveFromEspnFallback();
      matches = espnResult.matches;
      sourceProvider = "espn_soccer";
      upstreamOk = espnResult.ok;
    }
  } else {
    const espnResult = await fetchLiveFromEspnFallback();
    matches = espnResult.matches;
    sourceProvider = "espn_soccer";
    upstreamOk = espnResult.ok;
  }

  // Empty-cache overwrite guard: if upstream fetch failed/degraded and returned zero matches,
  // serve any existing last-good non-empty cached snapshot with "stale": true instead of
  // overwriting caches.default with an empty array.
  if (matches.length === 0 && !upstreamOk) {
    const lastGoodCached = await cache.match(lastGoodCacheKey);
    if (lastGoodCached) {
      try {
        const lastGoodJson = (await lastGoodCached.clone().json()) as {
          schemaVersion?: number;
          generatedAtEpochMs?: number;
          sourceProvider?: string;
          matches?: CanonicalLiveMatch[];
        };
        if (Array.isArray(lastGoodJson.matches) && lastGoodJson.matches.length > 0) {
          const staleBody = JSON.stringify({
            schemaVersion: lastGoodJson.schemaVersion ?? 1,
            generatedAtEpochMs: lastGoodJson.generatedAtEpochMs ?? Date.now(),
            sourceProvider: lastGoodJson.sourceProvider ?? sourceProvider,
            stale: true,
            matches: lastGoodJson.matches,
          });
          const staleEtag = await computeWeakEtag(staleBody);
          return new Response(staleBody, {
            status: 200,
            headers: {
              "Content-Type": "application/json; charset=utf-8",
              "Cache-Control": "public, max-age=15, s-maxage=15",
              ETag: staleEtag,
              "X-SetPlay-Edge-Cache": "STALE-FALLBACK",
            },
          });
        }
      } catch {
        // Fall through to degraded empty payload if last-good snapshot was unreadable
      }
    }
  }

  const body = JSON.stringify({
    schemaVersion: 1,
    generatedAtEpochMs: Date.now(),
    sourceProvider,
    stale: !upstreamOk,
    matches,
  });
  const etag = await computeWeakEtag(body);

  const responseHeaders = {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": `public, max-age=${LIVE_CACHE_TTL_SECONDS}, s-maxage=${LIVE_CACHE_TTL_SECONDS}`,
    ETag: etag,
    "X-SetPlay-Edge-Cache": "MISS",
  };

  const responseToCache = new Response(body, { status: 200, headers: responseHeaders });
  if (upstreamOk || matches.length > 0) {
    ctx.waitUntil(cache.put(cacheKey, responseToCache.clone()));
  }
  if (upstreamOk && matches.length > 0) {
    const lastGoodResponse = new Response(body, {
      status: 200,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": `public, max-age=${LAST_GOOD_LIVE_TTL_SECONDS}, s-maxage=${LAST_GOOD_LIVE_TTL_SECONDS}`,
        ETag: etag,
      },
    });
    ctx.waitUntil(cache.put(lastGoodCacheKey, lastGoodResponse));
  }

  if (clientIfNoneMatch && clientIfNoneMatch === etag) {
    return new Response(null, {
      status: 304,
      headers: {
        ETag: etag,
        "Cache-Control": responseHeaders["Cache-Control"],
        "X-SetPlay-Edge-Cache": "MISS-304",
      },
    });
  }

  return responseToCache;
}

async function handleScheduleRequest(
  request: Request,
  ctx: ExecutionContext
): Promise<Response> {
  const cache = caches.default;
  const cacheKey = new Request(new URL("/v1/schedule", request.url).toString(), {
    method: "GET",
  });
  const clientIfNoneMatch = request.headers.get("If-None-Match")?.trim();

  const cached = await cache.match(cacheKey);
  if (cached) {
    const cachedEtag = cached.headers.get("ETag")?.trim();
    if (clientIfNoneMatch && cachedEtag && clientIfNoneMatch === cachedEtag) {
      return new Response(null, {
        status: 304,
        headers: {
          ETag: cachedEtag,
          "Cache-Control": `public, max-age=${SCHEDULE_CACHE_TTL_SECONDS}, s-maxage=${SCHEDULE_CACHE_TTL_SECONDS}`,
        },
      });
    }
    return cached;
  }

  const upstream = await fetch(STATIC_SCHEDULE_URL, {
    headers: { Accept: "application/json" },
  });
  if (!upstream.ok) {
    return new Response(
      JSON.stringify({ ok: false, error: "Upstream schedule snapshot unavailable" }),
      {
        status: upstream.status === 404 ? 404 : 502,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      }
    );
  }

  const body = await upstream.text();
  const etag = upstream.headers.get("ETag")?.trim() || (await computeWeakEtag(body));
  const response = new Response(body, {
    status: 200,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": `public, max-age=${SCHEDULE_CACHE_TTL_SECONDS}, s-maxage=${SCHEDULE_CACHE_TTL_SECONDS}`,
      ETag: etag,
    },
  });
  ctx.waitUntil(cache.put(cacheKey, response.clone()));

  if (clientIfNoneMatch && clientIfNoneMatch === etag) {
    return new Response(null, {
      status: 304,
      headers: {
        ETag: etag,
        "Cache-Control": `public, max-age=${SCHEDULE_CACHE_TTL_SECONDS}, s-maxage=${SCHEDULE_CACHE_TTL_SECONDS}`,
      },
    });
  }
  return response;
}

async function handleHealthRequest(request: Request, env: Env): Promise<Response> {
  const clientIfNoneMatch = request.headers.get("If-None-Match")?.trim();

  if (env.KICKOFF_KV) {
    try {
      const rawKvHealth = await env.KICKOFF_KV.get(KV_HEALTH_KEY);
      if (rawKvHealth) {
        const parsed = JSON.parse(rawKvHealth) as StoredHealthPayload;
        const etag = parsed.etag || (await computeWeakEtag(rawKvHealth));
        if (clientIfNoneMatch && clientIfNoneMatch === etag) {
          return new Response(null, {
            status: 304,
            headers: {
              ETag: etag,
              "Cache-Control": "public, max-age=30, s-maxage=30",
              "X-SetPlay-Edge-Cache": "KV-HIT-304",
            },
          });
        }
        return new Response(rawKvHealth, {
          status: 200,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "public, max-age=30, s-maxage=30",
            ETag: etag,
            "X-SetPlay-Edge-Cache": "KV-HIT",
          },
        });
      }
    } catch {
      // Fall through cleanly to direct readiness payload
    }
  }

  return new Response(
    JSON.stringify({
      ok: true,
      version: "Va4",
      kvBound: Boolean(env.KICKOFF_KV),
      providersConfigured: {
        apiFootball: isUsableSecret(env.API_FOOTBALL_KEY),
        footballData: isUsableSecret(env.FOOTBALL_DATA_KEY),
      },
      quotaBudget: {
        utcDate: getUtcDateKey(Date.now()),
        apiFootballUsed: await readApiFootballDailyUsage(env, Date.now()),
        apiFootballLimit: API_FOOTBALL_DAILY_QUOTA_CAP,
      },
      timestampMs: Date.now(),
    }),
    {
      status: 200,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": "no-store",
      },
    }
  );
}

export default {
  async scheduled(
    event: ScheduledEvent,
    env: Env,
    ctx: ExecutionContext
  ): Promise<void> {
    ctx.waitUntil(runScheduledAggregation(event, env));
  },

  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    if (request.method !== "GET") {
      return new Response(JSON.stringify({ ok: false, error: "Method Not Allowed" }), {
        status: 405,
        headers: {
          Allow: "GET",
          "Content-Type": "application/json; charset=utf-8",
        },
      });
    }

    const url = new URL(request.url);
    switch (url.pathname) {
      case "/v1/health":
        return handleHealthRequest(request, env);

      case "/v1/live":
        return handleLiveRequest(request, env, ctx);

      case "/v1/schedule":
        return handleScheduleRequest(request, ctx);

      default:
        return new Response(JSON.stringify({ ok: false, error: "Not Found" }), {
          status: 404,
          headers: { "Content-Type": "application/json; charset=utf-8" },
        });
    }
  },
};
