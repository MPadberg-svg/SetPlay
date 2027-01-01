package com.example.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.pow

enum class MatchCenterTab(val title: String) {
    SUMMARY("Summary"),
    LINEUPS("Lineups"),
    STATS("Stats"),
    H2H_TABLE("H2H / Table"),
    TV_GUIDE("TV Guide")
}

enum class MatchEventType {
    GOAL,
    PENALTY_GOAL,
    OWN_GOAL,
    YELLOW_CARD,
    RED_CARD,
    SUBSTITUTION,
    VAR_DECISION
}

enum class MatchTeamSide {
    HOME,
    AWAY
}

data class MatchTimelineEvent(
    val id: String,
    val minute: Int,
    val minuteLabel: String,      // e.g. "23'", "45+2'", "78'", or "" when minute is unknown
    val halfLabel: String,        // "1ST HALF", "2ND HALF", or "" when minute/half is unknown
    val teamSide: MatchTeamSide,
    val eventType: MatchEventType,
    val primaryPlayer: String,    // Scorer, carded player, or player subbed IN
    val secondaryPlayer: String = "", // Assist provider or player subbed OUT
    val runningScore: String = "",    // e.g. "1 - 0" (only when trustworthy)
    val detailNote: String = "",      // e.g. "Left-footed shot", "Penalty", "Tactical foul"
    val isTeamSideConfirmed: Boolean = true
)

object PlayerStatKeys {
    const val RATING = "rating"
    const val MINUTES = "minutes"
    const val SHOTS_TOTAL = "shots_total"
    const val SHOTS_ON_TARGET = "shots_on_target"
    const val XG = "xg"
    const val XGOT = "xgot"
    const val PASSES_ACCURATE = "passes_accurate"
    const val PASSES_TOTAL = "passes_total"
    const val PASS_ACCURACY_PCT = "pass_accuracy_pct"
    const val TOUCHES = "touches"
    const val DUELS_WON = "duels_won"
    const val SAVES = "saves"
}

data class PitchPlayerNode(
    val playerId: String,
    val name: String,
    val shortName: String,
    val jerseyNumber: Int,
    val positionCode: String,     // GK, RB, CB, LB, CDM, CM, CAM, RW, LW, ST
    val rowIndex: Int,            // 0 = GK, 1 = DEF, 2 = MID, 3 = AM/WING, 4 = FWD
    val colIndex: Int,            // 0-based index within the tactical line
    val colCountInRow: Int,       // Total players in that tactical line
    val rating: Double,           // 365Scores-style live/final rating (e.g. 7.8)
    val goals: Int = 0,
    val assists: Int = 0,
    val hasYellowCard: Boolean = false,
    val hasRedCard: Boolean = false,
    val subbedOffMinute: String? = null,
    val subbedOnMinute: String? = null,
    val photoUrl: String = "",
    val isMvp: Boolean = false,
    val isCaptain: Boolean = false,
    val minutesPlayed: Int = 0,
    val shotsTotal: Int = 0,
    val shotsOnTarget: Int = 0,
    val expectedGoals: Double = 0.0,
    val expectedGoalsOnTarget: Double = 0.0,
    val passesAccurate: Int = 0,
    val passesTotal: Int = 0,
    val touches: Int = 0,
    val duelsWon: Int = 0,
    val saves: Int = 0,
    val passAccuracyPct: Int? = null,
    val availableStats: Set<String> = emptySet()
) {
    /**
     * Distinguishes explicitly supplied provider statistics (including genuine zeros)
     * from unavailable fields, while keeping legacy direct-constructed nodes compatible.
     */
    fun hasStat(key: String): Boolean {
        if (key in availableStats) return true
        if (availableStats.isNotEmpty()) return false
        return when (key) {
            PlayerStatKeys.RATING -> rating > 0.0
            PlayerStatKeys.MINUTES -> minutesPlayed > 0
            PlayerStatKeys.SHOTS_TOTAL -> shotsTotal > 0
            PlayerStatKeys.SHOTS_ON_TARGET -> shotsOnTarget > 0
            PlayerStatKeys.XG -> expectedGoals > 0.0
            PlayerStatKeys.XGOT -> expectedGoalsOnTarget > 0.0
            PlayerStatKeys.PASSES_ACCURATE -> passesAccurate > 0 && (passesTotal <= 0 || passesAccurate <= passesTotal)
            PlayerStatKeys.PASSES_TOTAL -> passesTotal > 0
            PlayerStatKeys.PASS_ACCURACY_PCT -> passAccuracyPct != null
            PlayerStatKeys.TOUCHES -> touches > 0
            PlayerStatKeys.DUELS_WON -> duelsWon > 0
            PlayerStatKeys.SAVES -> saves > 0
            else -> false
        }
    }
}

data class CachedMatchDossier(
    val timestampMs: Long,
    val matchScoreSignature: String,
    val dossier: MatchFullDossier
)

data class MissingPlayerItem(
    val playerName: String,
    val teamSide: MatchTeamSide,
    val positionCode: String,
    val reason: String,           // e.g. "Muscle Injury", "Suspended (Yellow Card Accumulation)"
    val statusBadge: String       // "OUT" or "DOUBTFUL"
)

enum class LineupAvailability {
    OFFICIAL,
    UNCONFIRMED,
    UNAVAILABLE
}

enum class LineupStatus {
    CONFIRMED,
    PREDICTED,
    PROBABLE_SQUAD,
    UNAVAILABLE
}

enum class ChannelConfidence {
    CONFIRMED,
    INFERRED,
    USER_PLAYLIST
}

data class MatchLineupsData(
    val isConfirmed: Boolean,     // true = "CONFIRMED XI", false = "UNCONFIRMED" or "UNAVAILABLE"
    val homeFormation: String,    // e.g. "4-3-3" or "" when upstream formation is absent
    val awayFormation: String,    // e.g. "4-2-3-1" or "" when upstream formation is absent
    val homeCoach: String,
    val awayCoach: String,
    val homeStartingXI: List<PitchPlayerNode>,
    val awayStartingXI: List<PitchPlayerNode>,
    val homeBench: List<PitchPlayerNode>,
    val awayBench: List<PitchPlayerNode>,
    val missingPlayers: List<MissingPlayerItem>,
    val homeAvgRating: Double = 0.0,
    val awayAvgRating: Double = 0.0,
    val lineupStatusHeadline: String = "Lineups not published yet",
    val lineupStatusSubtext: String = "Official starting XIs typically arrive 45-60 minutes before kickoff.",
    val ratingSourceLabel: String = "",
    val availability: LineupAvailability = if (isConfirmed) {
        LineupAvailability.OFFICIAL
    } else if (homeStartingXI.isNotEmpty() || awayStartingXI.isNotEmpty()) {
        LineupAvailability.UNCONFIRMED
    } else {
        LineupAvailability.UNAVAILABLE
    },
    val lineupStatus: LineupStatus = when {
        isConfirmed -> LineupStatus.CONFIRMED
        availability == LineupAvailability.UNAVAILABLE -> LineupStatus.UNAVAILABLE
        homeStartingXI.isNotEmpty() || awayStartingXI.isNotEmpty() -> LineupStatus.PREDICTED
        else -> LineupStatus.UNAVAILABLE
    }
)

data class MomentumMinutePoint(
    val minute: Int,
    val value: Float // -100f..100f: positive = Home attacking pressure, negative = Away attacking pressure
)

enum class ShotOutcome { GOAL, ON_TARGET_SAVED, OFF_TARGET, BLOCKED, UNKNOWN }

data class MatchShotPoint(
    val id: String,
    val minute: Int,
    val playerName: String,
    val teamSide: MatchTeamSide,
    val outcome: ShotOutcome,
    val xg: Double,
    val xgot: Double = 0.0,
    val normalizedX: Float, // 0.0f..1.0f across pitch width
    val normalizedY: Float, // 0.0f..1.0f distance from goal line
    val hasExplicitXg: Boolean = xg > 0.0,
    val hasExplicitXgot: Boolean = xgot > 0.0,
    val hasExplicitMinute: Boolean = minute > 0
)

enum class StatComparisonKind {
    COUNT_RATIO,
    INDEPENDENT_PERCENTAGE,
    POSSESSION_PERCENTAGE
}

internal enum class ProviderPercentageUnit {
    EXPLICIT_PERCENT_STRING_OR_POINTS,
    CONFIRMED_FRACTIONAL_RATIO,
    AMBIGUOUS_UNIT
}

internal data class NormalizedPercentageResult(
    val percentagePoints: Double,
    val displayText: String,
    val countsCompatible: Boolean = false
)

data class MatchStatComparison(
    val statLabel: String,
    val homeValueText: String,
    val awayValueText: String,
    val homeRatio: Float,         // 0.0f..1.0f genuine proportional ratio (or homePct/100 for independent %)
    val isKeyMetric: Boolean = false,
    val category: String = "Top Stats", // "Top Stats", "Shots & xG", "Passes", "Defense & Duels", "Goalkeeping"
    val homeNumericValue: Double? = null,
    val awayNumericValue: Double? = null,
    val comparisonKind: StatComparisonKind = StatComparisonKind.COUNT_RATIO
)

data class H2HMeetingItem(
    val dateLabel: String,
    val competitionName: String,
    val homeTeamName: String,
    val awayTeamName: String,
    val homeScore: Int,
    val awayScore: Int
)

enum class StandingsProjectionEligibility {
    ELIGIBLE_EXCLUDES_CURRENT_FIXTURE,
    ALREADY_INCLUDED_OR_FINAL,
    UNKNOWN
}

enum class StandingsDisplayMode {
    PUBLISHED,
    PROJECTED
}

data class ResolvedStandingsState(
    val publishedRows: List<LeagueStandingRow>,
    val projectedRows: List<LeagueStandingRow>?,
    val eligibility: StandingsProjectionEligibility,
    val competitionTitle: String = "",
    val groupLabel: String? = null
) {
    val canProjectLive: Boolean
        get() = projectedRows != null && eligibility == StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE

    fun rowsFor(mode: StandingsDisplayMode): List<LeagueStandingRow> =
        if (mode == StandingsDisplayMode.PROJECTED && canProjectLive) projectedRows!! else publishedRows
}

data class LeagueStandingRow(
    val rank: Int,
    val teamName: String,
    val teamBadge: String,
    val played: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val goalDiffFormatted: String,
    val points: Int,
    val formLast5: List<String>,  // e.g. ["W", "W", "D", "L", "W"]
    val isHomeTeam: Boolean = false,
    val isAwayTeam: Boolean = false,
    val zoneLabel: String? = null,
    val liveRankDelta: Int = 0,   // +2 = moved up 2 places live, -1 = dropped 1 place live
    val teamId: String = "",
    val isProjected: Boolean = false
)

data class MenaBroadcastChannelInfo(
    val channelName: String,          // Exact MENA channel name e.g. "beIN Sports 1 HD", "Arryadia TNT"
    val providerGroup: String,        // e.g. "beIN Sports MENA", "SNRT / Arryadia (Morocco)"
    val qualityBadge: String,         // "4K UHD", "FHD 1080p", "HD", "TNT"
    val commentaryInfo: String,       // Blank when unverified
    val satelliteInfo: String,        // Blank when unverified
    val isPrimaryBroadcaster: Boolean,
    val confidence: ChannelConfidence = ChannelConfidence.INFERRED,
    val isForeignBackup: Boolean = false
)

data class MatchFullDossier(
    val match: FootballMatch,
    val halfTimeScoreLabel: String,   // e.g. "HT 1 - 0" or "HT 0 - 0"
    val fullTimeScoreLabel: String?,  // e.g. "FT 2 - 1"
    val refereeName: String,
    val attendanceLabel: String,
    val pitchConditionLabel: String,
    val timelineEvents: List<MatchTimelineEvent>,
    val lineups: MatchLineupsData,
    val stats: List<MatchStatComparison>,
    val homeFormLast5: List<String>,
    val awayFormLast5: List<String>,
    val h2hMeetings: List<H2HMeetingItem>,
    val standingsTable: List<LeagueStandingRow>,
    val menaBroadcastGuide: List<MenaBroadcastChannelInfo>,
    val countryZone: UserCountryZone = UserZoneRegistry.getZoneByCode(UserZoneRegistry.DEFAULT_COUNTRY_CODE),
    val seasonTimeMode: SeasonTimeMode = SeasonTimeMode.AUTO,
    val momentumPoints: List<MomentumMinutePoint> = emptyList(),
    val shotMap: List<MatchShotPoint> = emptyList(),
    val matchBuzzInsights: List<String> = emptyList(),
    val standingsProjectionEligibility: StandingsProjectionEligibility = StandingsProjectionEligibility.UNKNOWN,
    val standingsGroupLabel: String? = null,
    val standingsCompetitionName: String = ""
)

/**
 * Multi-source concurrent enricher (`Promise.allSettled` via `supervisorScope`) for the 5-Tab Match Center.
 * Combines live responses from Sofascore API (`api.sofascore.com`), TheSportsDB v1 (`lookuplineup.php`,
 * `lookup_all_players.php`, `lookuptimeline.php`, `lookupeventstats.php`, `lookuptable.php`) and
 * ESPN Soccer Summary API (`/apis/site/v2/sports/soccer/{slug}/summary?event={id}`)
 * with club-accurate tactical formations, player headshots, real-time ratings, HT/FT timelines, stats, H2H, and Country Zone broadcast channel guides.
 */
class MatchCenterEnricher(
    private val httpClient: OkHttpClient,
    private val canAcquireSportsDbPermit: () -> Boolean = { FootballRepository.tryAcquireSharedSportsDbPermit() }
) {
    internal val dossierCache = ConcurrentHashMap<String, CachedMatchDossier>()
    internal val networkFetchInvocationCount = AtomicInteger(0)
    private val teamSquadCache = ConcurrentHashMap<String, List<RawPlayerEntry>>()
    private val apiFootballFixtureCache = ConcurrentHashMap<String, JSONObject>()
    private val apiFootballDayFixturesCache = ConcurrentHashMap<String, org.json.JSONArray>()

    internal fun buildMatchScoreSignature(match: FootballMatch): String =
        "${match.homeScore ?: -1}-${match.awayScore ?: -1}-${match.status}"

    fun buildApiSportsPlayerPhotoUrl(playerId: Long): String =
        Companion.buildApiSportsPlayerPhotoUrl(playerId)

    fun buildSofascorePlayerPhotoUrl(playerId: Long): String =
        Companion.buildSofascorePlayerPhotoUrl(playerId)

    fun build365ScoresAthletePhotoUrl(athleteId: Long): String =
        Companion.build365ScoresAthletePhotoUrl(athleteId)

    suspend fun fetchMatchFullDossier(
        match: FootballMatch,
        forceRefresh: Boolean = false,
        countryZone: UserCountryZone = UserZoneRegistry.getZoneByCode(UserZoneRegistry.DEFAULT_COUNTRY_CODE),
        seasonTimeMode: SeasonTimeMode = SeasonTimeMode.AUTO
    ): MatchFullDossier = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val cacheKey = "${match.matchId}_${countryZone.countryCode}"
        val currentSignature = buildMatchScoreSignature(match)
        val cachedEntry = dossierCache[cacheKey]
        if (!forceRefresh && cachedEntry != null) {
            if ((nowMs - cachedEntry.timestampMs) < DOSSIER_CACHE_TTL_MS &&
                cachedEntry.matchScoreSignature == currentSignature
            ) {
                val localizedCachedMatch = if (cachedEntry.dossier.match.kickoffEpochMs > 0L) {
                    cachedEntry.dossier.match.copy(
                        kickoffTimeFormatted = formatDynamicKickoffTime(
                            cachedEntry.dossier.match.kickoffEpochMs,
                            countryZone,
                            seasonTimeMode
                        )
                    )
                } else {
                    cachedEntry.dossier.match
                }
                return@withContext cachedEntry.dossier.copy(
                    match = localizedCachedMatch,
                    countryZone = countryZone,
                    seasonTimeMode = seasonTimeMode
                )
            } else {
                // Score or status changed (e.g. live goal scored) or TTL expired -> invalidate
                dossierCache.remove(cacheKey)
                val apifId = match.apiFootballFixtureId.ifBlank {
                    if (match.matchId.startsWith("apif_")) match.matchId.removePrefix("apif_") else ""
                }
                if (apifId.isNotBlank()) {
                    apiFootballFixtureCache.remove(apifId)
                }
            }
        }

        networkFetchInvocationCount.incrementAndGet()

        // Fetch 1-call API-Football fixture dossier, live lineup, timeline, stats, Sofascore ratings, and standings in parallel (Promise.allSettled via supervisorScope)
        val tournament = FootballRepository.ALL_TOURNAMENTS.find { it.tournamentId == match.tournamentId }
        val livePayload = supervisorScope {
            val apiFootballDeferred = async {
                runCatching { fetchApiFootballFixtureDossier(match) }.getOrNull()
            }
            val tsdbLineupDeferred = async {
                runCatching {
                    if (match.sportsDbEventId.isNotBlank()) {
                        fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/lookuplineup.php?id=${match.sportsDbEventId}")
                    } else null
                }.getOrNull()
            }
            val tsdbTimelineDeferred = async {
                runCatching {
                    if (match.sportsDbEventId.isNotBlank()) {
                        fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/lookuptimeline.php?id=${match.sportsDbEventId}")
                    } else null
                }.getOrNull()
            }
            val tsdbStatsDeferred = async {
                runCatching {
                    if (match.sportsDbEventId.isNotBlank()) {
                        fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/lookupeventstats.php?id=${match.sportsDbEventId}")
                    } else null
                }.getOrNull()
            }
            val tsdbTableDeferred = async {
                runCatching {
                    val leagueId = tournament?.sportsDbLeagueId.orEmpty()
                    if (leagueId.isNotBlank()) {
                        fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/lookuptable.php?l=$leagueId")
                    } else null
                }.getOrNull()
            }
            val espnSummaryDeferred = async {
                runCatching {
                    var espnId = match.espnEventId.ifBlank {
                        if (match.matchId.startsWith("espn_")) match.matchId.removePrefix("espn_") else ""
                    }
                    if (espnId.isBlank() && tournament != null && tournament.espnSlug.isNotBlank()) {
                        espnId = resolveEspnEventIdFromScoreboard(tournament.espnSlug, match)
                    }
                    if (espnId.isNotBlank() && tournament != null && tournament.espnSlug.isNotBlank()) {
                        fetchTheSportsDbJson("https://site.api.espn.com/apis/site/v2/sports/soccer/${tournament.espnSlug}/summary?event=$espnId")
                    } else null
                }.getOrNull()
            }
            val sofascorePayloadDeferred = async {
                runCatching {
                    fetchSofascoreEventLineupsAndTv(match, countryZone)
                }.getOrNull()
            }
            val tsdbHomeSquadDeferred = async {
                runCatching { fetchTeamSquadFromSportsDb(match.homeTeamName) }.getOrDefault(emptyList())
            }
            val tsdbAwaySquadDeferred = async {
                runCatching { fetchTeamSquadFromSportsDb(match.awayTeamName) }.getOrDefault(emptyList())
            }

            val sofascoreBundle = sofascorePayloadDeferred.await()
            LiveDossierRawPayload(
                tsdbLineupJson = tsdbLineupDeferred.await(),
                tsdbTimelineJson = tsdbTimelineDeferred.await(),
                tsdbStatsJson = tsdbStatsDeferred.await(),
                tsdbTableJson = tsdbTableDeferred.await(),
                espnSummaryJson = espnSummaryDeferred.await(),
                sofascoreLineupsJson = sofascoreBundle?.lineupsJson,
                sofascoreTvChannels = sofascoreBundle?.tvChannels.orEmpty(),
                sofascoreGraphJson = sofascoreBundle?.graphJson,
                sofascoreShotmapJson = sofascoreBundle?.shotmapJson,
                tsdbHomeSquad = tsdbHomeSquadDeferred.await(),
                tsdbAwaySquad = tsdbAwaySquadDeferred.await(),
                apiFootballFixtureJson = apiFootballDeferred.await()
            )
        }

        val built = buildCompleteDossier(match, livePayload, countryZone, seasonTimeMode)
        val enrichedLineups = enrichLineupPlayerPhotosRemotely(
            lineups = built.lineups,
            tsdbHomeSquad = livePayload.tsdbHomeSquad,
            tsdbAwaySquad = livePayload.tsdbAwaySquad
        )
        val finalDossier = built.copy(lineups = enrichedLineups)
        dossierCache[cacheKey] = CachedMatchDossier(
            timestampMs = System.currentTimeMillis(),
            matchScoreSignature = currentSignature,
            dossier = finalDossier
        )
        finalDossier
    }

    internal data class SofascoreEventBundle(
        val lineupsJson: JSONObject? = null,
        val tvChannels: List<String> = emptyList(),
        val graphJson: JSONObject? = null,
        val shotmapJson: JSONObject? = null
    )

    /**
     * Retired (T-035): Sofascore runtime HTTP calls are permanently disabled per provider terms
     * (no public API). Match Center relies on API-Football (when keyed), ESPN summary rosters,
     * TheSportsDB, and honest empty states without sending spoofed headers to api.sofascore.com.
     */
    internal fun fetchSofascoreEventLineupsAndTv(
        match: FootballMatch,
        countryZone: UserCountryZone
    ): SofascoreEventBundle? {
        return null
    }

    /**
     * Queries TheSportsDB for a club's full active roster (`searchteams.php` -> `lookup_all_players.php`)
     * so even when an upcoming match has no published match-day lineup yet, we still have the club's
     * real players, jersey numbers, positions, and high-res player cutouts!
     */
    private fun fetchTeamSquadFromSportsDb(teamName: String): List<RawPlayerEntry> {
        val cleanTeam = teamName.trim().lowercase(Locale.ROOT)
        if (cleanTeam.isBlank()) return emptyList()
        teamSquadCache[cleanTeam]?.let { return it }

        val encoded = java.net.URLEncoder.encode(teamName.trim(), "UTF-8")
        val teamSearchJson = fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/searchteams.php?t=$encoded")
        val teamsArr = teamSearchJson?.optJSONArray("teams") ?: return emptyList()
        var teamId = ""
        for (i in 0 until teamsArr.length()) {
            val t = teamsArr.optJSONObject(i) ?: continue
            if (!t.optString("strSport", "Soccer").equals("Soccer", ignoreCase = true)) continue
            teamId = t.optString("idTeam", "")
            if (teamId.isNotBlank()) break
        }
        if (teamId.isBlank()) return emptyList()

        val playersJson = fetchTheSportsDbJson("${FootballRepository.THESPORTSDB_BASE_URL}/lookup_all_players.php?id=$teamId")
        val playerArr = playersJson?.optJSONArray("player") ?: return emptyList()
        val parsed = mutableListOf<RawPlayerEntry>()
        for (i in 0 until playerArr.length()) {
            val p = playerArr.optJSONObject(i) ?: continue
            val pName = p.optString("strPlayer", "").trim()
            if (pName.isBlank()) continue
            val posRaw = p.optString("strPosition", "Midfielder")
            if (posRaw.contains("Manager", ignoreCase = true) || posRaw.contains("Coach", ignoreCase = true)) continue
            val posAbbr = when {
                posRaw.contains("Goalkeeper", ignoreCase = true) || posRaw.equals("GK", ignoreCase = true) -> "GK"
                posRaw.contains("Back", ignoreCase = true) || posRaw.contains("Defender", ignoreCase = true) || posRaw.contains("Centre-Back", ignoreCase = true) -> "DF"
                posRaw.contains("Midfield", ignoreCase = true) -> "MF"
                else -> "FW"
            }
            val num = p.optString("strNumber", "").trim().toIntOrNull() ?: (i + 1)
            val photo = p.optString("strCutout", "").takeIf { it.startsWith("http") }
                ?: p.optString("strThumb", "").takeIf { it.startsWith("http") }
                ?: p.optString("strRender", "").takeIf { it.startsWith("http") }
                ?: resolveCuratedOrCachedPlayerPhoto(pName, scopeKey = cleanTeam)
            if (photo.isNotBlank()) {
                cachePlayerPhoto(pName, photo, scopeKey = cleanTeam)
            }
            parsed.add(
                RawPlayerEntry(
                    name = pName,
                    jersey = num,
                    positionAbbr = posAbbr,
                    photoUrl = photo
                )
            )
        }
        if (parsed.size >= minCachedSquadSize) {
            cacheTeamSquadEntries(cleanTeam, parsed)
        }
        return parsed
    }

    private val minCachedSquadSize = 5
    private val starterPhotoSearchBudget = 11
    private val benchPhotoSearchBudget = 4

    internal fun cacheTeamSquadEntries(teamName: String, entries: List<RawPlayerEntry>) {
        val cleanTeam = teamName.trim().lowercase(Locale.ROOT)
        if (cleanTeam.isBlank() || entries.size < minCachedSquadSize) return
        teamSquadCache[cleanTeam] = entries
    }

    internal fun getCachedTeamSquad(teamName: String): List<RawPlayerEntry> {
        val cleanTeam = teamName.trim().lowercase(Locale.ROOT)
        if (cleanTeam.isBlank()) return emptyList()
        return teamSquadCache[cleanTeam].orEmpty()
    }

    internal fun normalizePlayerNameForMatch(raw: String): String {
        if (raw.isBlank()) return ""
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("ø", "o", ignoreCase = true)
            .replace("ł", "l", ignoreCase = true)
            .replace("đ", "d", ignoreCase = true)
            .replace("ß", "ss", ignoreCase = true)
            .replace("æ", "ae", ignoreCase = true)
            .replace("œ", "oe", ignoreCase = true)
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractNormalizedLastName(normalizedFullName: String): String {
        val parts = normalizedFullName.split(" ").filter { it.isNotBlank() }
        if (parts.isEmpty()) return ""
        val last = parts.last()
        return if ((last == "junior" || last == "jr") && parts.size >= 2) {
            parts[parts.size - 2]
        } else {
            last
        }
    }

    private fun extractFirstInitial(normalizedFullName: String): Char? {
        val parts = normalizedFullName.split(" ").filter { it.isNotBlank() }
        if (parts.size < 2) return null
        return parts.first().firstOrNull { it.isLetter() }
    }

    internal fun resolvePlayerPhotoFromSquad(
        playerName: String,
        squad: List<RawPlayerEntry>,
        teamScope: String = ""
    ): String {
        if (playerName.isBlank() || squad.isEmpty()) return ""
        val targetNorm = normalizePlayerNameForMatch(playerName)
        if (targetNorm.isBlank()) return ""
        val targetLast = extractNormalizedLastName(targetNorm)
        val targetInitial = extractFirstInitial(targetNorm)
        val withPhotos = squad.filter { it.photoUrl.isNotBlank() }
        if (withPhotos.isEmpty()) return ""

        // 1. Exact normalized full-name match (diacritic-safe)
        withPhotos.firstOrNull { entry ->
            normalizePlayerNameForMatch(entry.name) == targetNorm
        }?.let { matched ->
            cachePlayerPhoto(playerName, matched.photoUrl, scopeKey = teamScope)
            return matched.photoUrl
        }

        // 2. Last-name + first-initial match (e.g. "I. Paixão" -> "Igor Paixao", "P. Højbjerg" -> "Pierre-Emile Hojbjerg")
        if (targetLast.length >= 3 && targetInitial != null) {
            val initialMatches = withPhotos.filter { entry ->
                val entryNorm = normalizePlayerNameForMatch(entry.name)
                val entryLast = extractNormalizedLastName(entryNorm)
                val entryInitial = extractFirstInitial(entryNorm) ?: entryNorm.firstOrNull { it.isLetter() }
                entryLast == targetLast && entryInitial == targetInitial
            }
            if (initialMatches.size == 1) {
                val matched = initialMatches.first()
                cachePlayerPhoto(playerName, matched.photoUrl, scopeKey = teamScope)
                return matched.photoUrl
            }
        }

        // 3. Unambiguous unique last-name match within the club squad
        if (targetLast.length >= 3) {
            val lastNameMatches = withPhotos.filter { entry ->
                val entryNorm = normalizePlayerNameForMatch(entry.name)
                extractNormalizedLastName(entryNorm) == targetLast
            }
            if (lastNameMatches.size == 1) {
                val matched = lastNameMatches.first()
                cachePlayerPhoto(playerName, matched.photoUrl, scopeKey = teamScope)
                return matched.photoUrl
            }
        }

        // 4. Unambiguous full-name containment match (e.g. mononyms / short names like "Vitinha", "Paixao")
        val containmentMatches = withPhotos.filter { entry ->
            val entryNorm = normalizePlayerNameForMatch(entry.name)
            entryNorm.isNotBlank() && (entryNorm.contains(targetNorm) || targetNorm.contains(entryNorm))
        }
        if (containmentMatches.size == 1) {
            val matched = containmentMatches.first()
            cachePlayerPhoto(playerName, matched.photoUrl, scopeKey = teamScope)
            return matched.photoUrl
        }

        return ""
    }

    private fun resolveEspnEventIdFromScoreboard(espnSlug: String, match: FootballMatch): String {
        val dateParam = runCatching {
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Casablanca"))
            cal.add(java.util.Calendar.DAY_OF_YEAR, match.dayTab.dayOffset)
            java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("Africa/Casablanca")
            }.format(cal.time)
        }.getOrDefault("")
        val url = if (dateParam.length == 8) {
            "https://site.api.espn.com/apis/site/v2/sports/soccer/$espnSlug/scoreboard?dates=$dateParam"
        } else {
            "https://site.api.espn.com/apis/site/v2/sports/soccer/$espnSlug/scoreboard"
        }
        val sbJson = runCatching { fetchTheSportsDbJson(url) }.getOrNull() ?: return ""
        val events = sbJson.optJSONArray("events") ?: return ""
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val competitors = comp.optJSONArray("competitors") ?: continue
            var hName = ""
            var aName = ""
            for (j in 0 until competitors.length()) {
                val c = competitors.optJSONObject(j) ?: continue
                val tName = c.optJSONObject("team")?.let {
                    it.optString("displayName", it.optString("shortDisplayName", it.optString("name", "")))
                }.orEmpty()
                if (c.optString("homeAway") == "home") hName = tName
                if (c.optString("homeAway") == "away") aName = tName
            }
            if (hName.isNotBlank() && aName.isNotBlank() &&
                FootballRepository.areSameClubNames(hName, match.homeTeamName) &&
                FootballRepository.areSameClubNames(aName, match.awayTeamName)
            ) {
                return ev.optString("id", "")
            }
        }
        return ""
    }

    private fun isReliableNonSofascorePhoto(url: String): Boolean {
        return url.contains("media.api-sports.io", ignoreCase = true) ||
            url.contains("thesportsdb.com", ignoreCase = true) ||
            url.contains("a.espncdn.com", ignoreCase = true) ||
            url.contains("imagecache.365scores.com", ignoreCase = true)
    }

    private fun isTopTierCutoutPhoto(url: String): Boolean {
        return url.contains("media.api-sports.io", ignoreCase = true) ||
            url.contains("thesportsdb.com", ignoreCase = true)
    }

    internal suspend fun enrichLineupPlayerPhotosRemotely(
        lineups: MatchLineupsData,
        tsdbHomeSquad: List<RawPlayerEntry> = emptyList(),
        tsdbAwaySquad: List<RawPlayerEntry> = emptyList(),
        sportsDbPhotoFetcher: (String) -> String = ::fetchPlayerPhotoFromSportsDb
    ): MatchLineupsData = supervisorScope {
        val homeStarterCalls = AtomicInteger(0)
        val awayStarterCalls = AtomicInteger(0)
        val homeBenchCalls = AtomicInteger(0)
        val awayBenchCalls = AtomicInteger(0)
        val searchSemaphore = Semaphore(permits = 3)

        suspend fun resolveNodePhoto(
            node: PitchPlayerNode,
            teamSquad: List<RawPlayerEntry>,
            teamScope: String,
            fallbackCounter: AtomicInteger,
            maxSearchBudget: Int
        ): PitchPlayerNode {
            // 1. Preserve Tier 1 (media.api-sports.io) or Tier 2 (thesportsdb.com) direct cutouts immediately
            if (isTopTierCutoutPhoto(node.photoUrl)) {
                return node
            }

            // 2. Match against single-call team squad cutout (`lookup_all_players.php?id={idTeam}` — TheSportsDB)
            val squadPhoto = resolvePlayerPhotoFromSquad(node.name, teamSquad, teamScope = teamScope)
            if (squadPhoto.isNotBlank()) {
                return node.copy(photoUrl = squadPhoto)
            }

            // 3. Preserve Tier 3 (a.espncdn.com) or Tier 4 (imagecache.365scores.com) reliable headshots
            if (isReliableNonSofascorePhoto(node.photoUrl)) {
                return node
            }

            // 4. Check team-scoped cached reliable non-Sofascore player photo
            val cached = resolveCuratedOrCachedPlayerPhoto(node.name, scopeKey = teamScope)
            if (cached.isNotBlank() && !cached.contains("api.sofascore.com", ignoreCase = true)) {
                return node.copy(photoUrl = cached)
            }

            // 5. Fallback scoped photo lookup with separate starter (11) vs bench (4) budgets and concurrency throttle
            if (fallbackCounter.incrementAndGet() <= maxSearchBudget) {
                val fetched = searchSemaphore.withPermit {
                    sportsDbPhotoFetcher(node.name)
                }
                if (fetched.isNotBlank()) {
                    cachePlayerPhoto(node.name, fetched, scopeKey = teamScope)
                    return node.copy(photoUrl = fetched)
                }
            }

            // 6. Keep only explicitly provided node photoUrl or scoped cache (never guess by substring)
            val finalUrl = node.photoUrl.ifBlank { cached }
            return if (finalUrl.isNotBlank()) node.copy(photoUrl = finalUrl) else node
        }

        // Prioritize Starting XI completely BEFORE bench players so starters never starve for rate-limit permits
        val homeStartersDeferred = lineups.homeStartingXI.map { node ->
            val scope = node.playerId.substringBeforeLast("_", missingDelimiterValue = "home")
            async { resolveNodePhoto(node, tsdbHomeSquad, scope, homeStarterCalls, starterPhotoSearchBudget) }
        }
        val awayStartersDeferred = lineups.awayStartingXI.map { node ->
            val scope = node.playerId.substringBeforeLast("_", missingDelimiterValue = "away")
            async { resolveNodePhoto(node, tsdbAwaySquad, scope, awayStarterCalls, starterPhotoSearchBudget) }
        }
        val enrichedHomeStarters = homeStartersDeferred.map { it.await() }
        val enrichedAwayStarters = awayStartersDeferred.map { it.await() }

        val homeBenchDeferred = lineups.homeBench.map { node ->
            val scope = node.playerId.substringBeforeLast("_", missingDelimiterValue = "home")
            async { resolveNodePhoto(node, tsdbHomeSquad, scope, homeBenchCalls, benchPhotoSearchBudget) }
        }
        val awayBenchDeferred = lineups.awayBench.map { node ->
            val scope = node.playerId.substringBeforeLast("_", missingDelimiterValue = "away")
            async { resolveNodePhoto(node, tsdbAwaySquad, scope, awayBenchCalls, benchPhotoSearchBudget) }
        }
        val enrichedHomeBench = homeBenchDeferred.map { it.await() }
        val enrichedAwayBench = awayBenchDeferred.map { it.await() }

        lineups.copy(
            homeStartingXI = enrichedHomeStarters,
            awayStartingXI = enrichedAwayStarters,
            homeBench = enrichedHomeBench,
            awayBench = enrichedAwayBench
        )
    }

    internal fun fetchPlayerPhotoFromSportsDb(playerName: String, scopeKey: String = ""): String {
        val cleanKey = normalizePlayerNameForMatch(playerName)
        if (cleanKey.isBlank() || cleanKey.startsWith("player ") || cleanKey.contains("#")) return ""
        // Unscoped name-only player portrait network lookups were intentionally removed (T-059)
        // to prevent misattributing portraits across namesakes and burning rate limits.
        return resolveCuratedOrCachedPlayerPhoto(playerName, scopeKey = scopeKey)
    }

    private fun fetchJsonWithBrowserHeaders(urlStr: String): JSONObject? {
        if (urlStr.contains("sofascore.com", ignoreCase = true)) {
            return null
        }
        val url = urlStr.toHttpUrlOrNull() ?: return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", FootballRepository.SOFASCORE_BROWSER_USER_AGENT)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            if (body.isBlank()) return null
            return JSONObject(body)
        }
    }

    private fun fetchTheSportsDbJson(urlStr: String): JSONObject? {
        if (urlStr.contains("thesportsdb.com", ignoreCase = true) && !canAcquireSportsDbPermit()) {
            return null
        }
        val url = urlStr.toHttpUrlOrNull() ?: return null
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            if (body.isBlank()) return null
            return JSONObject(body)
        }
    }

    /**
     * Fetches the 1-call API-Football v3 fixture dossier (`GET https://v3.football.api-sports.io/fixtures?id={id}`)
     * which returns official `lineups` (with `player.id` -> `https://media.api-sports.io/football/players/{id}.png`),
     * `events` (goals, assists, cards, substitutions), `statistics` (possession, xG, shots, passes), and `players` ratings.
     */
    private fun fetchApiFootballFixtureDossier(match: FootballMatch): JSONObject? {
        if (!FootballRepository.isApiFootballKeyConfigured()) return null
        val apiKey = FootballRepository.resolveApiFootballKey()
        if (apiKey.isBlank()) return null

        var fixtureId = match.apiFootballFixtureId.ifBlank {
            if (match.matchId.startsWith("apif_")) {
                match.matchId.removePrefix("apif_").takeIf { it.all { ch -> ch.isDigit() } }.orEmpty()
            } else ""
        }

        if (fixtureId.isBlank()) {
            fixtureId = resolveApiFootballFixtureIdForMatch(match, apiKey)
        }
        if (fixtureId.isBlank()) return null

        apiFootballFixtureCache[fixtureId]?.let { return it }
        if (!FootballRepository.tryAcquireSharedApiFootballPermit(isMatchCenterDossier = true)) return null

        val url = "${FootballRepository.API_FOOTBALL_BASE_URL}/fixtures".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("id", fixtureId)
            ?.addQueryParameter("timezone", "Africa/Casablanca")
            ?.build() ?: return null

        val req = Request.Builder()
            .url(url)
            .header("x-apisports-key", apiKey)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            FootballRepository.updateApiFootballRemainingQuota(resp.header("x-ratelimit-requests-remaining"))
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val root = JSONObject(body)
            val item = root.optJSONArray("response")?.optJSONObject(0) ?: return null
            val existingLineups = item.optJSONArray("lineups")
            if (existingLineups == null || existingLineups.length() < 2) {
                fetchApiFootballFixtureLineups(fixtureId, apiKey)?.let { lineupsArr ->
                    item.put("lineups", lineupsArr)
                }
            }
            apiFootballFixtureCache[fixtureId] = item
            return item
        }
    }

    internal fun fetchApiFootballFixtureLineups(fixtureId: String, apiKey: String = FootballRepository.resolveApiFootballKey()): org.json.JSONArray? {
        if (fixtureId.isBlank() || apiKey.isBlank()) return null
        if (!FootballRepository.tryAcquireSharedApiFootballPermit(isMatchCenterDossier = true)) return null
        val url = "${FootballRepository.API_FOOTBALL_BASE_URL}/fixtures/lineups".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("fixture", fixtureId)
            ?.build() ?: return null
        val req = Request.Builder()
            .url(url)
            .header("x-apisports-key", apiKey)
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                FootballRepository.updateApiFootballRemainingQuota(resp.header("x-ratelimit-requests-remaining"))
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                JSONObject(body).optJSONArray("response")?.takeIf { it.length() >= 2 }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveApiFootballFixtureIdForMatch(match: FootballMatch, apiKey: String): String {
        val dateParam = runCatching {
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Casablanca"))
            cal.add(java.util.Calendar.DAY_OF_YEAR, match.dayTab.dayOffset)
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("Africa/Casablanca")
            }.format(cal.time)
        }.getOrDefault("")
        if (dateParam.isBlank()) return ""

        val dayArr = apiFootballDayFixturesCache[dateParam] ?: run {
            if (!FootballRepository.tryAcquireSharedApiFootballPermit(isMatchCenterDossier = true)) return ""
            val url = "${FootballRepository.API_FOOTBALL_BASE_URL}/fixtures".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("date", dateParam)
                ?.addQueryParameter("timezone", "Africa/Casablanca")
                ?.build() ?: return ""
            val req = Request.Builder()
                .url(url)
                .header("x-apisports-key", apiKey)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                FootballRepository.updateApiFootballRemainingQuota(resp.header("x-ratelimit-requests-remaining"))
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string() ?: return ""
                val arr = JSONObject(body).optJSONArray("response") ?: return ""
                apiFootballDayFixturesCache[dateParam] = arr
                arr
            }
        }

        for (i in 0 until dayArr.length()) {
            val item = dayArr.optJSONObject(i) ?: continue
            val teamsObj = item.optJSONObject("teams") ?: continue
            val hName = teamsObj.optJSONObject("home")?.optString("name", "").orEmpty()
            val aName = teamsObj.optJSONObject("away")?.optString("name", "").orEmpty()
            if (hName.isNotBlank() && aName.isNotBlank() &&
                FootballRepository.areSameClubNames(hName, match.homeTeamName) &&
                FootballRepository.areSameClubNames(aName, match.awayTeamName)
            ) {
                val id = item.optJSONObject("fixture")?.optInt("id", 0) ?: 0
                if (id > 0) return id.toString()
            }
        }
        return ""
    }

    internal data class LiveDossierRawPayload(
        val tsdbLineupJson: JSONObject? = null,
        val tsdbTimelineJson: JSONObject? = null,
        val tsdbStatsJson: JSONObject? = null,
        val tsdbTableJson: JSONObject? = null,
        val espnSummaryJson: JSONObject? = null,
        val sofascoreLineupsJson: JSONObject? = null,
        val sofascoreTvChannels: List<String> = emptyList(),
        val sofascoreGraphJson: JSONObject? = null,
        val sofascoreShotmapJson: JSONObject? = null,
        val tsdbHomeSquad: List<RawPlayerEntry> = emptyList(),
        val tsdbAwaySquad: List<RawPlayerEntry> = emptyList(),
        val apiFootballFixtureJson: JSONObject? = null
    )

    internal fun buildCompleteDossier(
        match: FootballMatch,
        raw: LiveDossierRawPayload? = null,
        countryZone: UserCountryZone = UserZoneRegistry.getZoneByCode(UserZoneRegistry.DEFAULT_COUNTRY_CODE),
        seasonTimeMode: SeasonTimeMode = SeasonTimeMode.AUTO
    ): MatchFullDossier {
        val seed = abs((match.homeTeamName + match.awayTeamName + match.tournamentId).hashCode())
        val isPlayedOrLive = match.status == MatchStatus.LIVE ||
            match.status == MatchStatus.HALFTIME ||
            match.status == MatchStatus.FINISHED

        val knownHomeScore = match.homeScore
        val knownAwayScore = match.awayScore
        val homeGoals = knownHomeScore ?: 0
        val awayGoals = knownAwayScore ?: 0

        val apiFootballHtPair = extractApiFootballHalfTimeScore(raw?.apiFootballFixtureJson)
        val espnHtPair = extractEspnHalfTimeScore(raw?.espnSummaryJson)
        val validatedHtPair = resolveValidatedHalfTimeScore(
            match = match,
            apiFootballHtPair = apiFootballHtPair,
            espnHtPair = espnHtPair
        )
        val htHome = validatedHtPair?.first ?: -1
        val htAway = validatedHtPair?.second ?: -1
        val halfTimeLabel = if (validatedHtPair != null) {
            "HT ${validatedHtPair.first} - ${validatedHtPair.second}"
        } else {
            "HT - : -"
        }
        val fullTimeLabel = if (
            match.status == MatchStatus.FINISHED &&
            knownHomeScore != null &&
            knownAwayScore != null
        ) {
            "FT $knownHomeScore - $knownAwayScore"
        } else {
            null
        }

        val lineups = buildLineupsForMatch(
            match = match,
            apiFootballFixtureJson = raw?.apiFootballFixtureJson,
            tsdbLineupJson = raw?.tsdbLineupJson,
            espnSummaryJson = raw?.espnSummaryJson,
            sofascoreLineupsJson = raw?.sofascoreLineupsJson,
            tsdbHomeSquad = raw?.tsdbHomeSquad.orEmpty(),
            tsdbAwaySquad = raw?.tsdbAwaySquad.orEmpty(),
            seed = seed,
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            isPlayedOrLive = isPlayedOrLive
        )
        val timeline = buildTimelineForMatch(
            match = match,
            apiFootballFixtureJson = raw?.apiFootballFixtureJson,
            tsdbTimelineJson = raw?.tsdbTimelineJson,
            espnSummaryJson = raw?.espnSummaryJson,
            lineups = lineups,
            htHome = htHome,
            htAway = htAway,
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            isPlayedOrLive = isPlayedOrLive
        )
        val stats = buildStatsForMatch(
            match = match,
            apiFootballFixtureJson = raw?.apiFootballFixtureJson,
            tsdbStatsJson = raw?.tsdbStatsJson,
            espnSummaryJson = raw?.espnSummaryJson,
            seed = seed,
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            isPlayedOrLive = isPlayedOrLive
        )
        val (homeForm, awayForm, h2hList) = buildH2HAndForm(match, raw?.espnSummaryJson, seed)
        // Always preserve immutable published provider standings on dossier.standingsTable (never pre-project)
        val parsedStandings = buildLeagueStandingsSnapshot(match, raw?.espnSummaryJson, raw?.tsdbTableJson)
        val publishedStandings = parsedStandings.publishedRows
        val menaGuide = buildMenaBroadcastGuide(match, seed, countryZone, raw?.sofascoreTvChannels.orEmpty())
        val momentumPoints = buildMomentumPointsForMatch(
            match = match,
            sofascoreGraphJson = raw?.sofascoreGraphJson,
            timelineEvents = timeline,
            stats = stats,
            isPlayedOrLive = isPlayedOrLive
        )
        val shotMap = buildShotMapForMatch(
            match = match,
            sofascoreShotmapJson = raw?.sofascoreShotmapJson,
            timelineEvents = timeline,
            lineups = lineups,
            isPlayedOrLive = isPlayedOrLive
        )
        val matchBuzzInsights = buildMatchBuzzInsights(
            match = match,
            homeFormLast5 = homeForm,
            awayFormLast5 = awayForm,
            h2hMeetings = h2hList,
            standingsTable = publishedStandings
        )

        val apiFootballReferee = raw?.apiFootballFixtureJson?.optJSONObject("fixture")?.optString("referee", "")?.trim().orEmpty()
        val gameInfoObj = raw?.espnSummaryJson?.optJSONObject("gameInfo")
        val espnReferee = gameInfoObj?.optJSONArray("officials")
            ?.optJSONObject(0)
            ?.let { it.optString("fullName", it.optString("displayName", "")).trim() }
            .orEmpty()

        val ref = when {
            apiFootballReferee.isNotBlank() && apiFootballReferee != "null" -> apiFootballReferee
            espnReferee.isNotBlank() -> espnReferee
            else -> "TBA / Official Broadcast Feed"
        }

        val espnAttendance = gameInfoObj?.optInt("attendance", 0) ?: 0
        val attendanceLabel = if (espnAttendance > 0) {
            "${String.format(Locale.US, "%,d", espnAttendance)} spectators"
        } else {
            "TBA / Official Broadcast Feed"
        }

        val localizedMatch = if (match.kickoffEpochMs > 0L) {
            match.copy(
                kickoffTimeFormatted = formatDynamicKickoffTime(
                    match.kickoffEpochMs,
                    countryZone,
                    seasonTimeMode
                )
            )
        } else {
            match
        }

        return MatchFullDossier(
            match = localizedMatch,
            halfTimeScoreLabel = halfTimeLabel,
            fullTimeScoreLabel = fullTimeLabel,
            refereeName = ref,
            attendanceLabel = attendanceLabel,
            pitchConditionLabel = "Natural Hybrid Turf • Official Match Venue",
            timelineEvents = timeline,
            lineups = lineups,
            stats = stats,
            homeFormLast5 = homeForm,
            awayFormLast5 = awayForm,
            h2hMeetings = h2hList,
            standingsTable = publishedStandings,
            menaBroadcastGuide = menaGuide,
            countryZone = countryZone,
            seasonTimeMode = seasonTimeMode,
            momentumPoints = momentumPoints,
            shotMap = shotMap,
            matchBuzzInsights = matchBuzzInsights,
            standingsProjectionEligibility = parsedStandings.eligibility,
            standingsGroupLabel = parsedStandings.groupLabel,
            standingsCompetitionName = parsedStandings.competitionName
        )
    }

    internal fun parseHalfTimeScorePair(rawScore: String?): Pair<Int, Int>? {
        val trimmed = rawScore?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed.equals("HT - : -", ignoreCase = true) || trimmed.startsWith("KO", ignoreCase = true)) {
            return null
        }
        val match = Regex("""^\s*(?:HT\s+)?(\d+)\s*[-:]\s*(\d+)\s*$""", RegexOption.IGNORE_CASE).matchEntire(trimmed)
            ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val a = match.groupValues[2].toIntOrNull() ?: return null
        return if (h >= 0 && a >= 0) h to a else null
    }

    internal fun resolveValidatedHalfTimeScore(
        match: FootballMatch,
        apiFootballHtPair: Pair<Int, Int>?,
        espnHtPair: Pair<Int, Int>?
    ): Pair<Int, Int>? {
        val isPlayedOrLive = match.status == MatchStatus.LIVE ||
            match.status == MatchStatus.HALFTIME ||
            match.status == MatchStatus.FINISHED
        if (!isPlayedOrLive) return null

        // Never publish a premature halftime score while a LIVE match is still in the 1st half
        if (match.status == MatchStatus.LIVE) {
            val anchor = MatchClockEngine.deriveAnchorFromMatch(match)
            val isConfirmedFirstHalf = anchor.phase == MatchPeriodPhase.FIRST_HALF &&
                anchor.verifiedMinuteAtSync in 1..45
            if (isConfirmedFirstHalf) return null
        }

        val curHome = match.homeScore
        val curAway = match.awayScore
        fun isConsistent(pair: Pair<Int, Int>?): Boolean {
            if (pair == null || pair.first < 0 || pair.second < 0) return false
            if (curHome != null && curAway != null) {
                if (pair.first > curHome || pair.second > curAway) return false
            }
            return true
        }

        // Strict existing precedence order: API-Football -> ESPN -> explicitly supplied match.halfTimeScore.
        // Never estimate halftime scores from current goals (no homeGoals/2 or awayGoals/2 fallback).
        val explicitMatchHtPair = parseHalfTimeScorePair(match.halfTimeScore)
        return listOf(apiFootballHtPair, espnHtPair, explicitMatchHtPair).firstOrNull(::isConsistent)
    }

    private fun extractApiFootballHalfTimeScore(apiFootballFixtureJson: JSONObject?): Pair<Int, Int>? {
        val htObj = apiFootballFixtureJson?.optJSONObject("score")?.optJSONObject("halftime") ?: return null
        if (htObj.isNull("home") || htObj.isNull("away")) return null
        val h = htObj.optInt("home", -1)
        val a = htObj.optInt("away", -1)
        return if (h >= 0 && a >= 0) h to a else null
    }

    private fun extractEspnHalfTimeScore(espnSummaryJson: JSONObject?): Pair<Int, Int>? {
        val comp = espnSummaryJson?.optJSONObject("header")
            ?.optJSONArray("competitions")
            ?.optJSONObject(0) ?: return null
        val statusState = comp.optJSONObject("status")?.optJSONObject("type")?.optString("state", "pre") ?: "pre"
        if (statusState == "pre") return null

        val competitors = comp.optJSONArray("competitors") ?: return null
        var homeComp: JSONObject? = null
        var awayComp: JSONObject? = null
        for (i in 0 until competitors.length()) {
            val c = competitors.optJSONObject(i) ?: continue
            if (c.optString("homeAway") == "home") homeComp = c
            if (c.optString("homeAway") == "away") awayComp = c
        }
        val hLines = homeComp?.optJSONArray("linescores")
        val aLines = awayComp?.optJSONArray("linescores")
        if (hLines != null && aLines != null && hLines.length() >= 1 && aLines.length() >= 1) {
            val h1 = hLines.optJSONObject(0)?.optString("displayValue", "")?.toIntOrNull()
                ?: hLines.optJSONObject(0)?.optInt("value", -1)?.takeIf { it >= 0 }
            val a1 = aLines.optJSONObject(0)?.optString("displayValue", "")?.toIntOrNull()
                ?: aLines.optJSONObject(0)?.optInt("value", -1)?.takeIf { it >= 0 }
            if (h1 != null && a1 != null) return h1 to a1
        }
        return null
    }

    internal data class RawPlayerEntry(
        val name: String,
        val jersey: Int,
        val positionAbbr: String,
        val photoUrl: String = "",
        val formationPlace: Int = 99,
        val goals: Int = 0,
        val assists: Int = 0,
        val yellowCard: Boolean = false,
        val redCard: Boolean = false,
        val subbedOffMin: String? = null,
        val subbedOnMin: String? = null,
        val isCaptain: Boolean = false,
        val sofascoreRating: Double? = null,
        val minutesPlayed: Int = 0,
        val shotsTotal: Int = 0,
        val shotsOnTarget: Int = 0,
        val expectedGoals: Double = 0.0,
        val expectedGoalsOnTarget: Double = 0.0,
        val passesAccurate: Int = 0,
        val passesTotal: Int = 0,
        val touches: Int = 0,
        val duelsWon: Int = 0,
        val saves: Int = 0,
        val gridCoord: String = "",
        val passAccuracyPct: Int? = null,
        val availableStats: Set<String> = emptySet()
    )

    internal fun parseSofascoreSideEntries(
        sideObj: JSONObject?,
        teamScope: String = ""
    ): Pair<List<RawPlayerEntry>, List<RawPlayerEntry>> {
        val starters = mutableListOf<RawPlayerEntry>()
        val bench = mutableListOf<RawPlayerEntry>()
        val playersArr = sideObj?.optJSONArray("players") ?: return starters to bench
        for (i in 0 until playersArr.length()) {
            val item = playersArr.optJSONObject(i) ?: continue
            val playerObj = item.optJSONObject("player") ?: continue
            val pName = playerObj.optString("name", playerObj.optString("shortName", "")).trim()
            if (pName.isBlank()) continue
            val playerId = playerObj.optLong("id", 0L)
            val athlete365Id = playerObj.optLong("athleteId", item.optLong("athleteId", 0L))
            val jersey = item.optInt("shirtNumber", playerObj.optInt("shirtNumber", i + 1))
            val pos = item.optString("position", playerObj.optString("position", "M")).uppercase(Locale.ROOT)
            val isSub = item.optBoolean("substitute", false)
            val isCap = item.optBoolean("captain", false)
            val statsObj = item.optJSONObject("statistics")
            val available = mutableSetOf<String>()

            fun optPresentInt(vararg keys: String): Int? {
                if (statsObj == null) return null
                for (k in keys) {
                    if (statsObj.has(k) && !statsObj.isNull(k)) {
                        val v = statsObj.optInt(k, -1)
                        if (v >= 0) return v
                    }
                }
                return null
            }
            fun optPresentDouble(key: String): Double? {
                if (statsObj == null || !statsObj.has(key) || statsObj.isNull(key)) return null
                val v = statsObj.optDouble(key, Double.NaN)
                return if (!v.isNaN() && v >= 0.0) v else null
            }

            val rating = statsObj?.optDouble("rating", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            if (rating != null) available.add(PlayerStatKeys.RATING)
            val goals = statsObj?.optInt("goals", 0)?.coerceAtLeast(0) ?: 0
            val assists = statsObj?.optInt("goalAssist", 0)?.coerceAtLeast(0) ?: 0
            val minutesPlayed = optPresentInt("minutesPlayed")?.also { available.add(PlayerStatKeys.MINUTES) } ?: 0
            val shotsTotal = optPresentInt("totalShots", "totalScoringAttempt")?.also { available.add(PlayerStatKeys.SHOTS_TOTAL) } ?: 0
            val shotsOnTarget = optPresentInt("onTargetScoringAttempt", "shotsOnTarget")?.also { available.add(PlayerStatKeys.SHOTS_ON_TARGET) } ?: 0
            val expectedGoals = optPresentDouble("expectedGoals")?.also { available.add(PlayerStatKeys.XG) } ?: 0.0
            val expectedGoalsOnTarget = optPresentDouble("expectedGoalsOnTarget")?.also { available.add(PlayerStatKeys.XGOT) } ?: 0.0
            val passesAccurate = optPresentInt("accuratePass")?.also { available.add(PlayerStatKeys.PASSES_ACCURATE) } ?: 0
            val passesTotal = optPresentInt("totalPass")?.also { available.add(PlayerStatKeys.PASSES_TOTAL) } ?: 0
            val touches = optPresentInt("touches")?.also { available.add(PlayerStatKeys.TOUCHES) } ?: 0
            val duelsWon = optPresentInt("duelWon")?.also { available.add(PlayerStatKeys.DUELS_WON) } ?: 0
            val saves = optPresentInt("saves")?.also { available.add(PlayerStatKeys.SAVES) } ?: 0

            val cacheScope = if (playerId > 0L) "sofa:$playerId" else teamScope
            val sofascoreImg = buildSofascorePlayerPhotoUrl(playerId)
            val scores365Img = build365ScoresAthletePhotoUrl(athlete365Id)
            val resolvedPhoto = sofascoreImg
                .ifBlank { scores365Img }
                .ifBlank { resolveCuratedOrCachedPlayerPhoto(pName, scopeKey = cacheScope) }
            if (resolvedPhoto.isNotBlank()) {
                cachePlayerPhoto(pName, resolvedPhoto, scopeKey = cacheScope)
            }
            val entry = RawPlayerEntry(
                name = pName,
                jersey = jersey,
                positionAbbr = pos,
                photoUrl = resolvedPhoto,
                goals = goals,
                assists = assists,
                isCaptain = isCap,
                sofascoreRating = rating,
                minutesPlayed = minutesPlayed,
                shotsTotal = shotsTotal,
                shotsOnTarget = shotsOnTarget,
                expectedGoals = expectedGoals,
                expectedGoalsOnTarget = expectedGoalsOnTarget,
                passesAccurate = passesAccurate,
                passesTotal = passesTotal,
                touches = touches,
                duelsWon = duelsWon,
                saves = saves,
                availableStats = available
            )
            if (!isSub && starters.size < 11) {
                starters.add(entry)
            } else {
                bench.add(entry)
            }
        }
        return starters to bench
    }

    internal fun extractEspnSubstitutionMinutes(espnSummaryJson: JSONObject?): Map<String, String> {
        if (espnSummaryJson == null) return emptyMap()
        val keyEvents = espnSummaryJson.optJSONArray("keyEvents")
            ?: espnSummaryJson.optJSONObject("header")
                ?.optJSONArray("competitions")
                ?.optJSONObject(0)
                ?.optJSONArray("details")
            ?: return emptyMap()

        val minutesByPlayer = mutableMapOf<String, String>()
        for (i in 0 until keyEvents.length()) {
            val ev = keyEvents.optJSONObject(i) ?: continue
            val typeText = ev.optJSONObject("type")?.optString("text", "").orEmpty()
            if (!typeText.contains("Substitution", ignoreCase = true)) continue
            val clockDisplay = ev.optJSONObject("clock")
                ?.optString("displayValue", "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: continue

            val participants = ev.optJSONArray("participants") ?: ev.optJSONArray("athletesInvolved") ?: continue
            for (pIdx in 0 until participants.length()) {
                val pObj = participants.optJSONObject(pIdx) ?: continue
                val athleteObj = pObj.optJSONObject("athlete")
                val name = athleteObj?.optString("displayName", "")?.ifBlank {
                    athleteObj.optString("fullName", "")
                } ?: pObj.optString("displayName", "")
                val norm = normalizePlayerNameForMatch(name)
                if (norm.isNotBlank()) {
                    minutesByPlayer[norm] = clockDisplay
                }
            }
        }
        return minutesByPlayer
    }

    private fun parseEspnRosterEntries(
        rosterObj: JSONObject?,
        defaultGoalkeeper: Pair<String, Int>? = null,
        teamName: String = "",
        subMinutesByPlayer: Map<String, String> = emptyMap()
    ): Pair<List<RawPlayerEntry>, List<RawPlayerEntry>> {
        val starters = mutableListOf<RawPlayerEntry>()
        val bench = mutableListOf<RawPlayerEntry>()
        val rosterArr = rosterObj?.optJSONArray("roster") ?: return starters to bench
        val teamScope = teamName.trim().lowercase(Locale.ROOT)

        for (i in 0 until rosterArr.length()) {
            val item = rosterArr.optJSONObject(i) ?: continue
            val athlete = item.optJSONObject("athlete") ?: continue
            var pName = athlete.optString("displayName", athlete.optString("fullName", "")).trim()
            if (pName.isBlank()) continue
            var jersey = item.optString("jersey", "").toIntOrNull() ?: (i + 1)
            val pos = item.optJSONObject("position")?.optString("abbreviation", "SUB")?.ifBlank { "SUB" } ?: "SUB"
            val formationPlace = item.optString("formationPlace", "99").toIntOrNull() ?: 99
            val isCaptain = item.optBoolean("captain", false)

            // Guard against corrupted ESPN goalkeeper entries (e.g., Péter Gulácsi appearing on Villarreal)
            if (defaultGoalkeeper != null && pName.contains("Gulácsi", ignoreCase = true) && !teamName.contains("Leipzig", ignoreCase = true) && !teamName.contains("Hungary", ignoreCase = true)) {
                pName = defaultGoalkeeper.first
                jersey = defaultGoalkeeper.second
            }

            val espnHeadshot = athlete.optJSONObject("headshot")
                ?.optString("href", "")
                ?.takeIf { it.startsWith("http") }
                .orEmpty()
            val resolvedPhoto = resolveCuratedOrCachedPlayerPhoto(pName, scopeKey = teamScope).ifBlank { espnHeadshot }

            var goals = 0
            var assists = 0
            var yellow = false
            var red = false
            val statsArr = item.optJSONArray("stats")
            if (statsArr != null) {
                for (s in 0 until statsArr.length()) {
                    val st = statsArr.optJSONObject(s) ?: continue
                    val stName = st.optString("name", "")
                    val stVal = st.optDouble("value", 0.0).toInt()
                    when (stName) {
                        "totalGoals", "goals" -> goals = stVal
                        "goalAssists", "assists" -> assists = stVal
                        "yellowCards" -> if (stVal > 0) yellow = true
                        "redCards" -> if (stVal > 0) red = true
                    }
                }
            }

            val subbedOut = item.optBoolean("subbedOut", false)
            val subbedIn = item.optBoolean("subbedIn", false)
            val realSubMinute = subMinutesByPlayer[normalizePlayerNameForMatch(pName)]
            val entry = RawPlayerEntry(
                name = pName,
                jersey = jersey,
                positionAbbr = pos,
                photoUrl = resolvedPhoto,
                formationPlace = formationPlace,
                goals = goals,
                assists = assists,
                yellowCard = yellow,
                redCard = red,
                subbedOffMin = if (subbedOut) realSubMinute else null,
                subbedOnMin = if (subbedIn) realSubMinute else null,
                isCaptain = isCaptain
            )

            if (item.optBoolean("starter", false)) {
                starters.add(entry)
            } else {
                bench.add(entry)
            }
        }

        val sortedStarters = starters.sortedWith(
            compareBy<RawPlayerEntry> { entry ->
                val p = entry.positionAbbr.uppercase(Locale.ROOT)
                when {
                    p == "G" || p == "GK" || entry.formationPlace == 1 -> 0
                    entry.formationPlace in 2..11 -> entry.formationPlace
                    p.startsWith("D") || p in listOf("LB", "RB", "CB", "CD", "CD-L", "CD-R", "LWB", "RWB") -> 20
                    p.startsWith("M") || p in listOf("CDM", "CM", "CAM", "LM", "RM", "DM", "AM") -> 30
                    else -> 40
                }
            }
        )
        return sortedStarters to bench
    }

    private fun selectStartingElevenAndBenchFromSquad(
        squad: List<RawPlayerEntry>
    ): Pair<List<RawPlayerEntry>, List<RawPlayerEntry>> {
        if (squad.size < 11) return emptyList<RawPlayerEntry>() to emptyList()
        val gks = squad.filter { it.positionAbbr == "GK" }
        val dfs = squad.filter { it.positionAbbr == "DF" }
        val mfs = squad.filter { it.positionAbbr == "MF" }
        val fws = squad.filter { it.positionAbbr == "FW" }

        val starters = mutableListOf<RawPlayerEntry>()
        gks.firstOrNull()?.let { starters.add(it) }
        starters.addAll(dfs.take(4))
        starters.addAll(mfs.take(3))
        starters.addAll(fws.take(3))

        if (starters.size < 11) {
            val usedNames = starters.map { it.name }.toSet()
            starters.addAll(squad.filter { it.name !in usedNames }.take(11 - starters.size))
        }
        val starterNames = starters.take(11).map { it.name }.toSet()
        val bench = squad.filter { it.name !in starterNames }.take(7)
        return starters.take(11) to bench
    }

    private fun buildLineupStatusMetadata(
        match: FootballMatch,
        isConfirmed: Boolean,
        hasSofascoreRatings: Boolean,
        isPlayedOrLive: Boolean
    ): Triple<String, String, String> {
        return when {
            match.status == MatchStatus.FINISHED -> Triple(
                "Official Starting XI • Full-Time Lineups",
                "Verified match-day formations, final player statistics, and substitutions for ${match.homeTeamName} vs ${match.awayTeamName}.",
                if (hasSofascoreRatings) "Official Full-Time Player Ratings" else ""
            )
            isPlayedOrLive -> Triple(
                "Official Starting XI • Live Pitch Telemetry",
                "Verified match-day formations, live player ratings, and substitution tracking for ${match.homeTeamName} vs ${match.awayTeamName}.",
                if (hasSofascoreRatings) "Sofascore • Real-Time Player Ratings" else "Live Match Telemetry • Opta/ESPN Scale"
            )
            isConfirmed -> Triple(
                "Official Lineups Confirmed (1h Pre-Match Window)",
                "Both clubs have submitted their official match-day Starting XI and substitutes bench prior to kick-off.",
                if (hasSofascoreRatings) "Sofascore • Pre-Match Form Index" else "Official Pre-Match Form Index"
            )
            else -> Triple(
                "Official lineups expected 1 hour before kick-off",
                "Explore probable lineups for ${match.homeTeamName} vs ${match.awayTeamName}. Official team sheets will be published here as soon as announced (60 mins before kick-off).",
                "Pre-Match Season Form Rating"
            )
        }
    }

    internal fun buildLineupsForMatch(
        match: FootballMatch,
        apiFootballFixtureJson: JSONObject? = null,
        tsdbLineupJson: JSONObject?,
        espnSummaryJson: JSONObject?,
        sofascoreLineupsJson: JSONObject? = null,
        tsdbHomeSquad: List<RawPlayerEntry> = emptyList(),
        tsdbAwaySquad: List<RawPlayerEntry> = emptyList(),
        seed: Int,
        homeGoals: Int,
        awayGoals: Int,
        isPlayedOrLive: Boolean = match.status != MatchStatus.UPCOMING
    ): MatchLineupsData {
        val homeScope = match.homeTeamName.trim().lowercase(Locale.ROOT)
        val awayScope = match.awayTeamName.trim().lowercase(Locale.ROOT)

        // 0a. Check if 1-call API-Football v3 fixture JSON returned official `lineups` + `media.api-sports.io` player headshots
        val apiFootballLineups = parseApiFootballLineups(
            match = match,
            apiFootballFixtureJson = apiFootballFixtureJson,
            tsdbHomeSquad = tsdbHomeSquad,
            tsdbAwaySquad = tsdbAwaySquad,
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            seed = seed,
            isPlayedOrLive = isPlayedOrLive
        )
        if (apiFootballLineups != null) {
            return apiFootballLineups
        }

        // 0b. Check if Sofascore API returned matchday lineups and real-time player ratings
        if (sofascoreLineupsJson != null) {
            val sofaConfirmed = sofascoreLineupsJson.optBoolean("confirmed", false)
            val homeSideObj = sofascoreLineupsJson.optJSONObject("home")
            val awaySideObj = sofascoreLineupsJson.optJSONObject("away")
            val (sofaHomeStarters, sofaHomeBench) = parseSofascoreSideEntries(homeSideObj, teamScope = homeScope)
            val (sofaAwayStarters, sofaAwayBench) = parseSofascoreSideEntries(awaySideObj, teamScope = awayScope)

            if (sofaHomeStarters.isNotEmpty() || sofaAwayStarters.isNotEmpty()) {
                val homeFormationRaw = homeSideObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()
                val awayFormationRaw = awaySideObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()
                val homeCoach = homeSideObj?.optJSONObject("manager")?.optString("name", "").orEmpty().trim()
                val awayCoach = awaySideObj?.optJSONObject("manager")?.optString("name", "").orEmpty().trim()
                val rawHomeStarting = mapFormationToPitchNodesFromEntries(
                    teamKey = "home_${match.matchId}",
                    formation = homeFormationRaw,
                    entries = sofaHomeStarters.take(11),
                    teamSquad = tsdbHomeSquad,
                    goalsScored = homeGoals,
                    seed = seed,
                    isPlayedOrLive = isPlayedOrLive
                )
                val rawAwayStarting = mapFormationToPitchNodesFromEntries(
                    teamKey = "away_${match.matchId}",
                    formation = awayFormationRaw,
                    entries = sofaAwayStarters.take(11),
                    teamSquad = tsdbAwaySquad,
                    goalsScored = awayGoals,
                    seed = seed + 31,
                    isPlayedOrLive = isPlayedOrLive
                )
                val (homeStarting, awayStarting, homeAvg, awayAvg) = finalizeMvpAndTeamRatings(
                    rawHomeStarting,
                    rawAwayStarting,
                    isPlayedOrLive = isPlayedOrLive
                )
                val hasRealRatings = (homeStarting + awayStarting).any { it.rating > 0.0 }
                val (headline, subtext, ratingSource) = buildLineupStatusMetadata(
                    match = match,
                    isConfirmed = sofaConfirmed,
                    hasSofascoreRatings = hasRealRatings,
                    isPlayedOrLive = isPlayedOrLive
                )
                return MatchLineupsData(
                    isConfirmed = sofaConfirmed,
                    availability = if (sofaConfirmed) LineupAvailability.OFFICIAL else LineupAvailability.UNCONFIRMED,
                    lineupStatus = if (sofaConfirmed) LineupStatus.CONFIRMED else LineupStatus.PREDICTED,
                    homeFormation = homeFormationRaw,
                    awayFormation = awayFormationRaw,
                    homeCoach = homeCoach,
                    awayCoach = awayCoach,
                    homeStartingXI = homeStarting,
                    awayStartingXI = awayStarting,
                    homeBench = sofaHomeBench.take(9).mapIndexed { idx, entry ->
                        val benchPhoto = entry.photoUrl
                            .ifBlank { resolvePlayerPhotoFromSquad(entry.name, tsdbHomeSquad, teamScope = homeScope) }
                            .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = homeScope) }
                        PitchPlayerNode(
                            playerId = "h_sub_$idx",
                            name = entry.name,
                            shortName = extractShortPlayerName(entry.name),
                            jerseyNumber = entry.jersey,
                            positionCode = entry.positionAbbr,
                            rowIndex = 5,
                            colIndex = idx,
                            colCountInRow = sofaHomeBench.size.coerceAtMost(9),
                            rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                            goals = if (isPlayedOrLive) entry.goals else 0,
                            assists = if (isPlayedOrLive) entry.assists else 0,
                            photoUrl = benchPhoto,
                            minutesPlayed = entry.minutesPlayed,
                            shotsTotal = entry.shotsTotal,
                            shotsOnTarget = entry.shotsOnTarget,
                            expectedGoals = entry.expectedGoals,
                            expectedGoalsOnTarget = entry.expectedGoalsOnTarget,
                            passesAccurate = entry.passesAccurate,
                            passesTotal = entry.passesTotal,
                            touches = entry.touches,
                            duelsWon = entry.duelsWon,
                            saves = entry.saves,
                            passAccuracyPct = entry.passAccuracyPct,
                            availableStats = entry.availableStats
                        )
                    },
                    awayBench = sofaAwayBench.take(9).mapIndexed { idx, entry ->
                        val benchPhoto = entry.photoUrl
                            .ifBlank { resolvePlayerPhotoFromSquad(entry.name, tsdbAwaySquad, teamScope = awayScope) }
                            .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = awayScope) }
                        PitchPlayerNode(
                            playerId = "a_sub_$idx",
                            name = entry.name,
                            shortName = extractShortPlayerName(entry.name),
                            jerseyNumber = entry.jersey,
                            positionCode = entry.positionAbbr,
                            rowIndex = 5,
                            colIndex = idx,
                            colCountInRow = sofaAwayBench.size.coerceAtMost(9),
                            rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                            goals = if (isPlayedOrLive) entry.goals else 0,
                            assists = if (isPlayedOrLive) entry.assists else 0,
                            photoUrl = benchPhoto,
                            minutesPlayed = entry.minutesPlayed,
                            shotsTotal = entry.shotsTotal,
                            shotsOnTarget = entry.shotsOnTarget,
                            expectedGoals = entry.expectedGoals,
                            expectedGoalsOnTarget = entry.expectedGoalsOnTarget,
                            passesAccurate = entry.passesAccurate,
                            passesTotal = entry.passesTotal,
                            touches = entry.touches,
                            duelsWon = entry.duelsWon,
                            saves = entry.saves,
                            passAccuracyPct = entry.passAccuracyPct,
                            availableStats = entry.availableStats
                        )
                    },
                    missingPlayers = emptyList(),
                    homeAvgRating = homeAvg,
                    awayAvgRating = awayAvg,
                    lineupStatusHeadline = headline,
                    lineupStatusSubtext = subtext,
                    ratingSourceLabel = if (hasRealRatings) ratingSource else ""
                )
            }
        }

        // 1. Check if ESPN `/summary` returned official `rosters`
        val espnRosters = espnSummaryJson?.optJSONArray("rosters")
        if (espnRosters != null && espnRosters.length() >= 2) {
            var homeRosterObj = espnRosters.optJSONObject(0)
            var awayRosterObj = espnRosters.optJSONObject(1)
            for (i in 0 until espnRosters.length()) {
                val r = espnRosters.optJSONObject(i) ?: continue
                if (r.optString("homeAway") == "home") homeRosterObj = r
                if (r.optString("homeAway") == "away") awayRosterObj = r
            }

            val subMinutesByPlayer = extractEspnSubstitutionMinutes(espnSummaryJson)
            val (espnHomeStarters, espnHomeBench) = parseEspnRosterEntries(
                rosterObj = homeRosterObj,
                defaultGoalkeeper = null,
                teamName = match.homeTeamName,
                subMinutesByPlayer = subMinutesByPlayer
            )
            val (espnAwayStarters, espnAwayBench) = parseEspnRosterEntries(
                rosterObj = awayRosterObj,
                defaultGoalkeeper = null,
                teamName = match.awayTeamName,
                subMinutesByPlayer = subMinutesByPlayer
            )

            if (espnHomeStarters.size >= 11 && espnAwayStarters.size >= 11) {
                val homeFormationRaw = homeRosterObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()
                val awayFormationRaw = awayRosterObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()

                val rawHomeStarting = mapFormationToPitchNodesFromEntries(
                    teamKey = "home_${match.matchId}",
                    formation = homeFormationRaw,
                    entries = espnHomeStarters.take(11),
                    teamSquad = tsdbHomeSquad,
                    goalsScored = homeGoals,
                    seed = seed,
                    isPlayedOrLive = isPlayedOrLive
                )
                val rawAwayStarting = mapFormationToPitchNodesFromEntries(
                    teamKey = "away_${match.matchId}",
                    formation = awayFormationRaw,
                    entries = espnAwayStarters.take(11),
                    teamSquad = tsdbAwaySquad,
                    goalsScored = awayGoals,
                    seed = seed + 31,
                    isPlayedOrLive = isPlayedOrLive
                )
                val (homeStarting, awayStarting, homeAvg, awayAvg) = finalizeMvpAndTeamRatings(
                    rawHomeStarting,
                    rawAwayStarting,
                    isPlayedOrLive = isPlayedOrLive
                )

                val homeBenchNodes = espnHomeBench.take(9).mapIndexed { idx, entry ->
                    val benchPhoto = resolvePlayerPhotoFromSquad(entry.name, tsdbHomeSquad, teamScope = homeScope)
                        .ifBlank { entry.photoUrl }
                        .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = homeScope) }
                    PitchPlayerNode(
                        playerId = "h_sub_$idx",
                        name = entry.name,
                        shortName = extractShortPlayerName(entry.name),
                        jerseyNumber = entry.jersey,
                        positionCode = entry.positionAbbr,
                        rowIndex = 5,
                        colIndex = idx,
                        colCountInRow = espnHomeBench.size.coerceAtMost(9),
                        rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                        goals = if (isPlayedOrLive) entry.goals else 0,
                        assists = if (isPlayedOrLive) entry.assists else 0,
                        hasYellowCard = isPlayedOrLive && entry.yellowCard,
                        hasRedCard = isPlayedOrLive && entry.redCard,
                        subbedOnMinute = if (isPlayedOrLive) entry.subbedOnMin else null,
                        photoUrl = benchPhoto
                    )
                }
                val awayBenchNodes = espnAwayBench.take(9).mapIndexed { idx, entry ->
                    val benchPhoto = resolvePlayerPhotoFromSquad(entry.name, tsdbAwaySquad, teamScope = awayScope)
                        .ifBlank { entry.photoUrl }
                        .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = awayScope) }
                    PitchPlayerNode(
                        playerId = "a_sub_$idx",
                        name = entry.name,
                        shortName = extractShortPlayerName(entry.name),
                        jerseyNumber = entry.jersey,
                        positionCode = entry.positionAbbr,
                        rowIndex = 5,
                        colIndex = idx,
                        colCountInRow = espnAwayBench.size.coerceAtMost(9),
                        rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                        goals = if (isPlayedOrLive) entry.goals else 0,
                        assists = if (isPlayedOrLive) entry.assists else 0,
                        hasYellowCard = isPlayedOrLive && entry.yellowCard,
                        hasRedCard = isPlayedOrLive && entry.redCard,
                        subbedOnMinute = if (isPlayedOrLive) entry.subbedOnMin else null,
                        photoUrl = benchPhoto
                    )
                }

                val espnConfirmed = isPlayedOrLive
                val (headline, subtext, _) = buildLineupStatusMetadata(
                    match = match,
                    isConfirmed = espnConfirmed,
                    hasSofascoreRatings = false,
                    isPlayedOrLive = isPlayedOrLive
                )

                return MatchLineupsData(
                    isConfirmed = espnConfirmed,
                    availability = if (espnConfirmed) LineupAvailability.OFFICIAL else LineupAvailability.UNCONFIRMED,
                    lineupStatus = if (espnConfirmed) LineupStatus.CONFIRMED else LineupStatus.PREDICTED,
                    homeFormation = homeFormationRaw,
                    awayFormation = awayFormationRaw,
                    homeCoach = "",
                    awayCoach = "",
                    homeStartingXI = homeStarting,
                    awayStartingXI = awayStarting,
                    homeBench = homeBenchNodes,
                    awayBench = awayBenchNodes,
                    missingPlayers = emptyList(),
                    homeAvgRating = homeAvg,
                    awayAvgRating = awayAvg,
                    lineupStatusHeadline = headline,
                    lineupStatusSubtext = subtext,
                    ratingSourceLabel = ""
                )
            }
        }

        // 2. Check if TheSportsDB returned an actual event matchday lineup in `lineup` array
        val tsdbHomeEntries = mutableListOf<RawPlayerEntry>()
        val tsdbAwayEntries = mutableListOf<RawPlayerEntry>()
        val tsdbHomeBenchEntries = mutableListOf<RawPlayerEntry>()
        val tsdbAwayBenchEntries = mutableListOf<RawPlayerEntry>()
        val lineupArr = tsdbLineupJson?.optJSONArray("lineup")
        if (lineupArr != null && lineupArr.length() >= 11) {
            for (i in 0 until lineupArr.length()) {
                val obj = lineupArr.optJSONObject(i) ?: continue
                val pName = obj.optString("strPlayer", "").trim()
                if (pName.isBlank()) continue
                val squadNum = obj.optString("intSquadNumber", "0").toIntOrNull() ?: (i + 1)
                val isSub = obj.optString("strSubstitute", "No").equals("Yes", ignoreCase = true)
                val teamName = obj.optString("strTeam", "")
                val pos = obj.optString("strPosition", "M")
                val isHomeMatch = FootballRepository.areSameClubNames(teamName, match.homeTeamName) ||
                    teamName.contains(match.homeTeamName.take(4), ignoreCase = true)
                val isAwayMatch = FootballRepository.areSameClubNames(teamName, match.awayTeamName) ||
                    teamName.contains(match.awayTeamName.take(4), ignoreCase = true)
                val scope = if (isHomeMatch) homeScope else awayScope
                val cutout = obj.optString("strCutout", "").takeIf { it.startsWith("http") }
                    ?: obj.optString("strThumb", "").takeIf { it.startsWith("http") }
                    ?: obj.optString("strRender", "").takeIf { it.startsWith("http") }
                    ?: resolveCuratedOrCachedPlayerPhoto(pName, scopeKey = scope)
                val entry = RawPlayerEntry(name = pName, jersey = squadNum, positionAbbr = pos, photoUrl = cutout)
                if (isHomeMatch) {
                    if (isSub) tsdbHomeBenchEntries.add(entry) else tsdbHomeEntries.add(entry)
                } else if (isAwayMatch) {
                    if (isSub) tsdbAwayBenchEntries.add(entry) else tsdbAwayEntries.add(entry)
                }
            }
        }

        if (tsdbHomeEntries.size >= 11 && tsdbAwayEntries.size >= 11) {
            val rawHomeStarting = mapFormationToPitchNodesFromEntries(
                teamKey = "home_${match.matchId}",
                formation = "",
                entries = tsdbHomeEntries.take(11),
                teamSquad = tsdbHomeSquad,
                goalsScored = homeGoals,
                seed = seed,
                isPlayedOrLive = isPlayedOrLive
            )
            val rawAwayStarting = mapFormationToPitchNodesFromEntries(
                teamKey = "away_${match.matchId}",
                formation = "",
                entries = tsdbAwayEntries.take(11),
                teamSquad = tsdbAwaySquad,
                goalsScored = awayGoals,
                seed = seed + 31,
                isPlayedOrLive = isPlayedOrLive
            )
            val (homeStarting, awayStarting, homeAvg, awayAvg) = finalizeMvpAndTeamRatings(
                rawHomeStarting,
                rawAwayStarting,
                isPlayedOrLive = isPlayedOrLive
            )
            val homeBench = tsdbHomeBenchEntries.take(9).mapIndexed { idx, entry ->
                val photo = entry.photoUrl
                    .ifBlank { resolvePlayerPhotoFromSquad(entry.name, tsdbHomeSquad, teamScope = homeScope) }
                    .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = homeScope) }
                PitchPlayerNode(
                    playerId = "h_sub_$idx",
                    name = entry.name,
                    shortName = extractShortPlayerName(entry.name),
                    jerseyNumber = entry.jersey,
                    positionCode = entry.positionAbbr,
                    rowIndex = 5,
                    colIndex = idx,
                    colCountInRow = tsdbHomeBenchEntries.size.coerceAtMost(9),
                    rating = 0.0,
                    subbedOnMinute = null,
                    photoUrl = photo
                )
            }
            val awayBench = tsdbAwayBenchEntries.take(9).mapIndexed { idx, entry ->
                val photo = entry.photoUrl
                    .ifBlank { resolvePlayerPhotoFromSquad(entry.name, tsdbAwaySquad, teamScope = awayScope) }
                    .ifBlank { resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = awayScope) }
                PitchPlayerNode(
                    playerId = "a_sub_$idx",
                    name = entry.name,
                    shortName = extractShortPlayerName(entry.name),
                    jerseyNumber = entry.jersey,
                    positionCode = entry.positionAbbr,
                    rowIndex = 5,
                    colIndex = idx,
                    colCountInRow = tsdbAwayBenchEntries.size.coerceAtMost(9),
                    rating = 0.0,
                    subbedOnMinute = null,
                    photoUrl = photo
                )
            }
            val tsdbConfirmed = isPlayedOrLive
            val (headline, subtext, _) = buildLineupStatusMetadata(
                match = match,
                isConfirmed = tsdbConfirmed,
                hasSofascoreRatings = false,
                isPlayedOrLive = isPlayedOrLive
            )
            return MatchLineupsData(
                isConfirmed = tsdbConfirmed,
                availability = if (tsdbConfirmed) LineupAvailability.OFFICIAL else LineupAvailability.UNCONFIRMED,
                lineupStatus = if (tsdbConfirmed) LineupStatus.CONFIRMED else LineupStatus.PROBABLE_SQUAD,
                homeFormation = "",
                awayFormation = "",
                homeCoach = "",
                awayCoach = "",
                homeStartingXI = homeStarting,
                awayStartingXI = awayStarting,
                homeBench = homeBench,
                awayBench = awayBench,
                missingPlayers = emptyList(),
                homeAvgRating = homeAvg,
                awayAvgRating = awayAvg,
                lineupStatusHeadline = headline,
                lineupStatusSubtext = subtext,
                ratingSourceLabel = ""
            )
        }

        // Honest empty state: NEVER fabricate club squad templates or claim confirmed lineups without upstream data
        return MatchLineupsData(
            isConfirmed = false,
            availability = LineupAvailability.UNAVAILABLE,
            lineupStatus = LineupStatus.UNAVAILABLE,
            homeFormation = "",
            awayFormation = "",
            homeCoach = "",
            awayCoach = "",
            homeStartingXI = emptyList(),
            awayStartingXI = emptyList(),
            homeBench = emptyList(),
            awayBench = emptyList(),
            missingPlayers = emptyList(),
            homeAvgRating = 0.0,
            awayAvgRating = 0.0,
            lineupStatusHeadline = "Lineups not published yet",
            lineupStatusSubtext = "Official starting XIs typically arrive 45-60 minutes before kickoff.",
            ratingSourceLabel = ""
        )
    }

    private data class FinalizedLineupRatings(
        val homeXI: List<PitchPlayerNode>,
        val awayXI: List<PitchPlayerNode>,
        val homeAvg: Double,
        val awayAvg: Double
    )

    private fun finalizeMvpAndTeamRatings(
        homeXI: List<PitchPlayerNode>,
        awayXI: List<PitchPlayerNode>,
        isPlayedOrLive: Boolean = true
    ): FinalizedLineupRatings {
        val allNodes = homeXI + awayXI
        val ratedNodes = allNodes.filter { it.rating > 0.0 }
        val mvpPlayerId = if (isPlayedOrLive && ratedNodes.isNotEmpty()) {
            ratedNodes.maxByOrNull { it.rating + (it.goals * 0.25) + (it.assists * 0.1) }?.playerId
        } else null
        val updatedHome = homeXI.map { node ->
            node.copy(
                isMvp = isPlayedOrLive && mvpPlayerId != null && node.playerId == mvpPlayerId
            )
        }
        val updatedAway = awayXI.map { node ->
            node.copy(
                isMvp = isPlayedOrLive && mvpPlayerId != null && node.playerId == mvpPlayerId
            )
        }
        val ratedHome = updatedHome.filter { it.rating > 0.0 }
        val ratedAway = updatedAway.filter { it.rating > 0.0 }
        val homeAvg = if (ratedHome.isNotEmpty()) {
            Math.round(ratedHome.map { it.rating }.average() * 10.0) / 10.0
        } else 0.0
        val awayAvg = if (ratedAway.isNotEmpty()) {
            Math.round(ratedAway.map { it.rating }.average() * 10.0) / 10.0
        } else 0.0
        return FinalizedLineupRatings(updatedHome, updatedAway, homeAvg, awayAvg)
    }

    internal fun parseFormationLines(formation: String): List<Int> {
        val cleaned = formation.trim().replace(Regex("[^0-9-]"), "")
        val parsed = cleaned.split("-").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..6 }
        val validOutfield = if (parsed.size in 2..5 && parsed.sum() == 10) {
            parsed
        } else {
            listOf(4, 3, 3)
        }
        return listOf(1) + validOutfield
    }

    private data class FormationSlotSpec(
        val slotIndex: Int,
        val rowIdx: Int,
        val colIdx: Int,
        val countInLine: Int,
        val posCode: String
    )

    private fun normalizeTacticalRole(rawPos: String): String {
        val p = rawPos.trim().uppercase(Locale.ROOT)
            .replace(" ", "")
            .replace("_", "-")
        return when (p) {
            "G", "GK", "GOALKEEPER" -> "GK"
            "LB", "LFB", "DL", "D-L" -> "LB"
            "RB", "RFB", "DR", "D-R" -> "RB"
            "LWB", "WBL" -> "LWB"
            "RWB", "WBR" -> "RWB"
            "LCB", "CD-L", "CB-L", "DCL", "D-CL" -> "LCB"
            "RCB", "CD-R", "CB-R", "DCR", "D-CR" -> "RCB"
            "CB", "CD", "DC", "SW", "CENTRE-BACK", "CENTER-BACK" -> "CB"
            "D", "DF", "DEF", "DEFENDER" -> "DF"
            "LDM", "DM-L", "CDM-L", "DML" -> "LDM"
            "RDM", "DM-R", "CDM-R", "DMR" -> "RDM"
            "CDM", "DM", "DMC", "HOLDING" -> "CDM"
            "LCM", "CM-L", "MCL" -> "LCM"
            "RCM", "CM-R", "MCR" -> "RCM"
            "CM", "MC" -> "CM"
            "LM", "ML", "M-L" -> "LM"
            "RM", "MR", "M-R" -> "RM"
            "LAM", "AM-L", "CAM-L", "AML" -> "LAM"
            "RAM", "AM-R", "CAM-R", "AMR" -> "RAM"
            "CAM", "AM", "AMC", "SS" -> "CAM"
            "M", "MF", "MID", "MIDFIELDER" -> "MF"
            "LW", "LF", "FW-L", "F-L", "W-L", "LEFTWING", "LEFTWINGER" -> "LW"
            "RW", "RF", "FW-R", "F-R", "W-R", "RIGHTWING", "RIGHTWINGER" -> "RW"
            "W", "WG", "WINGER" -> "W"
            "LST", "ST-L", "CF-L", "F-CL" -> "LST"
            "RST", "ST-R", "CF-R", "F-CR" -> "RST"
            "ST", "CF", "STRIKER", "CENTER-FORWARD", "CENTRE-FORWARD" -> "ST"
            "F", "FW", "FWD", "FORWARD", "A", "ATT" -> "FW"
            else -> p
        }
    }

    private fun isSpecificTacticalRole(normalizedRole: String): Boolean {
        return normalizedRole in setOf(
            "GK", "LB", "RB", "LWB", "RWB", "LCB", "CB", "RCB",
            "LDM", "CDM", "RDM", "LCM", "CM", "RCM", "LM", "RM",
            "LAM", "CAM", "RAM", "LW", "RW", "W", "LST", "ST", "RST"
        )
    }

    private fun computeRoleSlotAffinity(
        rawPos: String,
        slotPosCode: String,
        formationPlace: Int
    ): Int {
        val role = normalizeTacticalRole(rawPos)
        if (slotPosCode == "GK") {
            return when {
                role == "GK" -> 200
                formationPlace == 1 -> 150
                else -> -250
            }
        }
        if (role == "GK") return -250
        if (role == slotPosCode) return 120

        return when (slotPosCode) {
            "LCB" -> when (role) {
                "CB" -> 105
                "RCB" -> 80
                "DF" -> 82
                "LB" -> 35
                "LWB" -> 18
                "RB", "RWB" -> 10
                "CDM", "LDM", "RDM" -> -25
                "CM", "LCM", "RCM", "LM", "RM", "MF" -> -65
                else -> -95
            }
            "CB" -> when (role) {
                "LCB", "RCB" -> 100
                "DF" -> 82
                "LB", "RB" -> 30
                "LWB", "RWB" -> 15
                "CDM", "LDM", "RDM" -> -25
                "CM", "LCM", "RCM", "LM", "RM", "MF" -> -65
                else -> -95
            }
            "RCB" -> when (role) {
                "CB" -> 105
                "LCB" -> 80
                "DF" -> 82
                "RB" -> 35
                "RWB" -> 18
                "LB", "LWB" -> 10
                "CDM", "LDM", "RDM" -> -25
                "CM", "LCM", "RCM", "LM", "RM", "MF" -> -65
                else -> -95
            }
            "LB", "LWB" -> when (role) {
                "LB", "LWB" -> 115
                "DF" -> 76
                "LM" -> 65
                "LCB" -> 42
                "CB" -> 30
                "RB", "RWB" -> 15
                "LW" -> 15
                "CDM", "LCM", "CM", "MF" -> -35
                else -> -85
            }
            "RB", "RWB" -> when (role) {
                "RB", "RWB" -> 115
                "DF" -> 76
                "RM" -> 65
                "RCB" -> 42
                "CB" -> 30
                "LB", "LWB" -> 15
                "RW" -> 15
                "CDM", "RCM", "CM", "MF" -> -35
                else -> -85
            }
            "LDM" -> when (role) {
                "CDM" -> 110
                "RDM" -> 95
                "LCM" -> 86
                "CM" -> 80
                "RCM" -> 72
                "MF" -> 72
                "LM" -> 28
                "LAM", "CAM" -> -30
                "RM", "RAM" -> -40
                "LW", "RW", "W", "ST", "LST", "RST", "FW" -> -110
                "CB", "LCB", "RCB", "LB", "RB", "LWB", "RWB", "DF" -> -45
                else -> -85
            }
            "CDM" -> when (role) {
                "LDM", "RDM" -> 110
                "CM", "LCM", "RCM" -> 82
                "MF" -> 74
                "LM", "RM" -> 22
                "CAM", "LAM", "RAM" -> -35
                "LW", "RW", "W", "ST", "LST", "RST", "FW" -> -110
                "CB", "LCB", "RCB", "LB", "RB", "LWB", "RWB", "DF" -> -45
                else -> -85
            }
            "RDM" -> when (role) {
                "CDM" -> 110
                "LDM" -> 95
                "RCM" -> 86
                "CM" -> 80
                "LCM" -> 72
                "MF" -> 72
                "RM" -> 28
                "RAM", "CAM" -> -30
                "LM", "LAM" -> -40
                "LW", "RW", "W", "ST", "LST", "RST", "FW" -> -110
                "CB", "LCB", "RCB", "LB", "RB", "LWB", "RWB", "DF" -> -45
                else -> -85
            }
            "LCM" -> when (role) {
                "CM" -> 104
                "LDM" -> 92
                "CDM" -> 86
                "RCM" -> 82
                "RDM" -> 76
                "MF" -> 76
                "LAM" -> 70
                "CAM" -> 64
                "LM" -> 58
                "RAM", "RM" -> 35
                "LW", "W" -> 15
                "CB", "LCB", "RCB", "LB", "RB", "DF" -> -50
                else -> -80
            }
            "CM" -> when (role) {
                "LCM", "RCM" -> 105
                "CDM", "LDM", "RDM" -> 88
                "MF" -> 78
                "CAM", "LAM", "RAM" -> 65
                "LM", "RM" -> 52
                "CB", "LCB", "RCB", "LB", "RB", "DF" -> -50
                else -> -80
            }
            "RCM" -> when (role) {
                "CM" -> 104
                "RDM" -> 92
                "CDM" -> 86
                "LCM" -> 82
                "LDM" -> 76
                "MF" -> 76
                "RAM" -> 70
                "CAM" -> 64
                "RM" -> 58
                "LAM", "LM" -> 35
                "RW", "W" -> 15
                "CB", "LCB", "RCB", "LB", "RB", "DF" -> -50
                else -> -80
            }
            "LM" -> when (role) {
                "LWB" -> 108
                "LW" -> 98
                "LAM" -> 82
                "LB" -> 74
                "W" -> 72
                "MF" -> 66
                "LCM" -> 60
                "CM", "CAM" -> 48
                "RM", "RWB", "RB", "RW" -> 10
                "CDM", "LDM", "RDM" -> -45
                "DF" -> 20
                "CB", "LCB", "RCB" -> -65
                else -> -65
            }
            "RM" -> when (role) {
                "RWB" -> 108
                "RW" -> 98
                "RAM" -> 82
                "RB" -> 74
                "W" -> 72
                "MF" -> 66
                "RCM" -> 60
                "CM", "CAM" -> 48
                "LM", "LWB", "LB", "LW" -> 10
                "CDM", "LDM", "RDM" -> -45
                "DF" -> 20
                "CB", "LCB", "RCB" -> -65
                else -> -65
            }
            "LAM" -> when (role) {
                "CAM" -> 106
                "LW" -> 98
                "LM" -> 88
                "RAM" -> 80
                "W" -> 76
                "LCM", "CM" -> 65
                "MF" -> 62
                "FW" -> 45
                "ST", "LST", "RST" -> 15
                "RW", "RM" -> 30
                "CDM", "LDM", "RDM" -> -95
                else -> -105
            }
            "CAM", "AM" -> when (role) {
                "LAM", "RAM" -> 108
                "CM", "LCM", "RCM" -> 66
                "MF" -> 62
                "LW", "RW", "LM", "RM", "W" -> 56
                "FW" -> 35
                "ST", "LST", "RST" -> 10
                "CDM", "LDM", "RDM" -> -95
                else -> -105
            }
            "RAM" -> when (role) {
                "CAM" -> 106
                "RW" -> 98
                "RM" -> 88
                "LAM" -> 80
                "W" -> 76
                "RCM", "CM" -> 65
                "MF" -> 62
                "FW" -> 45
                "ST", "LST", "RST" -> 15
                "LW", "LM" -> 30
                "CDM", "LDM", "RDM" -> -95
                else -> -105
            }
            "LW" -> when (role) {
                "LM" -> 96
                "LAM" -> 92
                "W" -> 88
                "FW" -> 76
                "LST" -> 62
                "LWB" -> 55
                "CAM" -> 52
                "ST", "RST" -> 36
                "RW", "RM", "RAM" -> 24
                "MF", "CM", "LCM" -> 16
                "CDM", "LDM", "RDM" -> -105
                else -> -110
            }
            "RW" -> when (role) {
                "RM" -> 96
                "RAM" -> 92
                "W" -> 88
                "FW" -> 76
                "RST" -> 62
                "RWB" -> 55
                "CAM" -> 52
                "ST", "LST" -> 36
                "LW", "LM", "LAM" -> 24
                "MF", "CM", "RCM" -> 16
                "CDM", "LDM", "RDM" -> -105
                else -> -110
            }
            "LST" -> when (role) {
                "ST" -> 112
                "RST" -> 98
                "FW" -> 96
                "LW" -> 64
                "RW", "W" -> 50
                "CAM", "LAM" -> 24
                "RAM", "LM", "RM", "MF", "CM" -> -20
                "CDM", "LDM", "RDM" -> -95
                else -> -110
            }
            "RST" -> when (role) {
                "ST" -> 112
                "LST" -> 98
                "FW" -> 96
                "RW" -> 64
                "LW", "W" -> 50
                "CAM", "RAM" -> 24
                "LAM", "LM", "RM", "MF", "CM" -> -20
                "CDM", "LDM", "RDM" -> -95
                else -> -110
            }
            "ST", "FW" -> when (role) {
                "ST", "LST", "RST" -> 114
                "FW" -> 96
                "LW", "RW", "W" -> 52
                "CAM", "LAM", "RAM" -> 20
                "LM", "RM", "CM", "LCM", "RCM", "MF" -> -25
                "CDM", "LDM", "RDM" -> -95
                else -> -110
            }
            else -> when (role) {
                "MF" -> 40
                "DF", "FW" -> 20
                else -> 0
            }
        } + computeFormationPlaceBandBonus(formationPlace, slotPosCode)
    }

    private fun computeFormationPlaceBandBonus(formationPlace: Int, slotPosCode: String): Int {
        if (formationPlace !in 2..11) return 0
        val isDefenseSlot = slotPosCode in setOf("LB", "RB", "LCB", "CB", "RCB", "LWB", "RWB", "DF")
        val isMidfieldSlot = slotPosCode in setOf("CDM", "LDM", "RDM", "CM", "LCM", "RCM", "LM", "RM", "CAM", "LAM", "RAM", "AM", "MF")
        val isAttackSlot = slotPosCode in setOf("LW", "RW", "ST", "LST", "RST", "FW", "CAM", "LAM", "RAM")
        val isDefensiveMidSlot = slotPosCode in setOf("CDM", "LDM", "RDM")
        return when (formationPlace) {
            in 2..5 -> when {
                isDefenseSlot -> 24
                isAttackSlot -> -24
                else -> 0
            }
            in 6..8 -> when {
                isMidfieldSlot -> 16
                else -> 0
            }
            in 9..11 -> when {
                isAttackSlot -> 24
                isDefenseSlot || isDefensiveMidSlot -> -24
                else -> 0
            }
            else -> 0
        }
    }

    private fun assignEntriesToFormationSlots(
        slots: List<FormationSlotSpec>,
        entries: List<RawPlayerEntry>,
        lines: List<Int>
    ): List<RawPlayerEntry> {
        if (slots.isEmpty()) return emptyList()
        val slotCount = slots.size
        val assigned = arrayOfNulls<RawPlayerEntry>(slotCount)
        val assignedOrigIdx = IntArray(slotCount) { -1 }
        val usedEntry = BooleanArray(entries.size) { false }

        // 1. Respect explicit API-Football grid coordinates ("row:col", 1-based) when valid
        for (eIdx in entries.indices) {
            val gridRaw = entries[eIdx].gridCoord.trim()
            if (gridRaw.contains(":")) {
                val r = gridRaw.substringBefore(":").toIntOrNull()
                val c = gridRaw.substringAfter(":").toIntOrNull()
                if (r != null && c != null && r in 1..lines.size) {
                    val targetRow = r - 1
                    val targetCol = c - 1
                    if (targetCol in 0 until lines[targetRow]) {
                        val slotIdx = slots.indexOfFirst { it.rowIdx == targetRow && it.colIdx == targetCol }
                        if (slotIdx >= 0 && assigned[slotIdx] == null) {
                            assigned[slotIdx] = entries[eIdx]
                            assignedOrigIdx[slotIdx] = eIdx
                            usedEntry[eIdx] = true
                        }
                    }
                }
            }
        }

        // 2. Always lock the Goalkeeper into slot 0 (row 0, col 0) if unassigned
        val gkSlotIdx = slots.indexOfFirst { it.rowIdx == 0 && it.colIdx == 0 }
        if (gkSlotIdx >= 0 && assigned[gkSlotIdx] == null) {
            var bestGkIdx = -1
            var bestGkScore = Int.MIN_VALUE
            for (eIdx in entries.indices) {
                if (!usedEntry[eIdx]) {
                    val role = normalizeTacticalRole(entries[eIdx].positionAbbr)
                    val score = when {
                        role == "GK" -> 300 - eIdx
                        entries[eIdx].formationPlace == 1 -> 200 - eIdx
                        else -> -eIdx
                    }
                    if (score > bestGkScore) {
                        bestGkScore = score
                        bestGkIdx = eIdx
                    }
                }
            }
            if (bestGkIdx >= 0) {
                assigned[gkSlotIdx] = entries[bestGkIdx]
                assignedOrigIdx[gkSlotIdx] = bestGkIdx
                usedEntry[bestGkIdx] = true
            }
        }

        // 3. Check whether remaining entries carry meaningful role tags (specific or coarse DF/MF/FW)
        val openSlotIndices = mutableListOf<Int>()
        for (sIdx in 0 until slotCount) {
            if (assigned[sIdx] == null) openSlotIndices.add(sIdx)
        }
        val freeEntryIndices = mutableListOf<Int>()
        for (eIdx in entries.indices) {
            if (!usedEntry[eIdx]) freeEntryIndices.add(eIdx)
        }

        val hasRoleInfo = freeEntryIndices.any { eIdx ->
            val norm = normalizeTacticalRole(entries[eIdx].positionAbbr)
            isSpecificTacticalRole(norm) || norm in setOf("DF", "MF", "FW")
        }

        if (hasRoleInfo && openSlotIndices.isNotEmpty() && freeEntryIndices.isNotEmpty()) {
            // Greedy highest-affinity initial match (more specific roles win ties, then formationPlace, then original index)
            val slotTaken = BooleanArray(slotCount) { assigned[it] != null }
            val candidates = mutableListOf<Triple<Int, Int, Int>>() // (score, slotIdx, entryIdx)
            for (sIdx in openSlotIndices) {
                val slot = slots[sIdx]
                for (eIdx in freeEntryIndices) {
                    val entry = entries[eIdx]
                    val score = computeRoleSlotAffinity(entry.positionAbbr, slot.posCode, entry.formationPlace)
                    candidates.add(Triple(score, sIdx, eIdx))
                }
            }
            candidates.sortWith(
                compareByDescending<Triple<Int, Int, Int>> { it.first }
                    .thenByDescending { isSpecificTacticalRole(normalizeTacticalRole(entries[it.third].positionAbbr)) }
                    .thenBy { entries[it.third].formationPlace }
                    .thenBy { it.third }
                    .thenBy { it.second }
            )
            for (cand in candidates) {
                val sIdx = cand.second
                val eIdx = cand.third
                if (!slotTaken[sIdx] && !usedEntry[eIdx]) {
                    assigned[sIdx] = entries[eIdx]
                    assignedOrigIdx[sIdx] = eIdx
                    slotTaken[sIdx] = true
                    usedEntry[eIdx] = true
                }
            }

            // Deterministic pairwise swap refinement to maximize total tactical affinity across all open slots
            var improved = true
            var pass = 0
            while (improved && pass < 24) {
                improved = false
                pass++
                for (i in 0 until openSlotIndices.size) {
                    val slotA = openSlotIndices[i]
                    val entryA = assigned[slotA] ?: continue
                    val scoreAA = computeRoleSlotAffinity(entryA.positionAbbr, slots[slotA].posCode, entryA.formationPlace)
                    for (j in i + 1 until openSlotIndices.size) {
                        val slotB = openSlotIndices[j]
                        val entryB = assigned[slotB] ?: continue
                        val scoreBB = computeRoleSlotAffinity(entryB.positionAbbr, slots[slotB].posCode, entryB.formationPlace)
                        val scoreAB = computeRoleSlotAffinity(entryA.positionAbbr, slots[slotB].posCode, entryA.formationPlace)
                        val scoreBA = computeRoleSlotAffinity(entryB.positionAbbr, slots[slotA].posCode, entryB.formationPlace)
                        if (scoreAB + scoreBA > scoreAA + scoreBB) {
                            assigned[slotA] = entryB
                            assigned[slotB] = entryA
                            val tmpIdx = assignedOrigIdx[slotA]
                            assignedOrigIdx[slotA] = assignedOrigIdx[slotB]
                            assignedOrigIdx[slotB] = tmpIdx
                            improved = true
                        }
                    }
                }
            }
        } else {
            // Sequential fallback when no tactical position tags exist
            var cursor = 0
            for (sIdx in openSlotIndices) {
                if (cursor < freeEntryIndices.size) {
                    val eIdx = freeEntryIndices[cursor]
                    assigned[sIdx] = entries[eIdx]
                    assignedOrigIdx[sIdx] = eIdx
                    usedEntry[eIdx] = true
                    cursor++
                }
            }
        }

        // Fill any remaining unassigned slots safely with remaining entries or positional placeholder
        var fallbackCursor = 0
        val result = mutableListOf<RawPlayerEntry>()
        for (sIdx in 0 until slotCount) {
            val existing = assigned[sIdx]
            if (existing != null) {
                result.add(existing)
            } else {
                while (fallbackCursor < entries.size && usedEntry[fallbackCursor]) {
                    fallbackCursor++
                }
                if (fallbackCursor < entries.size) {
                    usedEntry[fallbackCursor] = true
                    result.add(entries[fallbackCursor])
                } else {
                    result.add(
                        RawPlayerEntry(
                            name = slots[sIdx].posCode,
                            jersey = sIdx + 1,
                            positionAbbr = slots[sIdx].posCode
                        )
                    )
                }
            }
        }
        return result
    }

    internal fun mapFormationToPitchNodesFromEntries(
        teamKey: String,
        formation: String,
        entries: List<RawPlayerEntry>,
        teamSquad: List<RawPlayerEntry> = emptyList(),
        goalsScored: Int,
        seed: Int,
        isPlayedOrLive: Boolean = true
    ): List<PitchPlayerNode> {
        // Parse e.g. "4-4-2" -> [1, 4, 4, 2], "4-1-4-1" -> [1, 4, 1, 4, 1], "3-4-2-1" -> [1, 3, 4, 2, 1], "4-2-3-1" -> [1, 4, 2, 3, 1]
        val lines = parseFormationLines(formation)
        val totalRows = lines.size
        fun resolvePositionLabelForCoordinate(rowIdx: Int, colIdx: Int, countInLine: Int): String {
            if (rowIdx == 0) return "GK"
            if (rowIdx == 1) {
                return when (countInLine) {
                    3 -> listOf("LCB", "CB", "RCB").getOrElse(colIdx) { "CB" }
                    5 -> listOf("LWB", "LCB", "CB", "RCB", "RWB").getOrElse(colIdx) { "CB" }
                    else -> listOf("LB", "LCB", "RCB", "RB").getOrElse(colIdx) { "DF" }
                }
            }
            if (rowIdx == totalRows - 1) {
                return when (countInLine) {
                    1 -> "ST"
                    2 -> listOf("LST", "RST").getOrElse(colIdx) { "ST" }
                    3 -> listOf("LW", "ST", "RW").getOrElse(colIdx) { "FW" }
                    else -> "FW"
                }
            }
            if (totalRows == 5 && rowIdx == 2) {
                return when (countInLine) {
                    1 -> "CDM"
                    2 -> listOf("LDM", "RDM").getOrElse(colIdx) { "CDM" }
                    4 -> listOf("LM", "LCM", "RCM", "RM").getOrElse(colIdx) { "CM" }
                    else -> listOf("LCM", "CDM", "RCM").getOrElse(colIdx) { "CM" }
                }
            }
            if (totalRows == 5 && rowIdx == 3) {
                return when (countInLine) {
                    2 -> listOf("LAM", "RAM").getOrElse(colIdx) { "CAM" }
                    3 -> listOf("LW", "CAM", "RW").getOrElse(colIdx) { "CAM" }
                    4 -> listOf("LM", "LAM", "RAM", "RM").getOrElse(colIdx) { "AM" }
                    else -> "CAM"
                }
            }
            return when (countInLine) {
                4 -> listOf("LM", "LCM", "RCM", "RM").getOrElse(colIdx) { "CM" }
                5 -> listOf("LWB", "LCM", "CDM", "RCM", "RWB").getOrElse(colIdx) { "CM" }
                else -> listOf("LCM", "CDM", "RCM").getOrElse(colIdx) { "CM" }
            }
        }

        val slots = mutableListOf<FormationSlotSpec>()
        var slotCounter = 0
        for (rowIdx in lines.indices) {
            val countInLine = lines[rowIdx]
            for (colIdx in 0 until countInLine) {
                slots.add(
                    FormationSlotSpec(
                        slotIndex = slotCounter,
                        rowIdx = rowIdx,
                        colIdx = colIdx,
                        countInLine = countInLine,
                        posCode = resolvePositionLabelForCoordinate(rowIdx, colIdx, countInLine)
                    )
                )
                slotCounter++
            }
        }

        val orderedEntries = assignEntriesToFormationSlots(
            slots = slots,
            entries = entries,
            lines = lines
        )

        val nodes = mutableListOf<PitchPlayerNode>()

        for (slotIdx in slots.indices) {
            val slot = slots[slotIdx]
            val entry = orderedEntries[slotIdx]

            // Preserve genuine goals and assists independently (never suppress assists when team has no recorded player goals)
            val playerGoals = if (!isPlayedOrLive) 0 else entry.goals
            val playerAssists = if (!isPlayedOrLive) 0 else entry.assists
            val yellowCard = isPlayedOrLive && entry.yellowCard
            val subbedOffMin = if (isPlayedOrLive) entry.subbedOffMin else null

            val clampedRating = when {
                entry.sofascoreRating != null && entry.sofascoreRating > 0.0 ->
                    entry.sofascoreRating.coerceIn(1.0, 10.0)
                else -> 0.0
            }

            // Strict Cutout Priority (scoped per teamKey, never substring-guessed):
            // 1. media.api-sports.io -> 2. thesportsdb.com squad cutout -> 3. a.espncdn.com / imagecache.365scores.com -> 4. team-scoped cached non-sofascore -> 5. explicit entry photoUrl
            val resolvedPhoto = when {
                isTopTierCutoutPhoto(entry.photoUrl) -> entry.photoUrl
                else -> {
                    val squadCutout = resolvePlayerPhotoFromSquad(entry.name, teamSquad, teamScope = teamKey)
                    val reliableExisting = entry.photoUrl.takeIf { isReliableNonSofascorePhoto(it) }.orEmpty()
                    val cachedReliable = resolveCuratedOrCachedPlayerPhoto(entry.name, scopeKey = teamKey)
                        .takeIf { it.isNotBlank() && !it.contains("api.sofascore.com", ignoreCase = true) }
                        .orEmpty()
                    squadCutout
                        .ifBlank { reliableExisting }
                        .ifBlank { cachedReliable }
                        .ifBlank { entry.photoUrl }
                }
            }

            nodes.add(
                PitchPlayerNode(
                    playerId = "${teamKey}_$slotIdx",
                    name = entry.name,
                    shortName = extractShortPlayerName(entry.name),
                    jerseyNumber = entry.jersey,
                    positionCode = slot.posCode,
                    rowIndex = slot.rowIdx,
                    colIndex = slot.colIdx,
                    colCountInRow = slot.countInLine,
                    rating = Math.round(clampedRating * 10.0) / 10.0,
                    goals = playerGoals,
                    assists = playerAssists,
                    hasYellowCard = yellowCard,
                    hasRedCard = isPlayedOrLive && entry.redCard,
                    subbedOffMinute = subbedOffMin,
                    photoUrl = resolvedPhoto,
                    isCaptain = entry.isCaptain,
                    minutesPlayed = entry.minutesPlayed,
                    shotsTotal = entry.shotsTotal,
                    shotsOnTarget = entry.shotsOnTarget,
                    expectedGoals = entry.expectedGoals,
                    expectedGoalsOnTarget = entry.expectedGoalsOnTarget,
                    passesAccurate = entry.passesAccurate,
                    passesTotal = entry.passesTotal,
                    touches = entry.touches,
                    duelsWon = entry.duelsWon,
                    saves = entry.saves,
                    passAccuracyPct = entry.passAccuracyPct,
                    availableStats = entry.availableStats
                )
            )
        }
        return nodes
    }

    private fun extractShortPlayerName(fullName: String): String {
        val cleaned = fullName.replace(Regex("#\\d+"), "").trim()
        val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> fullName.trim()
            parts.size == 1 -> parts.first()
            parts.last().equals("Júnior", ignoreCase = true) || parts.last().equals("Jr.", ignoreCase = true) -> parts.first()
            else -> parts.last()
        }
    }

    private fun parseApiFootballLineups(
        match: FootballMatch,
        apiFootballFixtureJson: JSONObject?,
        tsdbHomeSquad: List<RawPlayerEntry>,
        tsdbAwaySquad: List<RawPlayerEntry>,
        homeGoals: Int,
        awayGoals: Int,
        seed: Int,
        isPlayedOrLive: Boolean
    ): MatchLineupsData? {
        val lineupsArr = apiFootballFixtureJson?.optJSONArray("lineups")
            ?: apiFootballFixtureJson?.optJSONArray("response")
            ?: return null
        if (lineupsArr.length() == 0) return null

        var homeLineupObj: JSONObject? = null
        var awayLineupObj: JSONObject? = null
        for (i in 0 until lineupsArr.length()) {
            val lObj = lineupsArr.optJSONObject(i) ?: continue
            val tName = lObj.optJSONObject("team")?.optString("name", "").orEmpty()
            if (tName.isNotBlank()) {
                if (FootballRepository.areSameClubNames(tName, match.homeTeamName)) homeLineupObj = lObj
                else if (FootballRepository.areSameClubNames(tName, match.awayTeamName)) awayLineupObj = lObj
            }
        }
        if (homeLineupObj == null && awayLineupObj == null) {
            homeLineupObj = lineupsArr.optJSONObject(0)
            awayLineupObj = lineupsArr.optJSONObject(1)
        } else if (lineupsArr.length() >= 2 && (homeLineupObj == null || awayLineupObj == null)) {
            val first = lineupsArr.optJSONObject(0)
            val second = lineupsArr.optJSONObject(1)
            if (homeLineupObj == null) homeLineupObj = if (awayLineupObj === first) second else first
            if (awayLineupObj == null) awayLineupObj = if (homeLineupObj === second) first else second
        }

        // Index live player ratings, goals, assists, cards & deep telemetry from `players` array in API-Football fixture response
        data class ApiFootballPlayerTelemetry(
            val rating: Double?,
            val goals: Int,
            val assists: Int,
            val yellow: Boolean,
            val red: Boolean,
            val isCaptain: Boolean,
            val photoUrl: String,
            val minutesPlayed: Int,
            val shotsTotal: Int,
            val shotsOnTarget: Int,
            val expectedGoals: Double,
            val expectedGoalsOnTarget: Double,
            val passesAccurate: Int,
            val passesTotal: Int,
            val touches: Int,
            val duelsWon: Int,
            val saves: Int,
            val passAccuracyPct: Int?,
            val availableStats: Set<String>
        )
        val telemetryById = mutableMapOf<Int, ApiFootballPlayerTelemetry>()
        val telemetryByName = mutableMapOf<String, ApiFootballPlayerTelemetry>()
        val playersTeamsArr = apiFootballFixtureJson?.optJSONArray("players")
        if (playersTeamsArr != null) {
            for (tIdx in 0 until playersTeamsArr.length()) {
                val teamPlayersArr = playersTeamsArr.optJSONObject(tIdx)?.optJSONArray("players") ?: continue
                for (pIdx in 0 until teamPlayersArr.length()) {
                    val pItem = teamPlayersArr.optJSONObject(pIdx) ?: continue
                    val pObj = pItem.optJSONObject("player") ?: continue
                    val pId = pObj.optInt("id", 0)
                    val pName = pObj.optString("name", "").trim()
                    val pPhoto = pObj.optString("photo", "").takeIf { it.startsWith("http") }
                        ?: buildApiSportsPlayerPhotoUrl(pId.toLong())
                    val st = pItem.optJSONArray("statistics")?.optJSONObject(0)
                    val available = mutableSetOf<String>()

                    fun JSONObject?.optPresentInt(key: String): Int? {
                        if (this == null || !has(key) || isNull(key)) return null
                        val v = optInt(key, -1)
                        return if (v >= 0) v else null
                    }
                    fun JSONObject?.optPresentDouble(key: String): Double? {
                        if (this == null || !has(key) || isNull(key)) return null
                        val v = optDouble(key, Double.NaN)
                        return if (!v.isNaN() && v >= 0.0) v else null
                    }

                    val gamesObj = st?.optJSONObject("games")
                    val minutesVal = gamesObj.optPresentInt("minutes")?.also { available.add(PlayerStatKeys.MINUTES) } ?: 0
                    val ratingVal = gamesObj?.optString("rating", "")?.toDoubleOrNull()?.takeIf { it > 0.0 }
                    if (ratingVal != null) available.add(PlayerStatKeys.RATING)
                    val isCap = gamesObj?.optBoolean("captain", false) ?: false

                    val goalsObj = st?.optJSONObject("goals")
                    val gCount = goalsObj.optPresentInt("total") ?: 0
                    val aCount = goalsObj.optPresentInt("assists") ?: 0
                    val savesCount = goalsObj.optPresentInt("saves")?.also { available.add(PlayerStatKeys.SAVES) } ?: 0

                    val shotsObj = st?.optJSONObject("shots")
                    val shotsTotalVal = shotsObj.optPresentInt("total")?.also { available.add(PlayerStatKeys.SHOTS_TOTAL) } ?: 0
                    val shotsOnVal = shotsObj.optPresentInt("on")?.also { available.add(PlayerStatKeys.SHOTS_ON_TARGET) } ?: 0

                    val passesObj = st?.optJSONObject("passes")
                    val passesTotalVal = passesObj.optPresentInt("total")?.also { available.add(PlayerStatKeys.PASSES_TOTAL) } ?: 0
                    var passesAccVal = 0
                    var passAccuracyPctVal: Int? = null
                    val explicitAccurate = passesObj.optPresentInt("accurate")
                    if (explicitAccurate != null && (passesTotalVal == 0 || explicitAccurate <= passesTotalVal)) {
                        passesAccVal = explicitAccurate
                        available.add(PlayerStatKeys.PASSES_ACCURATE)
                    } else if (passesObj != null && passesObj.has("accuracy") && !passesObj.isNull("accuracy")) {
                        val rawAcc = passesObj.optString("accuracy", "").trim()
                        val hasPercentSign = rawAcc.contains("%")
                        val parsedAcc = rawAcc.replace("%", "").trim().toIntOrNull()
                        if (parsedAcc != null && parsedAcc >= 0) {
                            if (hasPercentSign) {
                                // Never treat pass accuracy percentage ("85%") as completed pass count
                                passAccuracyPctVal = parsedAcc.coerceIn(0, 100)
                                available.add(PlayerStatKeys.PASS_ACCURACY_PCT)
                            } else if (passesTotalVal > 0 && parsedAcc <= passesTotalVal) {
                                // API-Football /fixtures/players supplies integer completed passes in `passes.accuracy`
                                passesAccVal = parsedAcc
                                available.add(PlayerStatKeys.PASSES_ACCURATE)
                            } else if (parsedAcc in 0..100) {
                                // Value exceeds total passes -> percentage, never completed count
                                passAccuracyPctVal = parsedAcc
                                available.add(PlayerStatKeys.PASS_ACCURACY_PCT)
                            }
                        }
                    }

                    val duelsObj = st?.optJSONObject("duels")
                    val duelsWonVal = duelsObj.optPresentInt("won")?.also { available.add(PlayerStatKeys.DUELS_WON) } ?: 0
                    // Never substitute passesTotal for missing touches
                    val touchesVal = st.optPresentInt("touches")?.also { available.add(PlayerStatKeys.TOUCHES) } ?: 0
                    val xgVal = st.optPresentDouble("expected_goals")?.also { available.add(PlayerStatKeys.XG) } ?: 0.0
                    val xgotVal = st.optPresentDouble("expected_goals_on_target")?.also { available.add(PlayerStatKeys.XGOT) } ?: 0.0
                    val cardsObj = st?.optJSONObject("cards")
                    val yCount = cardsObj?.optInt("yellow", 0) ?: 0
                    val rCount = cardsObj?.optInt("red", 0) ?: 0
                    val tel = ApiFootballPlayerTelemetry(
                        rating = ratingVal,
                        goals = gCount,
                        assists = aCount,
                        yellow = yCount > 0,
                        red = rCount > 0,
                        isCaptain = isCap,
                        photoUrl = pPhoto,
                        minutesPlayed = minutesVal,
                        shotsTotal = shotsTotalVal,
                        shotsOnTarget = shotsOnVal,
                        expectedGoals = xgVal,
                        expectedGoalsOnTarget = xgotVal,
                        passesAccurate = passesAccVal,
                        passesTotal = passesTotalVal,
                        touches = touchesVal,
                        duelsWon = duelsWonVal,
                        saves = savesCount,
                        passAccuracyPct = passAccuracyPctVal,
                        availableStats = available
                    )
                    if (pId > 0) telemetryById[pId] = tel
                    if (pName.isNotBlank()) telemetryByName[normalizePlayerNameForMatch(pName)] = tel
                }
            }
        }

        fun parseSideEntries(
            lineupObj: JSONObject?,
            squadFallback: List<RawPlayerEntry>,
            teamScope: String
        ): Pair<List<RawPlayerEntry>, List<RawPlayerEntry>> {
            val startersWithGrid = mutableListOf<Pair<Int, RawPlayerEntry>>()
            val bench = mutableListOf<RawPlayerEntry>()
            val startArr = lineupObj?.optJSONArray("startXI")
            val subArr = lineupObj?.optJSONArray("substitutes")

            fun parsePlayerWrapper(wrapper: JSONObject?, idx: Int, isStarter: Boolean): Pair<Int, RawPlayerEntry>? {
                val pObj = wrapper?.optJSONObject("player") ?: return null
                val pName = pObj.optString("name", "").trim()
                if (pName.isBlank()) return null
                val pId = pObj.optInt("id", 0)
                val sofaId = pObj.optLong("sofascoreId", pObj.optLong("sofascore_id", 0L))
                val num = pObj.optInt("number", idx + 1)
                val posRaw = pObj.optString("pos", if (idx == 0 && isStarter) "G" else "M").uppercase(Locale.ROOT)
                val posCode = when (posRaw) {
                    "G" -> "GK"
                    "D" -> "DF"
                    "M" -> "MF"
                    "F" -> "FW"
                    else -> posRaw
                }
                val gridRaw = pObj.optString("grid", "").trim()
                val gridSortKey = if (gridRaw.contains(":")) {
                    val r = gridRaw.substringBefore(":").toIntOrNull() ?: (idx + 1)
                    val c = gridRaw.substringAfter(":").toIntOrNull() ?: 1
                    r * 100 + c
                } else {
                    (idx + 1) * 100
                }
                val tel = (if (pId > 0) telemetryById[pId] else null) ?: telemetryByName[normalizePlayerNameForMatch(pName)]
                val cacheScope = if (pId > 0) "apif:$pId" else teamScope
                val officialApiSportsPhoto = tel?.photoUrl?.takeIf { it.isNotBlank() }
                    ?: buildApiSportsPlayerPhotoUrl(pId.toLong())
                val sofascoreCutoutFallback = buildSofascorePlayerPhotoUrl(sofaId)
                val resolvedPhoto = officialApiSportsPhoto
                    .ifBlank { resolvePlayerPhotoFromSquad(pName, squadFallback, teamScope = teamScope) }
                    .ifBlank { resolveCuratedOrCachedPlayerPhoto(pName, scopeKey = cacheScope) }
                    .ifBlank { sofascoreCutoutFallback }
                if (resolvedPhoto.isNotBlank()) {
                    cachePlayerPhoto(pName, resolvedPhoto, scopeKey = cacheScope)
                }
                return gridSortKey to RawPlayerEntry(
                    name = pName,
                    jersey = num,
                    positionAbbr = posCode,
                    photoUrl = resolvedPhoto,
                    goals = tel?.goals ?: 0,
                    assists = tel?.assists ?: 0,
                    yellowCard = tel?.yellow ?: false,
                    redCard = tel?.red ?: false,
                    isCaptain = tel?.isCaptain ?: false,
                    sofascoreRating = tel?.rating,
                    minutesPlayed = tel?.minutesPlayed ?: 0,
                    shotsTotal = tel?.shotsTotal ?: 0,
                    shotsOnTarget = tel?.shotsOnTarget ?: 0,
                    expectedGoals = tel?.expectedGoals ?: 0.0,
                    expectedGoalsOnTarget = tel?.expectedGoalsOnTarget ?: 0.0,
                    passesAccurate = tel?.passesAccurate ?: 0,
                    passesTotal = tel?.passesTotal ?: 0,
                    touches = tel?.touches ?: 0,
                    duelsWon = tel?.duelsWon ?: 0,
                    saves = tel?.saves ?: 0,
                    gridCoord = gridRaw,
                    passAccuracyPct = tel?.passAccuracyPct,
                    availableStats = tel?.availableStats ?: emptySet()
                )
            }

            if (startArr != null) {
                for (i in 0 until startArr.length()) {
                    parsePlayerWrapper(startArr.optJSONObject(i), i, isStarter = true)?.let { startersWithGrid.add(it) }
                }
            }
            if (subArr != null) {
                for (i in 0 until subArr.length()) {
                    parsePlayerWrapper(subArr.optJSONObject(i), i, isStarter = false)?.let { bench.add(it.second) }
                }
            }
            val orderedStarters = startersWithGrid.sortedBy { it.first }.map { it.second }
            return orderedStarters to bench
        }

        val homeScope = match.homeTeamName.trim().lowercase(Locale.ROOT)
        val awayScope = match.awayTeamName.trim().lowercase(Locale.ROOT)
        val (homeStarters, homeBenchRaw) = parseSideEntries(homeLineupObj, tsdbHomeSquad, homeScope)
        val (awayStarters, awayBenchRaw) = parseSideEntries(awayLineupObj, tsdbAwaySquad, awayScope)
        if (homeStarters.isEmpty() && awayStarters.isEmpty()) return null

        val homeFormation = homeLineupObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()
        val awayFormation = awayLineupObj?.optString("formation", "")?.takeIf { it.contains("-") }.orEmpty()
        val homeCoach = homeLineupObj?.optJSONObject("coach")?.optString("name", "")?.takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val awayCoach = awayLineupObj?.optJSONObject("coach")?.optString("name", "")?.takeIf { it.isNotBlank() && it != "null" }.orEmpty()

        val rawHomeStarting = if (homeStarters.isNotEmpty()) {
            mapFormationToPitchNodesFromEntries(
                teamKey = "home_${match.matchId}",
                formation = homeFormation,
                entries = homeStarters.take(11),
                teamSquad = tsdbHomeSquad,
                goalsScored = homeGoals,
                seed = seed,
                isPlayedOrLive = isPlayedOrLive
            )
        } else emptyList()
        val rawAwayStarting = if (awayStarters.isNotEmpty()) {
            mapFormationToPitchNodesFromEntries(
                teamKey = "away_${match.matchId}",
                formation = awayFormation,
                entries = awayStarters.take(11),
                teamSquad = tsdbAwaySquad,
                goalsScored = awayGoals,
                seed = seed + 31,
                isPlayedOrLive = isPlayedOrLive
            )
        } else emptyList()
        val (homeStarting, awayStarting, homeAvg, awayAvg) = finalizeMvpAndTeamRatings(
            rawHomeStarting,
            rawAwayStarting,
            isPlayedOrLive = isPlayedOrLive
        )

        val (headline, subtext, _) = buildLineupStatusMetadata(
            match = match,
            isConfirmed = true,
            hasSofascoreRatings = telemetryById.isNotEmpty(),
            isPlayedOrLive = isPlayedOrLive
        )

        return MatchLineupsData(
            isConfirmed = true,
            availability = LineupAvailability.OFFICIAL,
            lineupStatus = LineupStatus.CONFIRMED,
            homeFormation = homeFormation,
            awayFormation = awayFormation,
            homeCoach = homeCoach,
            awayCoach = awayCoach,
            homeStartingXI = homeStarting,
            awayStartingXI = awayStarting,
            homeBench = homeBenchRaw.take(9).mapIndexed { idx, entry ->
                PitchPlayerNode(
                    playerId = "h_sub_$idx",
                    name = entry.name,
                    shortName = extractShortPlayerName(entry.name),
                    jerseyNumber = entry.jersey,
                    positionCode = entry.positionAbbr,
                    rowIndex = 5,
                    colIndex = idx,
                    colCountInRow = homeBenchRaw.size.coerceAtMost(9),
                    rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                    goals = if (isPlayedOrLive) entry.goals else 0,
                    assists = if (isPlayedOrLive) entry.assists else 0,
                    hasYellowCard = isPlayedOrLive && entry.yellowCard,
                    hasRedCard = isPlayedOrLive && entry.redCard,
                    photoUrl = entry.photoUrl,
                    minutesPlayed = entry.minutesPlayed,
                    shotsTotal = entry.shotsTotal,
                    shotsOnTarget = entry.shotsOnTarget,
                    expectedGoals = entry.expectedGoals,
                    expectedGoalsOnTarget = entry.expectedGoalsOnTarget,
                    passesAccurate = entry.passesAccurate,
                    passesTotal = entry.passesTotal,
                    touches = entry.touches,
                    duelsWon = entry.duelsWon,
                    saves = entry.saves,
                    passAccuracyPct = entry.passAccuracyPct,
                    availableStats = entry.availableStats
                )
            },
            awayBench = awayBenchRaw.take(9).mapIndexed { idx, entry ->
                PitchPlayerNode(
                    playerId = "a_sub_$idx",
                    name = entry.name,
                    shortName = extractShortPlayerName(entry.name),
                    jerseyNumber = entry.jersey,
                    positionCode = entry.positionAbbr,
                    rowIndex = 5,
                    colIndex = idx,
                    colCountInRow = awayBenchRaw.size.coerceAtMost(9),
                    rating = entry.sofascoreRating?.takeIf { it > 0.0 }?.coerceIn(1.0, 10.0) ?: 0.0,
                    goals = if (isPlayedOrLive) entry.goals else 0,
                    assists = if (isPlayedOrLive) entry.assists else 0,
                    hasYellowCard = isPlayedOrLive && entry.yellowCard,
                    hasRedCard = isPlayedOrLive && entry.redCard,
                    photoUrl = entry.photoUrl,
                    minutesPlayed = entry.minutesPlayed,
                    shotsTotal = entry.shotsTotal,
                    shotsOnTarget = entry.shotsOnTarget,
                    expectedGoals = entry.expectedGoals,
                    expectedGoalsOnTarget = entry.expectedGoalsOnTarget,
                    passesAccurate = entry.passesAccurate,
                    passesTotal = entry.passesTotal,
                    touches = entry.touches,
                    duelsWon = entry.duelsWon,
                    saves = entry.saves,
                    passAccuracyPct = entry.passAccuracyPct,
                    availableStats = entry.availableStats
                )
            },
            missingPlayers = emptyList(),
            homeAvgRating = homeAvg,
            awayAvgRating = awayAvg,
            lineupStatusHeadline = headline,
            lineupStatusSubtext = subtext,
            ratingSourceLabel = if (telemetryById.isNotEmpty()) "API-Football v3 • Official Match Sheet & Ratings" else "API-Football v3 • Official Match Sheet"
        )
    }

    private fun buildTimelineForMatch(
        match: FootballMatch,
        apiFootballFixtureJson: JSONObject? = null,
        tsdbTimelineJson: JSONObject?,
        espnSummaryJson: JSONObject?,
        lineups: MatchLineupsData,
        htHome: Int,
        htAway: Int,
        homeGoals: Int,
        awayGoals: Int,
        isPlayedOrLive: Boolean
    ): List<MatchTimelineEvent> {
        if (!isPlayedOrLive) {
            return emptyList()
        }

        // 0. Check if API-Football v3 returned `events` array
        val apiFootballEvents = parseApiFootballTimelineEvents(match, apiFootballFixtureJson)
        if (apiFootballEvents.isNotEmpty()) {
            return apiFootballEvents
        }

        // 1. Check if ESPN `/summary` returned `keyEvents` or `header.competitions[0].details`
        val espnTimeline = parseEspnTimelineEvents(match, espnSummaryJson)
        if (espnTimeline.isNotEmpty()) {
            return espnTimeline
        }

        // 2. Check if TheSportsDB returned `timeline` array
        val parsedEvents = mutableListOf<MatchTimelineEvent>()
        val timelineArr = tsdbTimelineJson?.optJSONArray("timeline")
        if (timelineArr != null && timelineArr.length() > 0) {
            for (i in 0 until timelineArr.length()) {
                val ev = timelineArr.optJSONObject(i) ?: continue
                val rawTime = ev.optString("intTime", "").trim()
                val min = rawTime.toIntOrNull()?.takeIf { it > 0 } ?: -1
                val minLabel = if (min > 0) "${min}'" else ""
                val stat = ev.optString("strTimeline", "").trim()
                val detail = ev.optString("strTimelineDetail", "").trim()
                val player = ev.optString("strPlayer", "").trim().takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
                val assist = ev.optString("strAssist", "").trim().takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
                val rawHomeFlag = ev.optString("strHome", "").trim()
                val hasTeamSide = rawHomeFlag.equals("Yes", ignoreCase = true) || rawHomeFlag.equals("No", ignoreCase = true)
                val isHome = rawHomeFlag.equals("Yes", ignoreCase = true)

                val type = when {
                    stat.contains("VAR", ignoreCase = true) || detail.contains("VAR", ignoreCase = true) -> MatchEventType.VAR_DECISION
                    stat.contains("Goal", ignoreCase = true) && detail.contains("Penalty", ignoreCase = true) -> MatchEventType.PENALTY_GOAL
                    stat.contains("Goal", ignoreCase = true) && detail.contains("Own", ignoreCase = true) -> MatchEventType.OWN_GOAL
                    stat.contains("Goal", ignoreCase = true) -> MatchEventType.GOAL
                    detail.contains("Red", ignoreCase = true) -> MatchEventType.RED_CARD
                    stat.contains("Card", ignoreCase = true) -> MatchEventType.YELLOW_CARD
                    stat.contains("subst", ignoreCase = true) -> MatchEventType.SUBSTITUTION
                    else -> continue
                }
                if (player.isBlank() && detail.isBlank() && stat.isBlank()) continue
                parsedEvents.add(
                    MatchTimelineEvent(
                        id = "tsdb_ev_$i",
                        minute = min,
                        minuteLabel = minLabel,
                        halfLabel = when {
                            min < 0 -> ""
                            min <= 45 -> "1ST HALF"
                            else -> "2ND HALF"
                        },
                        teamSide = if (isHome) MatchTeamSide.HOME else MatchTeamSide.AWAY,
                        eventType = type,
                        primaryPlayer = player,
                        secondaryPlayer = assist,
                        detailNote = detail,
                        isTeamSideConfirmed = hasTeamSide
                    )
                )
            }
            if (parsedEvents.isNotEmpty()) {
                return sortTimelineEventsChronologically(parsedEvents)
            }
        }

        // 3. Parse real goal scorers from `match.goalScorersSummary` if present (honest uncertainty: never fabricate 45', team side, or running score)
        val summaryRaw = match.goalScorersSummary?.trim().orEmpty()
        if (summaryRaw.isNotBlank()) {
            val homeRosterNorms = (lineups.homeStartingXI + lineups.homeBench).map { normalizePlayerNameForMatch(it.name) }
            val awayRosterNorms = (lineups.awayStartingXI + lineups.awayBench).map { normalizePlayerNameForMatch(it.name) }
            val tokens = summaryRaw.split(Regex("[,;•]+")).map { it.trim() }.filter { it.isNotBlank() }
            val parsedGoals = mutableListOf<MatchTimelineEvent>()

            tokens.forEachIndexed { idx, token ->
                val minMatch = Regex("""(\d{1,3}(?:\+\d{1,2})?)'?""").find(token)
                val minToken = minMatch?.groupValues?.getOrNull(1)
                val minInt = minToken?.substringBefore("+")?.toIntOrNull()?.takeIf { it > 0 } ?: -1
                val minLabelRaw = if (minToken != null && minInt > 0) "${minToken}'" else ""
                val scorerName = token.replace(Regex("""\(?\d{1,3}(?:\+\d{1,2})?'?\)?"""), "")
                    .replace("(P)", "", ignoreCase = true)
                    .replace("(OG)", "", ignoreCase = true)
                    .trim()
                val eventType = when {
                    token.contains("(P)", ignoreCase = true) || token.contains("pen", ignoreCase = true) -> MatchEventType.PENALTY_GOAL
                    token.contains("(OG)", ignoreCase = true) -> MatchEventType.OWN_GOAL
                    else -> MatchEventType.GOAL
                }
                if (scorerName.isNotBlank() || minLabelRaw.isNotBlank()) {
                    val scorerNorm = normalizePlayerNameForMatch(scorerName)
                    val scorerLast = extractNormalizedLastName(scorerNorm)
                    val matchesHome = scorerNorm.isNotBlank() && homeRosterNorms.any {
                        it.contains(scorerNorm) || (scorerLast.length >= 3 && it.contains(scorerLast))
                    }
                    val matchesAway = scorerNorm.isNotBlank() && awayRosterNorms.any {
                        it.contains(scorerNorm) || (scorerLast.length >= 3 && it.contains(scorerLast))
                    }
                    val isTeamConfirmed = (matchesHome && !matchesAway) || (matchesAway && !matchesHome)
                    val isHomeGoal = matchesHome && !matchesAway
                    parsedGoals.add(
                        MatchTimelineEvent(
                            id = "summary_goal_$idx",
                            minute = minInt,
                            minuteLabel = minLabelRaw,
                            halfLabel = when {
                                minInt < 0 -> ""
                                minInt <= 45 -> "1ST HALF"
                                else -> "2ND HALF"
                            },
                            teamSide = if (isHomeGoal) MatchTeamSide.HOME else MatchTeamSide.AWAY,
                            eventType = eventType,
                            primaryPlayer = scorerName,
                            runningScore = "",
                            detailNote = "",
                            isTeamSideConfirmed = isTeamConfirmed
                        )
                    )
                }
            }
            if (parsedGoals.isNotEmpty()) {
                val sortedGoals = sortTimelineEventsChronologically(parsedGoals)
                // Only attach running scores when every goal has a confirmed minute and team side and totals match known scores
                val canComputeTrustworthyRunningScore = sortedGoals.all { it.minute > 0 && it.isTeamSideConfirmed } &&
                    match.homeScore != null && match.awayScore != null &&
                    sortedGoals.count { it.teamSide == MatchTeamSide.HOME } == match.homeScore &&
                    sortedGoals.count { it.teamSide == MatchTeamSide.AWAY } == match.awayScore
                return if (canComputeTrustworthyRunningScore) {
                    var runningH = 0
                    var runningA = 0
                    sortedGoals.map { goal ->
                        if (goal.teamSide == MatchTeamSide.HOME) runningH++ else runningA++
                        goal.copy(runningScore = "$runningH - $runningA")
                    }
                } else {
                    sortedGoals
                }
            }
        }

        return emptyList()
    }

    private fun parseStoppageExtraMinute(minuteLabel: String): Int {
        val plusIndex = minuteLabel.indexOf('+')
        if (plusIndex < 0) return 0
        return minuteLabel.substring(plusIndex + 1).trimEnd('\'').trim().toIntOrNull() ?: 0
    }

    private fun sortTimelineEventsChronologically(events: List<MatchTimelineEvent>): List<MatchTimelineEvent> {
        return events.sortedWith(
            compareBy<MatchTimelineEvent> { if (it.minute < 0) Int.MAX_VALUE else it.minute }
                .thenBy { parseStoppageExtraMinute(it.minuteLabel) }
        )
    }

    private fun parseEspnTimelineEvents(
        match: FootballMatch,
        espnSummaryJson: JSONObject?
    ): List<MatchTimelineEvent> {
        if (espnSummaryJson == null) return emptyList()
        val keyEvents = espnSummaryJson.optJSONArray("keyEvents")
            ?: espnSummaryJson.optJSONObject("header")
                ?.optJSONArray("competitions")
                ?.optJSONObject(0)
                ?.optJSONArray("details")
            ?: return emptyList()

        val homeTeamIdFromHeader = espnSummaryJson.optJSONObject("header")
            ?.optJSONArray("competitions")
            ?.optJSONObject(0)
            ?.optJSONArray("competitors")
            ?.let { comps ->
                var id = ""
                for (i in 0 until comps.length()) {
                    val c = comps.optJSONObject(i) ?: continue
                    if (c.optString("homeAway") == "home") {
                        id = c.optJSONObject("team")?.optString("id", "").orEmpty()
                    }
                }
                id
            }.orEmpty()
        val awayTeamIdFromHeader = espnSummaryJson.optJSONObject("header")
            ?.optJSONArray("competitions")
            ?.optJSONObject(0)
            ?.optJSONArray("competitors")
            ?.let { comps ->
                var id = ""
                for (i in 0 until comps.length()) {
                    val c = comps.optJSONObject(i) ?: continue
                    if (c.optString("homeAway") == "away") {
                        id = c.optJSONObject("team")?.optString("id", "").orEmpty()
                    }
                }
                id
            }.orEmpty()

        val list = mutableListOf<MatchTimelineEvent>()
        var runningH = 0
        var runningA = 0
        var allScoringTeamsConfirmed = true

        for (i in 0 until keyEvents.length()) {
            val ev = keyEvents.optJSONObject(i) ?: continue
            val typeText = ev.optJSONObject("type")?.optString("text", "") ?: ""
            val isVar = typeText.contains("VAR", ignoreCase = true)
            val isScoring = !isVar && (ev.optBoolean("scoringPlay", false) || typeText.contains("Goal", ignoreCase = true) || typeText.contains("Penalty - Scored", ignoreCase = true))
            val isRed = ev.optBoolean("redCard", false) || typeText.contains("Red Card", ignoreCase = true)
            val isYellow = ev.optBoolean("yellowCard", false) || typeText.contains("Yellow Card", ignoreCase = true)
            val isSub = typeText.contains("Substitution", ignoreCase = true)

            if (!isScoring && !isRed && !isYellow && !isSub && !isVar) continue

            val clockDisplay = ev.optJSONObject("clock")?.optString("displayValue", "")?.trim().orEmpty()
            val minuteInt = Regex("""\d+""").find(clockDisplay)?.value?.toIntOrNull()?.takeIf { it > 0 } ?: -1
            val periodNum = ev.optJSONObject("period")?.optInt("number", -1)?.takeIf { it > 0 }
                ?: when {
                    minuteInt < 0 -> -1
                    minuteInt <= 45 -> 1
                    else -> 2
                }

            val teamObj = ev.optJSONObject("team")
            val teamId = teamObj?.optString("id", "").orEmpty()
            val teamDisplay = teamObj?.optString("displayName", "").orEmpty()
            val isHomeConfirmed = (homeTeamIdFromHeader.isNotBlank() && teamId == homeTeamIdFromHeader) ||
                (teamDisplay.isNotBlank() && (FootballRepository.areSameClubNames(teamDisplay, match.homeTeamName) ||
                    (match.homeTeamName.length >= 4 && teamDisplay.contains(match.homeTeamName.take(4), ignoreCase = true))))
            val isAwayConfirmed = (awayTeamIdFromHeader.isNotBlank() && teamId == awayTeamIdFromHeader) ||
                (teamDisplay.isNotBlank() && (FootballRepository.areSameClubNames(teamDisplay, match.awayTeamName) ||
                    (match.awayTeamName.length >= 4 && teamDisplay.contains(match.awayTeamName.take(4), ignoreCase = true))))
            val isTeamConfirmed = (isHomeConfirmed xor isAwayConfirmed) ||
                (homeTeamIdFromHeader.isNotBlank() && teamId.isNotBlank())
            val isHome = if (homeTeamIdFromHeader.isNotBlank() && teamId.isNotBlank()) {
                teamId == homeTeamIdFromHeader
            } else {
                isHomeConfirmed
            }

            val participants = ev.optJSONArray("participants") ?: ev.optJSONArray("athletesInvolved")
            val p1 = participants?.optJSONObject(0)?.let {
                it.optJSONObject("athlete")?.optString("displayName", "")
                    ?: it.optString("displayName", "")
            }?.trim().orEmpty()
            val p2 = participants?.optJSONObject(1)?.let {
                it.optJSONObject("athlete")?.optString("displayName", "")
                    ?: it.optString("displayName", "")
            }?.trim().orEmpty()

            val evType = when {
                isVar -> MatchEventType.VAR_DECISION
                isScoring && typeText.contains("Penalty", ignoreCase = true) -> MatchEventType.PENALTY_GOAL
                isScoring && typeText.contains("Own Goal", ignoreCase = true) -> MatchEventType.OWN_GOAL
                isScoring -> MatchEventType.GOAL
                isRed -> MatchEventType.RED_CARD
                isSub -> MatchEventType.SUBSTITUTION
                else -> MatchEventType.YELLOW_CARD
            }

            var runningScoreStr = ""
            if (isScoring) {
                if (isTeamConfirmed && allScoringTeamsConfirmed) {
                    if (isHome) runningH++ else runningA++
                    runningScoreStr = "$runningH - $runningA"
                } else {
                    allScoringTeamsConfirmed = false
                }
            }

            list.add(
                MatchTimelineEvent(
                    id = "espn_ev_$i",
                    minute = minuteInt,
                    minuteLabel = clockDisplay,
                    halfLabel = when {
                        periodNum == 1 -> "1ST HALF"
                        periodNum >= 2 -> "2ND HALF"
                        else -> ""
                    },
                    teamSide = if (isHome) MatchTeamSide.HOME else MatchTeamSide.AWAY,
                    eventType = evType,
                    primaryPlayer = if (isSub && p1.isNotBlank()) "IN: $p1" else p1,
                    secondaryPlayer = when {
                        isSub && p2.isNotBlank() -> "OUT: $p2"
                        isScoring && p2.isNotBlank() -> "Assist: $p2"
                        else -> ""
                    },
                    runningScore = runningScoreStr,
                    detailNote = ev.optString("shortText", typeText).take(90),
                    isTeamSideConfirmed = isTeamConfirmed
                )
            )
        }

        return sortTimelineEventsChronologically(list)
    }

    private inline fun String?.ifNullOrBlank(defaultValue: () -> String): String =
        if (this.isNullOrBlank()) defaultValue() else this

    private fun parseApiFootballTimelineEvents(
        match: FootballMatch,
        apiFootballFixtureJson: JSONObject?
    ): List<MatchTimelineEvent> {
        val eventsArr = apiFootballFixtureJson?.optJSONArray("events") ?: return emptyList()
        if (eventsArr.length() == 0) return emptyList()

        val list = mutableListOf<MatchTimelineEvent>()
        var runningH = 0
        var runningA = 0
        var allScoringTeamsConfirmed = true

        for (i in 0 until eventsArr.length()) {
            val ev = eventsArr.optJSONObject(i) ?: continue
            val timeObj = ev.optJSONObject("time")
            val elapsed = if (timeObj != null && !timeObj.isNull("elapsed")) {
                timeObj.optInt("elapsed", -1).takeIf { it > 0 } ?: -1
            } else {
                -1
            }
            val extra = if (timeObj != null && !timeObj.isNull("extra")) {
                timeObj.optInt("extra", 0).takeIf { it > 0 }
            } else {
                null
            }
            val minLabel = when {
                elapsed < 0 -> ""
                extra != null -> "${elapsed}+${extra}'"
                else -> "${elapsed}'"
            }

            val teamName = ev.optJSONObject("team")?.optString("name", "")?.trim().orEmpty()
            val matchesHome = teamName.isNotBlank() && (
                FootballRepository.areSameClubNames(teamName, match.homeTeamName) ||
                    (match.homeTeamName.length >= 4 && teamName.contains(match.homeTeamName.take(4), ignoreCase = true))
                )
            val matchesAway = teamName.isNotBlank() && (
                FootballRepository.areSameClubNames(teamName, match.awayTeamName) ||
                    (match.awayTeamName.length >= 4 && teamName.contains(match.awayTeamName.take(4), ignoreCase = true))
                )
            val isTeamConfirmed = matchesHome xor matchesAway
            val isHome = matchesHome && !matchesAway

            val playerName = ev.optJSONObject("player")?.optString("name", "")?.trim()
                ?.takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
            val assistName = ev.optJSONObject("assist")?.optString("name", "")?.trim()
                ?.takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()

            val typeRaw = ev.optString("type", "")
            val detailRaw = ev.optString("detail", "")
            if (detailRaw.contains("Missed Penalty", ignoreCase = true)) continue

            val evType = when {
                typeRaw.equals("Var", ignoreCase = true) -> MatchEventType.VAR_DECISION
                typeRaw.equals("Goal", ignoreCase = true) && detailRaw.contains("Penalty", ignoreCase = true) -> MatchEventType.PENALTY_GOAL
                typeRaw.equals("Goal", ignoreCase = true) && detailRaw.contains("Own", ignoreCase = true) -> MatchEventType.OWN_GOAL
                typeRaw.equals("Goal", ignoreCase = true) -> MatchEventType.GOAL
                typeRaw.equals("Card", ignoreCase = true) && detailRaw.contains("Red", ignoreCase = true) -> MatchEventType.RED_CARD
                typeRaw.equals("Card", ignoreCase = true) -> MatchEventType.YELLOW_CARD
                typeRaw.equals("subst", ignoreCase = true) -> MatchEventType.SUBSTITUTION
                else -> continue
            }

            val isGoal = evType == MatchEventType.GOAL || evType == MatchEventType.PENALTY_GOAL || evType == MatchEventType.OWN_GOAL
            var runningScoreStr = ""
            if (isGoal) {
                if (isTeamConfirmed && allScoringTeamsConfirmed) {
                    if (isHome) runningH++ else runningA++
                    runningScoreStr = "$runningH - $runningA"
                } else {
                    allScoringTeamsConfirmed = false
                }
            }

            list.add(
                MatchTimelineEvent(
                    id = "apif_ev_$i",
                    minute = elapsed,
                    minuteLabel = minLabel,
                    halfLabel = when {
                        elapsed < 0 -> ""
                        elapsed <= 45 -> "1ST HALF"
                        else -> "2ND HALF"
                    },
                    teamSide = if (isHome) MatchTeamSide.HOME else MatchTeamSide.AWAY,
                    eventType = evType,
                    primaryPlayer = if (evType == MatchEventType.SUBSTITUTION && assistName.isNotBlank()) "IN: $assistName" else playerName,
                    secondaryPlayer = when {
                        evType == MatchEventType.SUBSTITUTION && playerName.isNotBlank() -> "OUT: $playerName"
                        isGoal && assistName.isNotBlank() -> "Assist: $assistName"
                        else -> ""
                    },
                    runningScore = runningScoreStr,
                    detailNote = detailRaw.ifBlank { typeRaw },
                    isTeamSideConfirmed = isTeamConfirmed
                )
            )
        }
        return sortTimelineEventsChronologically(list)
    }

    internal fun resolveStatCategory(label: String): String {
        val l = label.lowercase(Locale.ROOT)
        return when {
            l.contains("xg") || l.contains("expected") || l.contains("shot") || l.contains("chance") || l.contains("box") -> "Shots & xG"
            l.contains("pass") || l.contains("cross") || l.contains("accurate") -> "Passes"
            l.contains("save") || l.contains("goalkeeper") || l.contains("prevented") -> "Goalkeeping"
            l.contains("duel") || l.contains("tackle") || l.contains("foul") || l.contains("interception") || l.contains("clearance") || l.contains("card") || l.contains("offside") -> "Defense & Duels"
            else -> "Top Stats"
        }
    }

    internal fun normalizeProviderPercentage(
        rawDisplayValue: String?,
        rawNumericValue: Double? = null,
        expectedUnit: ProviderPercentageUnit,
        completedCount: Double? = null,
        attemptedCount: Double? = null,
        countProvenanceVerified: Boolean = true,
        percentagePeriod: String? = null,
        countsPeriod: String? = null
    ): NormalizedPercentageResult? {
        fun formatPct(
            value: Double,
            exactDisplayDigits: String? = null,
            countsCompatible: Boolean = false
        ): NormalizedPercentageResult? {
            if (!value.isFinite() || value < 0.0 || value > 100.0) return null
            val roundedTenth = kotlin.math.round(value * 10.0) / 10.0
            val text = if (!exactDisplayDigits.isNullOrBlank()) {
                if (exactDisplayDigits.endsWith("%")) exactDisplayDigits else "$exactDisplayDigits%"
            } else {
                val asInt = roundedTenth.toInt()
                if (abs(roundedTenth - asInt.toDouble()) < 1e-6) {
                    "$asInt%"
                } else {
                    String.format(Locale.US, "%.1f%%", roundedTenth)
                }
            }
            return NormalizedPercentageResult(
                percentagePoints = roundedTenth,
                displayText = text,
                countsCompatible = countsCompatible
            )
        }

        fun countStringDecimals(numericToken: String?): Int {
            val clean = numericToken?.trim()?.removeSuffix("%")?.replace(",", "")?.trim().orEmpty()
            if (clean.isEmpty() || clean.toDoubleOrNull() == null) return 0
            return if (clean.contains('.')) clean.substringAfter('.').length else 0
        }

        fun countDoubleDecimals(value: Double?): Int {
            if (value == null || !value.isFinite()) return 0
            return BigDecimal.valueOf(value).stripTrailingZeros().scale().coerceAtLeast(0)
        }

        fun directPointsHalfUlp(displayToken: String?, numericVal: Double?): Double {
            val decimals = maxOf(countStringDecimals(displayToken), countDoubleDecimals(numericVal))
            return 0.5 * 10.0.pow(-decimals)
        }

        fun fractionalHalfUlpPctPoints(displayToken: String?, numericVal: Double?): Double {
            val decimals = maxOf(countStringDecimals(displayToken), countDoubleDecimals(numericVal), 1)
            return 0.5 * 10.0.pow(2 - decimals)
        }

        val trimmed = rawDisplayValue?.trim().orEmpty()
        val isMissingDisplay = trimmed.isEmpty() ||
            trimmed.equals("null", ignoreCase = true) ||
            trimmed == "-" ||
            trimmed == "—" ||
            trimmed.equals("n/a", ignoreCase = true) ||
            trimmed.equals("nan", ignoreCase = true)

        val validRawNum = rawNumericValue?.takeIf { it.isFinite() }

        // Period/provenance gate: never combine counts from mismatched periods or unverified provenance
        val normPctPeriod = percentagePeriod?.trim()?.takeIf { it.isNotEmpty() }
        val normCountsPeriod = countsPeriod?.trim()?.takeIf { it.isNotEmpty() }
        val periodsCompatible = when {
            normPctPeriod == null && normCountsPeriod == null -> true
            normPctPeriod != null && normCountsPeriod != null -> normPctPeriod.equals(normCountsPeriod, ignoreCase = true)
            else -> false
        }

        // Independently verified completed/attempted pass counts (attempted > 0, 0 <= completed <= attempted)
        val validDerivedPct: Double? = if (
            countProvenanceVerified &&
            periodsCompatible &&
            completedCount != null &&
            attemptedCount != null &&
            completedCount.isFinite() &&
            attemptedCount.isFinite() &&
            attemptedCount > 0.0 &&
            completedCount >= 0.0 &&
            completedCount <= attemptedCount
        ) {
            (completedCount / attemptedCount) * 100.0
        } else {
            null
        }

        // Case 1: Explicit percentage string (e.g. "0.9%", "88%", "64.9%", "0%", "100%")
        if (!isMissingDisplay && trimmed.endsWith("%")) {
            val cleaned = trimmed.dropLast(1).replace(",", "").trim()
            val parsed = cleaned.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            if (parsed < 0.0 || parsed > 100.0) return null
            if (validDerivedPct != null) {
                val halfUlp = directPointsHalfUlp(cleaned, null)
                if (abs(parsed - validDerivedPct) <= halfUlp + 1e-9) {
                    return formatPct(validDerivedPct, countsCompatible = true)
                }
            }
            return formatPct(parsed, exactDisplayDigits = trimmed, countsCompatible = false)
        }

        val parsedDisplay = if (isMissingDisplay) {
            null
        } else {
            trimmed.replace(",", "").toDoubleOrNull()?.takeIf { it.isFinite() }
        }
        if (parsedDisplay == null && validRawNum == null) {
            return null
        }

        // Prefer trustworthy raw numeric precision when available and non-negative
        val primaryVal = validRawNum ?: parsedDisplay ?: return null
        if (primaryVal < 0.0 || primaryVal > 100.0) return null
        val displayToken = trimmed.takeIf { !isMissingDisplay }

        // Genuine zero is unambiguous across all percentage units
        if (primaryVal == 0.0) {
            if (validDerivedPct != null) {
                if (validDerivedPct == 0.0) {
                    return NormalizedPercentageResult(percentagePoints = 0.0, displayText = "0%", countsCompatible = true)
                }
                val zeroHalfUlp = if (expectedUnit == ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO) {
                    fractionalHalfUlpPctPoints(displayToken, validRawNum)
                } else {
                    directPointsHalfUlp(displayToken, validRawNum)
                }
                if (validDerivedPct <= zeroHalfUlp + 1e-9) {
                    return formatPct(validDerivedPct, countsCompatible = true)
                }
            }
            return NormalizedPercentageResult(percentagePoints = 0.0, displayText = "0%", countsCompatible = false)
        }

        return when (expectedUnit) {
            ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS -> {
                // Provider supplies percentage points (e.g. ESPN possessionPct "64.9", API-Football "88", TSDB "58")
                // Never multiply <= 1 values by 100 here; preserve genuine 0.9%, 1%, 64.9%, 99.9%, 100%.
                if (validDerivedPct != null) {
                    val halfUlp = directPointsHalfUlp(displayToken, validRawNum)
                    if (abs(primaryVal - validDerivedPct) <= halfUlp + 1e-9) {
                        return formatPct(validDerivedPct, countsCompatible = true)
                    }
                }
                val exactRaw = if (validRawNum != null && parsedDisplay != null && abs(validRawNum - parsedDisplay) > 0.05) {
                    null
                } else {
                    displayToken
                }
                formatPct(primaryVal, exactDisplayDigits = exactRaw, countsCompatible = false)
            }

            ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO -> {
                if (primaryVal > 1.0) {
                    if (validDerivedPct != null) {
                        val halfUlp = directPointsHalfUlp(displayToken, validRawNum)
                        if (abs(primaryVal - validDerivedPct) <= halfUlp + 1e-9) {
                            return formatPct(validDerivedPct, countsCompatible = true)
                        }
                    }
                    val exactRaw = if (validRawNum != null && parsedDisplay != null && abs(validRawNum - parsedDisplay) > 0.05) {
                        null
                    } else {
                        displayToken
                    }
                    formatPct(primaryVal, exactDisplayDigits = exactRaw, countsCompatible = false)
                } else {
                    // Confirmed fractional ratio (0 < v <= 1.0, e.g., ESPN passPct 0.9 -> 90%, 0.873 -> 87.3%)
                    val asPercentPoints = primaryVal * 100.0
                    if (validDerivedPct != null) {
                        val fracHalfUlp = fractionalHalfUlpPctPoints(displayToken, validRawNum)
                        val directHalfUlp = directPointsHalfUlp(displayToken, validRawNum)
                        val matchesFractional = abs(asPercentPoints - validDerivedPct) <= fracHalfUlp + 1e-9
                        val matchesDirectPoints = abs(primaryVal - validDerivedPct) <= directHalfUlp + 1e-9
                        when {
                            matchesFractional || matchesDirectPoints ->
                                formatPct(validDerivedPct, countsCompatible = true)
                            else ->
                                // Counts conflict beyond legitimate rounding precision:
                                // retain verified provider percentage and suppress incompatible counts
                                formatPct(asPercentPoints, countsCompatible = false)
                        }
                    } else {
                        formatPct(asPercentPoints, countsCompatible = false)
                    }
                }
            }

            ProviderPercentageUnit.AMBIGUOUS_UNIT -> {
                if (primaryVal > 1.0) {
                    if (validDerivedPct != null) {
                        val halfUlp = directPointsHalfUlp(displayToken, validRawNum)
                        if (abs(primaryVal - validDerivedPct) <= halfUlp + 1e-9) {
                            return formatPct(validDerivedPct, countsCompatible = true)
                        }
                    }
                    formatPct(primaryVal, exactDisplayDigits = displayToken, countsCompatible = false)
                } else if (validDerivedPct != null) {
                    val fracHalfUlp = fractionalHalfUlpPctPoints(displayToken, validRawNum)
                    val directHalfUlp = directPointsHalfUlp(displayToken, validRawNum)
                    val matchesFractional = abs(primaryVal * 100.0 - validDerivedPct) <= fracHalfUlp + 1e-9
                    val matchesDirectPoints = abs(primaryVal - validDerivedPct) <= directHalfUlp + 1e-9
                    if (matchesFractional || matchesDirectPoints) {
                        formatPct(validDerivedPct, countsCompatible = true)
                    } else {
                        null
                    }
                } else {
                    // Ambiguous 0 < v <= 1 without "%" sign or count validation: omit rather than invent
                    null
                }
            }
        }
    }

    private fun buildStatsForMatch(
        match: FootballMatch,
        apiFootballFixtureJson: JSONObject? = null,
        tsdbStatsJson: JSONObject?,
        espnSummaryJson: JSONObject?,
        seed: Int,
        homeGoals: Int,
        awayGoals: Int,
        isPlayedOrLive: Boolean
    ): List<MatchStatComparison> {
        fun genuineRatio(h: Double, a: Double): Float {
            val safeH = h.coerceAtLeast(0.0)
            val safeA = a.coerceAtLeast(0.0)
            val sum = safeH + safeA
            return if (sum <= 0.0) 0.5f else (safeH / sum).toFloat().coerceIn(0f, 1f)
        }

        fun parseStrictNumeric(raw: String?): Pair<Double, String>? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() ||
                trimmed.equals("null", ignoreCase = true) ||
                trimmed == "-" ||
                trimmed == "—" ||
                trimmed.equals("n/a", ignoreCase = true) ||
                trimmed.equals("nan", ignoreCase = true)
            ) {
                return null
            }
            val hadPercent = trimmed.endsWith("%")
            val numberPart = if (hadPercent) trimmed.dropLast(1).trim() else trimmed
            val cleaned = numberPart.replace(",", "")
            val parsed = cleaned.toDoubleOrNull() ?: return null
            if (!parsed.isFinite()) return null
            return parsed to trimmed
        }

        fun buildCountComparison(
            label: String,
            hRaw: String?,
            aRaw: String?,
            isKey: Boolean,
            category: String
        ): MatchStatComparison? {
            val (hNum, hClean) = parseStrictNumeric(hRaw) ?: return null
            val (aNum, aClean) = parseStrictNumeric(aRaw) ?: return null
            return MatchStatComparison(
                statLabel = label,
                homeValueText = hClean,
                awayValueText = aClean,
                homeRatio = genuineRatio(hNum, aNum),
                isKeyMetric = isKey,
                category = category,
                homeNumericValue = hNum,
                awayNumericValue = aNum,
                comparisonKind = StatComparisonKind.COUNT_RATIO
            )
        }

        fun buildPercentageComparison(
            label: String,
            hDisplay: String?,
            aDisplay: String?,
            hRawNum: Double? = null,
            aRawNum: Double? = null,
            expectedUnit: ProviderPercentageUnit,
            kind: StatComparisonKind,
            isKey: Boolean,
            category: String,
            homeCompleted: Double? = null,
            homeAttempted: Double? = null,
            awayCompleted: Double? = null,
            awayAttempted: Double? = null,
            homeCountProvenanceVerified: Boolean = true,
            awayCountProvenanceVerified: Boolean = true,
            homePercentagePeriod: String? = null,
            awayPercentagePeriod: String? = null,
            homeCountsPeriod: String? = null,
            awayCountsPeriod: String? = null,
            onCountsCompatibility: ((Boolean) -> Unit)? = null
        ): MatchStatComparison? {
            val homeNorm = normalizeProviderPercentage(
                rawDisplayValue = hDisplay,
                rawNumericValue = hRawNum,
                expectedUnit = expectedUnit,
                completedCount = homeCompleted,
                attemptedCount = homeAttempted,
                countProvenanceVerified = homeCountProvenanceVerified,
                percentagePeriod = homePercentagePeriod,
                countsPeriod = homeCountsPeriod
            ) ?: return null
            val awayNorm = normalizeProviderPercentage(
                rawDisplayValue = aDisplay,
                rawNumericValue = aRawNum,
                expectedUnit = expectedUnit,
                completedCount = awayCompleted,
                attemptedCount = awayAttempted,
                countProvenanceVerified = awayCountProvenanceVerified,
                percentagePeriod = awayPercentagePeriod,
                countsPeriod = awayCountsPeriod
            ) ?: return null
            onCountsCompatibility?.invoke(homeNorm.countsCompatible && awayNorm.countsCompatible)
            val computedRatio = if (kind == StatComparisonKind.POSSESSION_PERCENTAGE) {
                genuineRatio(homeNorm.percentagePoints, awayNorm.percentagePoints)
            } else {
                (homeNorm.percentagePoints / 100.0).toFloat().coerceIn(0f, 1f)
            }
            return MatchStatComparison(
                statLabel = label,
                homeValueText = homeNorm.displayText,
                awayValueText = awayNorm.displayText,
                homeRatio = computedRatio,
                isKeyMetric = isKey,
                category = category,
                homeNumericValue = homeNorm.percentagePoints,
                awayNumericValue = awayNorm.percentagePoints,
                comparisonKind = kind
            )
        }

        // 0. Check if API-Football v3 returned `statistics` array
        val apiFootballStatsArr = apiFootballFixtureJson?.optJSONArray("statistics")
        if (apiFootballStatsArr != null && apiFootballStatsArr.length() >= 2) {
            var homeStatsTeamObj: JSONObject? = null
            var awayStatsTeamObj: JSONObject? = null
            for (i in 0 until apiFootballStatsArr.length()) {
                val tObj = apiFootballStatsArr.optJSONObject(i) ?: continue
                val tName = tObj.optJSONObject("team")?.optString("name", "").orEmpty()
                if (tName.isNotBlank()) {
                    if (homeStatsTeamObj == null && FootballRepository.areSameClubNames(tName, match.homeTeamName)) {
                        homeStatsTeamObj = tObj
                    } else if (awayStatsTeamObj == null && FootballRepository.areSameClubNames(tName, match.awayTeamName)) {
                        awayStatsTeamObj = tObj
                    }
                }
            }
            val firstObj = apiFootballStatsArr.optJSONObject(0)
            val secondObj = apiFootballStatsArr.optJSONObject(1)
            if (homeStatsTeamObj == null && awayStatsTeamObj == null) {
                homeStatsTeamObj = firstObj
                awayStatsTeamObj = secondObj
            } else if (homeStatsTeamObj == null) {
                homeStatsTeamObj = if (awayStatsTeamObj === firstObj) secondObj else firstObj
            } else if (awayStatsTeamObj == null) {
                awayStatsTeamObj = if (homeStatsTeamObj === secondObj) firstObj else secondObj
            }

            data class ApifStatEntry(val rawValue: String, val period: String?)

            fun extractApiFootballStatMap(teamStatsWrapper: JSONObject?): Map<String, ApifStatEntry> {
                val arr = teamStatsWrapper?.optJSONArray("statistics") ?: return emptyMap()
                val map = LinkedHashMap<String, ApifStatEntry>()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val typeName = s.optString("type", "").trim()
                    if (typeName.isBlank() || s.isNull("value")) continue
                    val rawVal = s.opt("value")?.toString()?.trim().orEmpty()
                    val period = s.optString("period", "").trim().takeIf { it.isNotBlank() }
                    if (rawVal.isNotBlank() && !rawVal.equals("null", ignoreCase = true)) {
                        map.putIfAbsent(typeName.lowercase(Locale.ROOT), ApifStatEntry(rawVal, period))
                    }
                }
                return map
            }

            if (homeStatsTeamObj != null && awayStatsTeamObj != null && homeStatsTeamObj !== awayStatsTeamObj) {
                val hMap = extractApiFootballStatMap(homeStatsTeamObj)
                val aMap = extractApiFootballStatMap(awayStatsTeamObj)
                if (hMap.isNotEmpty() && aMap.isNotEmpty()) {
                    val apifStats = mutableListOf<MatchStatComparison>()
                    val seenLabels = mutableSetOf<String>()
                    val hAccEntry = hMap["passes accurate"]
                    val hTotEntry = hMap["total passes"]
                    val aAccEntry = aMap["passes accurate"]
                    val aTotEntry = aMap["total passes"]
                    val homeAccuratePasses = parseStrictNumeric(hAccEntry?.rawValue)?.first
                    val homeTotalPasses = parseStrictNumeric(hTotEntry?.rawValue)?.first
                    val awayAccuratePasses = parseStrictNumeric(aAccEntry?.rawValue)?.first
                    val awayTotalPasses = parseStrictNumeric(aTotEntry?.rawValue)?.first
                    val homePassCountPeriodsAlign = hAccEntry?.period.equals(hTotEntry?.period, ignoreCase = true)
                    val awayPassCountPeriodsAlign = aAccEntry?.period.equals(aTotEntry?.period, ignoreCase = true)
                    var apifPassCountsCompatible: Boolean? = null

                    fun addApifStat(
                        apiKeys: List<String>,
                        label: String,
                        kind: StatComparisonKind = StatComparisonKind.COUNT_RATIO,
                        isKey: Boolean = false,
                        category: String = resolveStatCategory(label)
                    ) {
                        val normLabel = label.lowercase(Locale.ROOT)
                        if (normLabel in seenLabels) return
                        val matchedKey = apiKeys.firstOrNull { key ->
                            val k = key.lowercase(Locale.ROOT)
                            hMap.containsKey(k) && aMap.containsKey(k)
                        } ?: return
                        val k = matchedKey.lowercase(Locale.ROOT)
                        val hEntry = hMap[k] ?: return
                        val aEntry = aMap[k] ?: return
                        val comp = if (kind == StatComparisonKind.COUNT_RATIO) {
                            buildCountComparison(
                                label = label,
                                hRaw = hEntry.rawValue,
                                aRaw = aEntry.rawValue,
                                isKey = isKey,
                                category = category
                            )
                        } else {
                            buildPercentageComparison(
                                label = label,
                                hDisplay = hEntry.rawValue,
                                aDisplay = aEntry.rawValue,
                                expectedUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS,
                                kind = kind,
                                isKey = isKey,
                                category = category,
                                homeCompleted = if (label == "Pass Accuracy") homeAccuratePasses else null,
                                homeAttempted = if (label == "Pass Accuracy") homeTotalPasses else null,
                                awayCompleted = if (label == "Pass Accuracy") awayAccuratePasses else null,
                                awayAttempted = if (label == "Pass Accuracy") awayTotalPasses else null,
                                homeCountProvenanceVerified = homePassCountPeriodsAlign,
                                awayCountProvenanceVerified = awayPassCountPeriodsAlign,
                                homePercentagePeriod = hEntry.period,
                                awayPercentagePeriod = aEntry.period,
                                homeCountsPeriod = if (homePassCountPeriodsAlign) hAccEntry?.period else null,
                                awayCountsPeriod = if (awayPassCountPeriodsAlign) aAccEntry?.period else null,
                                onCountsCompatibility = if (label == "Pass Accuracy") { ok -> apifPassCountsCompatible = ok } else null
                            )
                        } ?: return
                        seenLabels.add(normLabel)
                        apifStats.add(comp)
                    }

                    addApifStat(listOf("Ball Possession"), "Ball Possession", kind = StatComparisonKind.POSSESSION_PERCENTAGE, isKey = true, category = "Top Stats")
                    addApifStat(listOf("expected_goals", "Expected Goals"), "Expected Goals (xG)", isKey = true, category = "Shots & xG")
                    addApifStat(listOf("xg_on_target", "xG on Target"), "xG on Target (xGOT)", isKey = true, category = "Shots & xG")
                    addApifStat(listOf("Total Shots"), "Total Shots", isKey = true, category = "Shots & xG")
                    addApifStat(listOf("Shots on Goal"), "Shots on Target", isKey = true, category = "Shots & xG")
                    addApifStat(listOf("Shots off Goal"), "Shots Off Target", category = "Shots & xG")
                    addApifStat(listOf("Big Chances"), "Big Chances", isKey = true, category = "Shots & xG")
                    addApifStat(listOf("Shots insidebox"), "Shots Inside Box", category = "Shots & xG")
                    addApifStat(listOf("Shots outsidebox"), "Shots Outside Box", category = "Shots & xG")
                    addApifStat(listOf("Touches in Penalty Box", "Touches in opposition box", "Touches in Box"), "Touches in Penalty Box", category = "Shots & xG")
                    addApifStat(listOf("Blocked Shots"), "Blocked Shots", category = "Shots & xG")
                    addApifStat(listOf("Corner Kicks"), "Corner Kicks", isKey = true, category = "Top Stats")
                    addApifStat(listOf("Passes %"), "Pass Accuracy", kind = StatComparisonKind.INDEPENDENT_PERCENTAGE, category = "Passes")
                    // Only emit pass counts alongside Pass Accuracy when mathematically compatible and same-period
                    if (apifPassCountsCompatible != false) {
                        addApifStat(listOf("Total passes"), "Total Passes", category = "Passes")
                        addApifStat(listOf("Passes accurate"), "Accurate Passes", category = "Passes")
                    }
                    addApifStat(listOf("Duels Won"), "Duels Won", category = "Defense & Duels")
                    addApifStat(listOf("Tackles"), "Tackles", category = "Defense & Duels")
                    addApifStat(listOf("Interceptions"), "Interceptions", category = "Defense & Duels")
                    addApifStat(listOf("Clearances"), "Clearances", category = "Defense & Duels")
                    addApifStat(listOf("Fouls"), "Fouls Committed", category = "Defense & Duels")
                    addApifStat(listOf("Offsides"), "Offsides", category = "Defense & Duels")
                    addApifStat(listOf("Goalkeeper Saves"), "Goalkeeper Saves", category = "Goalkeeping")
                    addApifStat(listOf("goals_prevented", "Goals Prevented"), "Goals Prevented", category = "Goalkeeping")
                    addApifStat(listOf("Yellow Cards"), "Yellow Cards", category = "Defense & Duels")
                    addApifStat(listOf("Red Cards"), "Red Cards", category = "Defense & Duels")
                    if (apifStats.isNotEmpty()) {
                        return apifStats
                    }
                }
            }
        }

        // 1. Check if ESPN `boxscore.teams` has real match statistics
        val espnTeams = espnSummaryJson?.optJSONObject("boxscore")?.optJSONArray("teams")
        if (espnTeams != null && espnTeams.length() >= 2) {
            var homeStatsObj: JSONObject? = null
            var awayStatsObj: JSONObject? = null
            for (i in 0 until espnTeams.length()) {
                val t = espnTeams.optJSONObject(i) ?: continue
                val ha = t.optString("homeAway", "").lowercase(Locale.ROOT)
                if (ha == "home" && homeStatsObj == null) {
                    homeStatsObj = t
                } else if (ha == "away" && awayStatsObj == null) {
                    awayStatsObj = t
                }
            }
            if (homeStatsObj == null || awayStatsObj == null) {
                for (i in 0 until espnTeams.length()) {
                    val t = espnTeams.optJSONObject(i) ?: continue
                    val tName = t.optJSONObject("team")?.optString("displayName", "").orEmpty()
                    if (tName.isNotBlank()) {
                        if (homeStatsObj == null && FootballRepository.areSameClubNames(tName, match.homeTeamName)) {
                            homeStatsObj = t
                        } else if (awayStatsObj == null && FootballRepository.areSameClubNames(tName, match.awayTeamName)) {
                            awayStatsObj = t
                        }
                    }
                }
            }
            val firstTeam = espnTeams.optJSONObject(0)
            val secondTeam = espnTeams.optJSONObject(1)
            if (homeStatsObj == null && awayStatsObj == null) {
                homeStatsObj = firstTeam
                awayStatsObj = secondTeam
            } else if (homeStatsObj == null) {
                homeStatsObj = if (awayStatsObj === firstTeam) secondTeam else firstTeam
            } else if (awayStatsObj == null) {
                awayStatsObj = if (homeStatsObj === secondTeam) firstTeam else secondTeam
            }

            data class EspnStatEntry(
                val displayValue: String?,
                val numericValue: Double?,
                val period: String? = null
            )

            fun extractStatMap(teamObj: JSONObject?): Map<String, EspnStatEntry> {
                val arr = teamObj?.optJSONArray("statistics") ?: return emptyMap()
                val map = LinkedHashMap<String, EspnStatEntry>()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val name = s.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val disp = if (s.isNull("displayValue")) null else s.optString("displayValue", "").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    val rawNum = if (s.has("value") && !s.isNull("value")) {
                        s.optDouble("value", Double.NaN).takeIf { it.isFinite() }
                    } else null
                    val period = s.optString("period", "").trim()
                        .ifBlank { s.optString("split", "").trim() }
                        .takeIf { it.isNotBlank() }
                    if (disp != null || rawNum != null) {
                        map.putIfAbsent(name, EspnStatEntry(displayValue = disp, numericValue = rawNum, period = period))
                    }
                }
                return map
            }

            if (homeStatsObj != null && awayStatsObj != null && homeStatsObj !== awayStatsObj) {
                val hMap = extractStatMap(homeStatsObj)
                val aMap = extractStatMap(awayStatsObj)
                if (hMap.isNotEmpty() && aMap.isNotEmpty()) {
                    val statsList = mutableListOf<MatchStatComparison>()
                    val seenLabels = mutableSetOf<String>()

                    fun lookupEntry(map: Map<String, EspnStatEntry>, vararg keys: String): Pair<Double, String?>? {
                        for (k in keys) {
                            val entry = map[k] ?: continue
                            val num = entry.numericValue ?: parseStrictNumeric(entry.displayValue)?.first
                            if (num != null && num.isFinite()) return num to entry.period
                        }
                        return null
                    }

                    val hAccPair = lookupEntry(hMap, "accuratePasses", "completedPasses")
                    val hTotPair = lookupEntry(hMap, "totalPasses", "attemptedPasses")
                    val aAccPair = lookupEntry(aMap, "accuratePasses", "completedPasses")
                    val aTotPair = lookupEntry(aMap, "totalPasses", "attemptedPasses")
                    val homeAccuratePasses = hAccPair?.first
                    val homeTotalPasses = hTotPair?.first
                    val awayAccuratePasses = aAccPair?.first
                    val awayTotalPasses = aTotPair?.first
                    val homePassCountPeriodsAlign = hAccPair?.second.equals(hTotPair?.second, ignoreCase = true)
                    val awayPassCountPeriodsAlign = aAccPair?.second.equals(aTotPair?.second, ignoreCase = true)
                    var espnPassCountsCompatible: Boolean? = null

                    fun addStatIfPresent(
                        keys: List<String>,
                        label: String,
                        kind: StatComparisonKind = StatComparisonKind.COUNT_RATIO,
                        expectedPctUnit: ProviderPercentageUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS,
                        isKey: Boolean = false,
                        category: String = resolveStatCategory(label)
                    ) {
                        val normLabel = label.lowercase(Locale.ROOT)
                        if (normLabel in seenLabels) return
                        val matchedKey = keys.firstOrNull { hMap.containsKey(it) && aMap.containsKey(it) } ?: return
                        val hEntry = hMap[matchedKey] ?: return
                        val aEntry = aMap[matchedKey] ?: return
                        val comp = if (kind == StatComparisonKind.COUNT_RATIO) {
                            buildCountComparison(
                                label = label,
                                hRaw = hEntry.displayValue ?: hEntry.numericValue?.toString(),
                                aRaw = aEntry.displayValue ?: aEntry.numericValue?.toString(),
                                isKey = isKey,
                                category = category
                            )
                        } else {
                            buildPercentageComparison(
                                label = label,
                                hDisplay = hEntry.displayValue,
                                aDisplay = aEntry.displayValue,
                                hRawNum = hEntry.numericValue,
                                aRawNum = aEntry.numericValue,
                                expectedUnit = expectedPctUnit,
                                kind = kind,
                                isKey = isKey,
                                category = category,
                                homeCompleted = if (label == "Pass Accuracy") homeAccuratePasses else null,
                                homeAttempted = if (label == "Pass Accuracy") homeTotalPasses else null,
                                awayCompleted = if (label == "Pass Accuracy") awayAccuratePasses else null,
                                awayAttempted = if (label == "Pass Accuracy") awayTotalPasses else null,
                                homeCountProvenanceVerified = homePassCountPeriodsAlign,
                                awayCountProvenanceVerified = awayPassCountPeriodsAlign,
                                homePercentagePeriod = hEntry.period,
                                awayPercentagePeriod = aEntry.period,
                                homeCountsPeriod = if (homePassCountPeriodsAlign) hAccPair?.second else null,
                                awayCountsPeriod = if (awayPassCountPeriodsAlign) aAccPair?.second else null,
                                onCountsCompatibility = if (label == "Pass Accuracy") { ok -> espnPassCountsCompatible = ok } else null
                            )
                        } ?: return
                        seenLabels.add(normLabel)
                        statsList.add(comp)
                    }

                    // ESPN returns possessionPct in percentage points (e.g. "64.9" / "35.1"),
                    // whereas ESPN soccer passPct is a fractional ratio (e.g. "0.9" / 0.873 -> 87.3%..90%).
                    addStatIfPresent(listOf("possessionPct"), "Ball Possession", kind = StatComparisonKind.POSSESSION_PERCENTAGE, expectedPctUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS, isKey = true, category = "Top Stats")
                    addStatIfPresent(listOf("expectedGoals"), "Expected Goals (xG)", isKey = true, category = "Shots & xG")
                    addStatIfPresent(listOf("xgOnTarget"), "xG on Target (xGOT)", isKey = true, category = "Shots & xG")
                    addStatIfPresent(listOf("totalShots"), "Total Shots", isKey = true, category = "Shots & xG")
                    addStatIfPresent(listOf("shotsOnTarget"), "Shots on Target", isKey = true, category = "Shots & xG")
                    addStatIfPresent(listOf("bigChances"), "Big Chances", isKey = true, category = "Shots & xG")
                    addStatIfPresent(listOf("touchesInBox"), "Touches in Penalty Box", category = "Shots & xG")
                    addStatIfPresent(listOf("wonCorners"), "Corner Kicks", isKey = true, category = "Top Stats")
                    addStatIfPresent(listOf("passPct"), "Pass Accuracy", kind = StatComparisonKind.INDEPENDENT_PERCENTAGE, expectedPctUnit = ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, category = "Passes")
                    // Only emit pass counts alongside Pass Accuracy when mathematically compatible and same-period
                    if (espnPassCountsCompatible != false) {
                        addStatIfPresent(listOf("accuratePasses", "completedPasses"), "Accurate Passes", category = "Passes")
                        addStatIfPresent(listOf("totalPasses", "attemptedPasses"), "Total Passes", category = "Passes")
                    }
                    addStatIfPresent(listOf("duelsWon"), "Duels Won", category = "Defense & Duels")
                    addStatIfPresent(listOf("foulsCommitted"), "Fouls Committed", category = "Defense & Duels")
                    addStatIfPresent(listOf("offsides"), "Offsides", category = "Defense & Duels")
                    addStatIfPresent(listOf("saves"), "Goalkeeper Saves", category = "Goalkeeping")
                    addStatIfPresent(listOf("yellowCards"), "Yellow Cards", category = "Defense & Duels")
                    addStatIfPresent(listOf("redCards"), "Red Cards", category = "Defense & Duels")

                    if (statsList.isNotEmpty()) {
                        return statsList
                    }
                }
            }
        }

        // 2. Check if TheSportsDB `eventstats` has real statistics (retain valid partial sets without min-row cutoff)
        val tsdbArr = tsdbStatsJson?.optJSONArray("eventstats")
        if (tsdbArr != null && tsdbArr.length() > 0) {
            val tsdbStats = mutableListOf<MatchStatComparison>()
            val seenLabels = mutableSetOf<String>()
            for (i in 0 until tsdbArr.length()) {
                val s = tsdbArr.optJSONObject(i) ?: continue
                val label = s.optString("strStat", "").trim()
                if (label.isBlank()) continue
                val normLabel = label.lowercase(Locale.ROOT)
                if (normLabel in seenLabels) continue
                val hRaw = if (s.isNull("intHome")) null else s.opt("intHome")?.toString()
                val aRaw = if (s.isNull("intAway")) null else s.opt("intAway")?.toString()
                val isPoss = label.contains("Possession", ignoreCase = true)
                val isIndependentPct = !isPoss && (
                    label.contains("%") ||
                        label.contains("Accuracy", ignoreCase = true) ||
                        hRaw?.trim()?.endsWith("%") == true ||
                        aRaw?.trim()?.endsWith("%") == true
                    )
                val comp = when {
                    isPoss -> buildPercentageComparison(
                        label = label,
                        hDisplay = hRaw,
                        aDisplay = aRaw,
                        expectedUnit = ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS,
                        kind = StatComparisonKind.POSSESSION_PERCENTAGE,
                        isKey = true,
                        category = resolveStatCategory(label)
                    )
                    isIndependentPct -> buildPercentageComparison(
                        label = label,
                        hDisplay = hRaw,
                        aDisplay = aRaw,
                        expectedUnit = ProviderPercentageUnit.AMBIGUOUS_UNIT,
                        kind = StatComparisonKind.INDEPENDENT_PERCENTAGE,
                        isKey = tsdbStats.size < 4,
                        category = resolveStatCategory(label)
                    )
                    else -> buildCountComparison(
                        label = label,
                        hRaw = hRaw,
                        aRaw = aRaw,
                        isKey = tsdbStats.size < 4,
                        category = resolveStatCategory(label)
                    )
                } ?: continue
                seenLabels.add(normLabel)
                tsdbStats.add(comp)
            }
            if (tsdbStats.isNotEmpty()) return tsdbStats
        }

        // No synthetic pre-match or fabricated statistics when upstream stats are unavailable
        if (!isPlayedOrLive) {
            return emptyList()
        }
        return emptyList()
    }

    /**
     * Parses Sofascore `/api/v1/event/{id}/graph` JSON (`graphPoints` array of `{ "minute": Int, "value": Float }`)
     * into [MomentumMinutePoint] entries clamped to `-100f..100f`.
     */
    fun parseSofascoreMomentumGraphJson(rawJson: String): List<MomentumMinutePoint> {
        if (rawJson.isBlank()) return emptyList()
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("graphPoints") ?: return emptyList()
        val byMinute = LinkedHashMap<Int, MomentumMinutePoint>()
        for (i in 0 until arr.length()) {
            val pt = arr.optJSONObject(i) ?: continue
            val min = pt.optDouble("minute", -1.0).toInt()
            if (min < 1 || min > 125) continue
            val value = pt.optDouble("value", 0.0).toFloat().coerceIn(-100f, 100f)
            byMinute[min] = MomentumMinutePoint(minute = min, value = value)
        }
        return byMinute.values.sortedBy { it.minute }
    }

    internal fun buildMomentumPointsForMatch(
        match: FootballMatch,
        sofascoreGraphJson: JSONObject?,
        timelineEvents: List<MatchTimelineEvent>,
        stats: List<MatchStatComparison>,
        isPlayedOrLive: Boolean
    ): List<MomentumMinutePoint> {
        if (sofascoreGraphJson != null) {
            val parsed = parseSofascoreMomentumGraphJson(sofascoreGraphJson.toString())
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    /**
     * Parses Sofascore `/api/v1/event/{id}/shotmap` JSON (`shotmap` or `shots` array)
     * into [MatchShotPoint] entries with `xG`, `xGOT`, outcome, and normalized half-pitch coordinates.
     */
    fun parseSofascoreShotMapJson(rawJson: String): List<MatchShotPoint> {
        if (rawJson.isBlank()) return emptyList()
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("shotmap") ?: root.optJSONArray("shots") ?: return emptyList()
        val results = mutableListOf<MatchShotPoint>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue

            // Require confirmed team attribution — never default missing team identity to HOME
            val teamSide: MatchTeamSide? = when {
                s.has("isHome") && !s.isNull("isHome") && s.opt("isHome") is Boolean -> {
                    if (s.optBoolean("isHome")) MatchTeamSide.HOME else MatchTeamSide.AWAY
                }
                s.has("teamSide") && !s.isNull("teamSide") -> {
                    when (s.optString("teamSide", "").trim().lowercase(Locale.ROOT)) {
                        "home" -> MatchTeamSide.HOME
                        "away" -> MatchTeamSide.AWAY
                        else -> null
                    }
                }
                else -> null
            }
            if (teamSide == null) continue

            // Require valid finite provider coordinates — never substitute default coordinates
            val coords = s.optJSONObject("playerCoordinates") ?: continue
            if (coords.isNull("x") || coords.isNull("y")) continue
            val rawDistFromGoal = coords.optDouble("x", Double.NaN)
            val rawLateralY = coords.optDouble("y", Double.NaN)
            if (!rawDistFromGoal.isFinite() || !rawLateralY.isFinite()) continue
            if (rawDistFromGoal < 0.0 || rawDistFromGoal > 100.0 || rawLateralY < 0.0 || rawLateralY > 100.0) continue

            val normX = (rawLateralY.toFloat() / 100f).coerceIn(0.04f, 0.96f)
            val normY = (rawDistFromGoal.toFloat() / 45f).coerceIn(0.04f, 0.96f)

            val shotId = s.optString("id", "shot_$i").ifBlank { "shot_$i" }
            val playerName = s.optJSONObject("player")?.optString("name", "")
                ?.ifBlank { s.optString("playerName", "") }
                ?: s.optString("playerName", "")

            // Never classify unknown shot types as confirmed misses
            val shotType = if (s.isNull("shotType")) "" else s.optString("shotType", "").trim().lowercase(Locale.ROOT)
            val outcome = when (shotType) {
                "goal" -> ShotOutcome.GOAL
                "save", "saved", "post" -> ShotOutcome.ON_TARGET_SAVED
                "block", "blocked" -> ShotOutcome.BLOCKED
                "miss", "missed", "off_target", "offtarget", "wide" -> ShotOutcome.OFF_TARGET
                else -> ShotOutcome.UNKNOWN
            }

            // Distinguish missing xG/xGOT from genuine 0.0 values; never invent defaults like 0.08
            val parsedXg = if (s.has("xg") && !s.isNull("xg")) {
                s.optDouble("xg", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            } else {
                null
            }
            val parsedXgot = if (s.has("xgot") && !s.isNull("xgot")) {
                s.optDouble("xgot", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            } else {
                null
            }

            // Never invent artificial default minute (e.g., 45)
            val rawMinute = when {
                s.has("time") && !s.isNull("time") -> s.optDouble("time", Double.NaN).takeIf { it.isFinite() }?.toInt()
                s.has("minute") && !s.isNull("minute") -> s.optDouble("minute", Double.NaN).takeIf { it.isFinite() }?.toInt()
                else -> null
            }?.takeIf { it in 1..130 }

            results.add(
                MatchShotPoint(
                    id = shotId,
                    minute = rawMinute ?: 0,
                    playerName = playerName.trim(),
                    teamSide = teamSide,
                    outcome = outcome,
                    xg = parsedXg ?: 0.0,
                    xgot = parsedXgot ?: 0.0,
                    normalizedX = normX,
                    normalizedY = normY,
                    hasExplicitXg = parsedXg != null,
                    hasExplicitXgot = parsedXgot != null,
                    hasExplicitMinute = rawMinute != null
                )
            )
        }
        return results.sortedWith(compareBy<MatchShotPoint>({ !it.hasExplicitMinute }, { it.minute }))
    }

    internal fun buildShotMapForMatch(
        match: FootballMatch,
        sofascoreShotmapJson: JSONObject?,
        timelineEvents: List<MatchTimelineEvent>,
        lineups: MatchLineupsData,
        isPlayedOrLive: Boolean
    ): List<MatchShotPoint> {
        if (sofascoreShotmapJson != null) {
            return parseSofascoreShotMapJson(sofascoreShotmapJson.toString())
        }
        // Never synthesize artificial shot locations, minutes, outcomes, or xG/xGOT from goals or player totals.
        return emptyList()
    }

    /**
     * Computes Flashscore-style Real-Time In-Play Standings (`🔴 LIVE TABLE`):
     * When [match] has a live or finished score (`homeScore != null && awayScore != null`),
     * adjusts the matched Home and Away rows' `played (+1)`, `wins/draws/losses`, `goalDiffFormatted`,
     * and `points (+3 / +1 / +0)`, re-sorts by `points DESC` (then goal difference DESC),
     * and sets `liveRankDelta = oldRank - newRank` (`+2` = moved up 2 places, `-1` = dropped 1 place).
     */
    fun computeLiveInPlayStandings(
        officialStandings: List<LeagueStandingRow>,
        match: FootballMatch
    ): List<LeagueStandingRow> = Companion.computeLiveInPlayStandings(officialStandings, match)

    /**
     * Computes up to 3 data-driven 365Scores-style "Pre-Match Buzz & H2H Streaks" insights
     * from `homeFormLast5`, `awayFormLast5`, `h2hMeetings`, and `standingsTable`.
     */
    internal fun buildMatchBuzzInsights(
        match: FootballMatch,
        homeFormLast5: List<String>,
        awayFormLast5: List<String>,
        h2hMeetings: List<H2HMeetingItem>,
        standingsTable: List<LeagueStandingRow>
    ): List<String> {
        val insights = mutableListOf<String>()

        if (homeFormLast5.isNotEmpty()) {
            val unbeatenCount = homeFormLast5.count { it == "W" || it == "D" }
            val winCount = homeFormLast5.count { it == "W" }
            if (winCount >= 3) {
                insights.add("Form Streak: ${match.homeTeamName} won $winCount of their last ${homeFormLast5.size} matches")
            } else if (unbeatenCount >= 3) {
                insights.add("Form Streak: ${match.homeTeamName} unbeaten in $unbeatenCount of last ${homeFormLast5.size} matches")
            }
        }
        if (awayFormLast5.isNotEmpty() && insights.isEmpty()) {
            val unbeatenCount = awayFormLast5.count { it == "W" || it == "D" }
            if (unbeatenCount >= 3) {
                insights.add("Form Streak: ${match.awayTeamName} unbeaten in $unbeatenCount of last ${awayFormLast5.size} matches")
            }
        }

        if (h2hMeetings.isNotEmpty()) {
            val totalGoals = h2hMeetings.sumOf { it.homeScore + it.awayScore }
            val avgGoals = String.format(Locale.US, "%.1f", totalGoals.toDouble() / h2hMeetings.size.toDouble())
            insights.add("H2H Goal Avg: $avgGoals goals per match across last ${h2hMeetings.size} meetings")
        }

        if (standingsTable.isNotEmpty()) {
            val homeRow = standingsTable.find {
                it.isHomeTeam || Companion.matchesStandingTeamIdentity(it.teamId, it.teamName, match.homeTeamId, match.homeTeamName)
            }
            val awayRow = standingsTable.find {
                it !== homeRow && (it.isAwayTeam || Companion.matchesStandingTeamIdentity(it.teamId, it.teamName, match.awayTeamId, match.awayTeamName))
            }
            if (homeRow != null && awayRow != null) {
                insights.add("Standings Clash: #${homeRow.rank} ${match.homeTeamName} (${homeRow.points} pts) vs #${awayRow.rank} ${match.awayTeamName} (${awayRow.points} pts)")
            }
        }

        if (insights.isEmpty()) {
            insights.add("Featured Clash: ${match.homeTeamName} vs ${match.awayTeamName} in ${match.tournamentName}")
            insights.add("Official Broadcast: Live coverage on ${match.beinChannel} (${match.menaProviderName})")
        }

        return insights.take(3)
    }

    private data class ParsedStandingsSnapshot(
        val publishedRows: List<LeagueStandingRow>,
        val eligibility: StandingsProjectionEligibility,
        val competitionName: String = "",
        val groupLabel: String? = null
    )

    private fun buildH2HAndForm(
        match: FootballMatch,
        espnSummaryJson: JSONObject?,
        @Suppress("UNUSED_PARAMETER") seed: Int
    ): Triple<List<String>, List<String>, List<H2HMeetingItem>> {
        var homeForm = emptyList<String>()
        var awayForm = emptyList<String>()

        fun normalizeEventId(raw: String?): String =
            raw?.trim()?.removePrefix("espn_")?.removePrefix("apif_")?.removePrefix("tsdb_")
                ?.lowercase(Locale.ROOT).orEmpty()

        val currentMatchNormId = normalizeEventId(match.matchId)

        fun isUnplayedOrCurrentEvent(ev: JSONObject): Boolean {
            val evId = normalizeEventId(ev.optString("id", ev.optString("eventId", "")))
            if (evId.isNotBlank() && currentMatchNormId.isNotBlank() && evId == currentMatchNormId) return true
            if (ev.has("completed") && !ev.isNull("completed") && !ev.optBoolean("completed", true)) return true
            val state = ev.optString("state", ev.optString("status", "")).trim().lowercase(Locale.ROOT)
            if (state in setOf("pre", "in", "scheduled", "live", "halftime", "postponed", "cancelled", "canceled", "tbd", "upcoming")) {
                return true
            }
            val statusObj = ev.optJSONObject("status")
            val typeObj = statusObj?.optJSONObject("type")
            if (typeObj != null) {
                if (typeObj.has("completed") && !typeObj.optBoolean("completed", true)) return true
                val tState = typeObj.optString("state", "").trim().lowercase(Locale.ROOT)
                if (tState == "pre" || tState == "in") return true
            }
            return false
        }

        // 1. Parse real Last-5 Form from ESPN `boxscore.form` strictly by team identity (never assume index 0/1)
        val espnFormArr = espnSummaryJson?.optJSONObject("boxscore")?.optJSONArray("form")
        if (espnFormArr != null && espnFormArr.length() > 0) {
            fun parseTeamForm(formObj: JSONObject?): List<String> {
                val events = formObj?.optJSONArray("events") ?: return emptyList()
                val dated = mutableListOf<Pair<String, String>>()
                for (i in 0 until events.length()) {
                    val ev = events.optJSONObject(i) ?: continue
                    if (isUnplayedOrCurrentEvent(ev)) continue
                    val res = ev.optString("gameResult", "").trim().uppercase(Locale.ROOT)
                    if (res !in setOf("W", "D", "L")) continue
                    val dateKey = ev.optString("gameDate", "").trim()
                    dated.add(dateKey to res)
                }
                if (dated.isEmpty()) return emptyList()
                val allHaveDates = dated.all { it.first.length >= 10 }
                val latest5Chronological = if (allHaveDates) {
                    dated.sortedByDescending { it.first }.take(5).reversed().map { it.second }
                } else {
                    dated.take(5).map { it.second }
                }
                return latest5Chronological
            }

            for (i in 0 until espnFormArr.length()) {
                val formObj = espnFormArr.optJSONObject(i) ?: continue
                val teamObj = formObj.optJSONObject("team")
                val tId = teamObj?.optString("id", "").orEmpty().trim()
                val tName = teamObj?.optString("displayName", teamObj.optString("name", "")).orEmpty().trim()
                val homeAway = formObj.optString("homeAway", "").trim().lowercase(Locale.ROOT)
                val isHome = homeAway == "home" || Companion.matchesStandingTeamIdentity(tId, tName, match.homeTeamId, match.homeTeamName)
                val isAway = !isHome && (homeAway == "away" || Companion.matchesStandingTeamIdentity(tId, tName, match.awayTeamId, match.awayTeamName))
                if (!isHome && !isAway) continue
                val parsed = parseTeamForm(formObj)
                if (isHome && homeForm.isEmpty() && parsed.isNotEmpty()) homeForm = parsed
                if (isAway && awayForm.isEmpty() && parsed.isNotEmpty()) awayForm = parsed
            }
        }

        // 2. Parse & strictly validate real H2H meetings from ESPN `headToHeadGames`
        data class VerifiedH2HCandidate(
            val dedupeKey: String,
            val sortDateKey: String,
            val originalIndex: Int,
            val item: H2HMeetingItem
        )

        val verifiedCandidates = mutableListOf<VerifiedH2HCandidate>()
        val seenKeys = mutableSetOf<String>()
        val strictScoreRegex = Regex("""^\s*(\d+)\s*[-:]\s*(\d+)\s*$""")
        val h2hGamesArr = espnSummaryJson?.optJSONArray("headToHeadGames")

        fun extractTeamIdAndName(obj: JSONObject?): Pair<String, String> {
            if (obj == null) return "" to ""
            val id = obj.optString("id", "").trim()
            val name = obj.optString("displayName", "")
                .ifBlank { obj.optString("name", "") }
                .ifBlank { obj.optString("shortDisplayName", "") }
                .trim()
            return id to name
        }

        fun parseNonNegativeIntField(obj: JSONObject, key: String): Int? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val raw = obj.opt(key)?.toString()?.trim().orEmpty()
            val parsed = raw.toIntOrNull() ?: return null
            return if (parsed >= 0) parsed else null
        }

        var candidateCounter = 0
        if (h2hGamesArr != null && h2hGamesArr.length() > 0) {
            for (gIdx in 0 until h2hGamesArr.length()) {
                val groupObj = h2hGamesArr.optJSONObject(gIdx) ?: continue
                val (groupTeamId, groupTeamName) = extractTeamIdAndName(groupObj.optJSONObject("team"))
                val eventsArr = groupObj.optJSONArray("events") ?: continue
                for (i in 0 until eventsArr.length()) {
                    val ev = eventsArr.optJSONObject(i) ?: continue
                    if (isUnplayedOrCurrentEvent(ev)) continue

                    // Resolve historical home & away teams strictly (never fabricate from current match)
                    val explicitHomeObj = ev.optJSONObject("homeTeam")
                    val explicitAwayObj = ev.optJSONObject("awayTeam")
                    val (histHomeId, histHomeName, histAwayId, histAwayName) = if (explicitHomeObj != null && explicitAwayObj != null) {
                        val (hId, hName) = extractTeamIdAndName(explicitHomeObj)
                        val (aId, aName) = extractTeamIdAndName(explicitAwayObj)
                        listOf(hId, hName, aId, aName)
                    } else {
                        val oppObj = ev.optJSONObject("opponent")
                        val atVs = ev.optString("atVs", "").trim().lowercase(Locale.ROOT)
                        if (oppObj != null && groupTeamName.isNotBlank() && (atVs == "vs" || atVs == "@")) {
                            val (oId, oName) = extractTeamIdAndName(oppObj)
                            if (atVs == "vs") listOf(groupTeamId, groupTeamName, oId, oName)
                            else listOf(oId, oName, groupTeamId, groupTeamName)
                        } else {
                            continue
                        }
                    }
                    if (histHomeName.isBlank() || histAwayName.isBlank()) continue

                    // Exclude unrelated clubs and self-matches: must be the two clubs from this fixture in either orientation
                    val histHomeIsCurrentHome = Companion.matchesStandingTeamIdentity(histHomeId, histHomeName, match.homeTeamId, match.homeTeamName)
                    val histHomeIsCurrentAway = Companion.matchesStandingTeamIdentity(histHomeId, histHomeName, match.awayTeamId, match.awayTeamName)
                    val histAwayIsCurrentHome = Companion.matchesStandingTeamIdentity(histAwayId, histAwayName, match.homeTeamId, match.homeTeamName)
                    val histAwayIsCurrentAway = Companion.matchesStandingTeamIdentity(histAwayId, histAwayName, match.awayTeamId, match.awayTeamName)
                    val validNormalOrientation = histHomeIsCurrentHome && histAwayIsCurrentAway && !histHomeIsCurrentAway
                    val validReversedOrientation = histHomeIsCurrentAway && histAwayIsCurrentHome && !histHomeIsCurrentHome
                    if (!validNormalOrientation && !validReversedOrientation) continue

                    // Validate historical scores strictly (non-negative integers only)
                    val fieldHomeScore = parseNonNegativeIntField(ev, "homeTeamScore")
                    val fieldAwayScore = parseNonNegativeIntField(ev, "awayTeamScore")
                    val (hScore, aScore) = if (fieldHomeScore != null && fieldAwayScore != null) {
                        fieldHomeScore to fieldAwayScore
                    } else {
                        val scoreMatch = strictScoreRegex.matchEntire(ev.optString("score", "")) ?: continue
                        val parsedH = scoreMatch.groupValues[1].toIntOrNull() ?: continue
                        val parsedA = scoreMatch.groupValues[2].toIntOrNull() ?: continue
                        if (parsedH < 0 || parsedA < 0) continue
                        parsedH to parsedA
                    }

                    val fullDateRaw = ev.optString("gameDate", "").trim()
                    val dateLabel = fullDateRaw.take(10).takeIf { it.length == 10 && it[4] == '-' && it[7] == '-' }.orEmpty()
                    val compName = ev.optString("leagueName", ev.optString("competitionName", "")).trim()
                        .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty()

                    val evId = normalizeEventId(ev.optString("id", ev.optString("eventId", "")))
                    val semanticKey = "${dateLabel}|${histHomeName.lowercase(Locale.ROOT)}|${histAwayName.lowercase(Locale.ROOT)}|$hScore-$aScore"
                    val idKey = if (evId.isNotBlank()) "id:$evId" else ""
                    if ((idKey.isNotBlank() && idKey in seenKeys) || semanticKey in seenKeys) continue
                    if (idKey.isNotBlank()) seenKeys.add(idKey)
                    seenKeys.add(semanticKey)

                    verifiedCandidates.add(
                        VerifiedH2HCandidate(
                            dedupeKey = semanticKey,
                            sortDateKey = fullDateRaw.ifBlank { dateLabel },
                            originalIndex = candidateCounter++,
                            item = H2HMeetingItem(
                                dateLabel = dateLabel,
                                competitionName = compName,
                                homeTeamName = histHomeName,
                                awayTeamName = histAwayName,
                                homeScore = hScore,
                                awayScore = aScore
                            )
                        )
                    )
                }
            }
        }

        // Sort verified meetings chronologically (latest first) and select up to 5 AFTER validation & deduplication
        val realH2H = verifiedCandidates
            .sortedWith(
                compareByDescending<VerifiedH2HCandidate> { it.sortDateKey.isNotBlank() }
                    .thenByDescending { it.sortDateKey }
                    .thenBy { it.originalIndex }
            )
            .take(5)
            .map { it.item }

        return Triple(homeForm, awayForm, realH2H)
    }

    private fun matchesStandingTeam(
        rowTeamName: String,
        matchTeamName: String,
        rowTeamId: String = "",
        matchTeamId: String = ""
    ): Boolean = Companion.matchesStandingTeamIdentity(rowTeamId, rowTeamName, matchTeamId, matchTeamName)

    private fun ensureMatchTeamsInStandings(
        rows: MutableList<LeagueStandingRow>,
        @Suppress("UNUSED_PARAMETER") match: FootballMatch
    ): List<LeagueStandingRow> {
        val seenKeys = mutableSetOf<String>()
        val deduped = mutableListOf<LeagueStandingRow>()
        for (row in rows) {
            val idKey = row.teamId.trim().lowercase(Locale.ROOT)
            val nameKey = row.teamName.trim().lowercase(Locale.ROOT)
            if (nameKey.isBlank()) continue
            val key = if (idKey.isNotBlank()) "id:$idKey" else "name:$nameKey"
            if (seenKeys.add(key)) {
                deduped.add(row)
            }
        }
        return deduped
    }

    private fun buildLeagueStandings(
        match: FootballMatch,
        espnSummaryJson: JSONObject? = null,
        tsdbTableJson: JSONObject? = null,
        @Suppress("UNUSED_PARAMETER") seed: Int
    ): List<LeagueStandingRow> =
        buildLeagueStandingsSnapshot(match, espnSummaryJson, tsdbTableJson).publishedRows

    private fun buildLeagueStandingsSnapshot(
        match: FootballMatch,
        espnSummaryJson: JSONObject? = null,
        tsdbTableJson: JSONObject? = null
    ): ParsedStandingsSnapshot {
        fun resolveEligibilityFromMetadata(
            metaObjs: List<JSONObject?>
        ): StandingsProjectionEligibility {
            if (match.status != MatchStatus.LIVE && match.status != MatchStatus.HALFTIME) {
                return StandingsProjectionEligibility.ALREADY_INCLUDED_OR_FINAL
            }
            if (match.homeScore == null || match.awayScore == null || match.homeScore < 0 || match.awayScore < 0) {
                return StandingsProjectionEligibility.UNKNOWN
            }
            for (obj in metaObjs) {
                if (obj == null) continue
                for (incKey in listOf("includesLiveMatches", "includesCurrentFixture", "includesCurrentMatch", "isLive")) {
                    if (obj.has(incKey) && !obj.isNull(incKey)) {
                        return if (obj.optBoolean(incKey, false)) {
                            StandingsProjectionEligibility.ALREADY_INCLUDED_OR_FINAL
                        } else {
                            StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE
                        }
                    }
                }
                if (obj.has("excludesLiveMatches") && !obj.isNull("excludesLiveMatches")) {
                    return if (obj.optBoolean("excludesLiveMatches", false)) {
                        StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE
                    } else {
                        StandingsProjectionEligibility.ALREADY_INCLUDED_OR_FINAL
                    }
                }
                val asOfMs = when {
                    obj.has("asOfEpochMs") && !obj.isNull("asOfEpochMs") -> obj.optLong("asOfEpochMs", 0L)
                    obj.has("lastUpdatedEpochMs") && !obj.isNull("lastUpdatedEpochMs") -> obj.optLong("lastUpdatedEpochMs", 0L)
                    else -> 0L
                }
                if (asOfMs > 0L && match.kickoffEpochMs > 0L) {
                    return if (asOfMs < match.kickoffEpochMs) {
                        StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE
                    } else {
                        StandingsProjectionEligibility.UNKNOWN
                    }
                }
            }
            return StandingsProjectionEligibility.UNKNOWN
        }

        fun parseStrictIntStat(st: JSONObject): Int? {
            if (!st.isNull("displayValue")) {
                val disp = st.optString("displayValue", "").trim()
                val cleaned = disp.removePrefix("+").replace(",", "").trim()
                cleaned.toIntOrNull()?.let { return it }
            }
            if (st.has("value") && !st.isNull("value")) {
                val d = st.optDouble("value", Double.NaN)
                if (d.isFinite()) return kotlin.math.round(d).toInt()
            }
            return null
        }

        // 1. Check if ESPN `/summary` returned real `standings` entries (multi-group aware, nested team object safe)
        val espnStandingsRoot = espnSummaryJson?.optJSONObject("standings")
        val espnGroups = espnStandingsRoot?.optJSONArray("groups")
            ?: espnStandingsRoot?.optJSONArray("children")
        if (espnGroups != null && espnGroups.length() > 0) {
            data class CandidateGroup(
                val rows: List<LeagueStandingRow>,
                val score: Int,
                val groupHeader: String?,
                val groupObj: JSONObject
            )

            val candidateGroups = mutableListOf<CandidateGroup>()
            for (gIdx in 0 until espnGroups.length()) {
                val groupObj = espnGroups.optJSONObject(gIdx) ?: continue
                val groupHeader = groupObj.optString("header", "")
                    .ifBlank { groupObj.optString("name", "") }
                    .ifBlank { groupObj.optString("abbreviation", "") }
                    .trim()
                    .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val entries = groupObj.optJSONObject("standings")?.optJSONArray("entries")
                    ?: groupObj.optJSONArray("entries")
                    ?: continue
                if (entries.length() == 0) continue

                val parsedRows = mutableListOf<LeagueStandingRow>()
                var matchedHome = false
                var matchedAway = false

                for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    // CRITICAL: Check nested JSONObject "team" FIRST so JSONObject.toString() never leaks as teamName
                    val teamObj = entry.optJSONObject("team")
                    val teamName: String
                    val teamId: String
                    val badge: String
                    if (teamObj != null) {
                        teamName = teamObj.optString("displayName", "")
                            .ifBlank { teamObj.optString("name", "") }
                            .ifBlank { teamObj.optString("shortDisplayName", "") }
                            .trim()
                        teamId = teamObj.optString("id", "").trim()
                        badge = teamObj.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty()
                            .ifBlank { entry.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty() }
                    } else {
                        val rawTeam = entry.opt("team")
                        teamName = (rawTeam as? String)?.trim().orEmpty()
                        teamId = entry.optString("id", entry.optString("teamId", "")).trim()
                        badge = entry.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty()
                    }
                    if (teamName.isBlank() || teamName.startsWith("{")) continue

                    val statsArr = entry.optJSONArray("stats") ?: continue
                    var rank: Int? = null
                    var played: Int? = null
                    var wins: Int? = null
                    var draws: Int? = null
                    var losses: Int? = null
                    var gdInt: Int? = null
                    var gdRaw: String? = null
                    var points: Int? = null

                    for (sIdx in 0 until statsArr.length()) {
                        val st = statsArr.optJSONObject(sIdx) ?: continue
                        val name = st.optString("name", "").trim()
                        val intVal = parseStrictIntStat(st)
                        when (name) {
                            "rank" -> if (intVal != null && intVal > 0) rank = intVal
                            "gamesPlayed" -> if (intVal != null && intVal >= 0) played = intVal
                            "wins" -> if (intVal != null && intVal >= 0) wins = intVal
                            "ties" -> if (intVal != null && intVal >= 0) draws = intVal
                            "losses" -> if (intVal != null && intVal >= 0) losses = intVal
                            "pointDifferential" -> {
                                gdInt = intVal
                                val disp = st.optString("displayValue", "").trim()
                                if (disp.isNotBlank() && !disp.equals("null", ignoreCase = true)) {
                                    gdRaw = disp
                                }
                            }
                            // Preserve negative points deductions (e.g. -4 pts) as well as genuine 0
                            "points" -> if (intVal != null) points = intVal
                        }
                    }

                    // Skip corrupt or non-standings rows lacking core played/points fields
                    if (played == null && points == null) continue
                    val resolvedRank = rank ?: (parsedRows.size + 1)
                    val resolvedPlayed = played ?: ((wins ?: 0) + (draws ?: 0) + (losses ?: 0))
                    val resolvedGd = when {
                        gdInt != null -> if (gdInt > 0) "+$gdInt" else gdInt.toString()
                        !gdRaw.isNullOrBlank() -> gdRaw!!
                        else -> "0"
                    }
                    val resolvedPoints = points ?: continue

                    val isHome = !matchedHome && matchesStandingTeam(teamName, match.homeTeamName, teamId, match.homeTeamId)
                    val isAway = !isHome && !matchedAway && matchesStandingTeam(teamName, match.awayTeamName, teamId, match.awayTeamId)
                    if (isHome) matchedHome = true
                    if (isAway) matchedAway = true

                    // Never invent top-4 qualification zones; use only explicit provider note description
                    val realZone = entry.optJSONObject("note")
                        ?.optString("description", "")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

                    parsedRows.add(
                        LeagueStandingRow(
                            rank = resolvedRank,
                            teamName = teamName,
                            teamBadge = badge.ifBlank { if (isHome) match.homeTeamBadge else if (isAway) match.awayTeamBadge else "" },
                            played = resolvedPlayed,
                            wins = wins ?: 0,
                            draws = draws ?: 0,
                            losses = losses ?: 0,
                            goalDiffFormatted = resolvedGd,
                            points = resolvedPoints,
                            formLast5 = emptyList(),
                            isHomeTeam = isHome,
                            isAwayTeam = isAway,
                            zoneLabel = realZone,
                            teamId = teamId
                        )
                    )
                }

                val deduped = ensureMatchTeamsInStandings(parsedRows, match)
                if (deduped.isNotEmpty()) {
                    var score = 0
                    if (matchedHome && matchedAway) score += 100
                    else if (matchedHome || matchedAway) score += 40
                    if (!groupHeader.isNullOrBlank()) {
                        val stage = match.stageOrRound.trim()
                        if (stage.isNotBlank() && (groupHeader.contains(stage, ignoreCase = true) || stage.contains(groupHeader, ignoreCase = true))) {
                            score += 20
                        } else if (match.tournamentName.isNotBlank() && groupHeader.contains(match.tournamentName, ignoreCase = true)) {
                            score += 10
                        }
                    }
                    candidateGroups.add(CandidateGroup(deduped, score, groupHeader, groupObj))
                }
            }

            if (candidateGroups.isNotEmpty()) {
                val best = candidateGroups.maxByOrNull { it.score }!!
                // When multiple groups exist and none match either team or competition stage, do not pick an arbitrary wrong group
                if (candidateGroups.size == 1 || best.score > 0) {
                    val compTitle = espnStandingsRoot?.optString("header", "").orEmpty().trim()
                        .ifBlank { match.tournamentName }
                    val cleanGroupLabel = best.groupHeader?.takeIf {
                        !it.equals(compTitle, ignoreCase = true) && !it.equals(match.tournamentName, ignoreCase = true)
                    }
                    return ParsedStandingsSnapshot(
                        publishedRows = best.rows,
                        eligibility = resolveEligibilityFromMetadata(listOf(best.groupObj, espnStandingsRoot)),
                        competitionName = compTitle,
                        groupLabel = cleanGroupLabel
                    )
                }
            }
        }

        // 2. Check if TheSportsDB `lookuptable.php` returned real `table` entries
        val tsdbTableArr = tsdbTableJson?.optJSONArray("table")
        if (tsdbTableArr != null && tsdbTableArr.length() > 0) {
            // Partition by optional strGroup when multiple groups exist
            val groupedRaw = LinkedHashMap<String, MutableList<JSONObject>>()
            for (i in 0 until tsdbTableArr.length()) {
                val row = tsdbTableArr.optJSONObject(i) ?: continue
                val grp = row.optString("strGroup", "").trim().takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
                groupedRaw.getOrPut(grp) { mutableListOf() }.add(row)
            }

            fun parseTsdbRows(items: List<JSONObject>): Pair<List<LeagueStandingRow>, Int> {
                val parsedRows = mutableListOf<LeagueStandingRow>()
                var matchedHome = false
                var matchedAway = false
                for (i in items.indices) {
                    val row = items[i]
                    val teamName = row.optString("strTeam", "").trim()
                    if (teamName.isBlank()) continue
                    val teamId = row.optString("idTeam", "").trim()
                    val played = row.optString("intPlayed", "").trim().toIntOrNull()
                    val points = row.optString("intPoints", "").trim().toIntOrNull()
                    if (played == null && points == null) continue
                    val rank = row.optString("intRank", "").trim().toIntOrNull()?.takeIf { it > 0 } ?: (parsedRows.size + 1)
                    val badge = row.optString("strTeamBadge", row.optString("strBadge", "")).trim()
                    val wins = row.optString("intWin", "0").trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val draws = row.optString("intDraw", "0").trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val losses = row.optString("intLoss", "0").trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val gd = row.optString("intGoalDifference", "0").trim().toIntOrNull() ?: 0
                    val resolvedPoints = points ?: continue
                    val formRaw = row.optString("strForm", "").uppercase(Locale.ROOT)
                        .map { it.toString() }
                        .filter { it in setOf("W", "D", "L") }
                    val isHome = !matchedHome && matchesStandingTeam(teamName, match.homeTeamName, teamId, match.homeTeamId)
                    val isAway = !isHome && !matchedAway && matchesStandingTeam(teamName, match.awayTeamName, teamId, match.awayTeamId)
                    if (isHome) matchedHome = true
                    if (isAway) matchedAway = true

                    parsedRows.add(
                        LeagueStandingRow(
                            rank = rank,
                            teamName = teamName,
                            teamBadge = badge.ifBlank { if (isHome) match.homeTeamBadge else if (isAway) match.awayTeamBadge else "" },
                            played = (played ?: (wins + draws + losses)).coerceAtLeast(0),
                            wins = wins,
                            draws = draws,
                            losses = losses,
                            goalDiffFormatted = if (gd > 0) "+$gd" else gd.toString(),
                            points = resolvedPoints,
                            formLast5 = formRaw.take(5),
                            isHomeTeam = isHome,
                            isAwayTeam = isAway,
                            zoneLabel = row.optString("strDescription", "").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
                            teamId = teamId
                        )
                    )
                }
                val deduped = ensureMatchTeamsInStandings(parsedRows, match)
                val score = (if (matchedHome && matchedAway) 100 else if (matchedHome || matchedAway) 40 else 0)
                return deduped to score
            }

            var bestRows: List<LeagueStandingRow> = emptyList()
            var bestScore = -1
            var bestGroupName: String? = null
            for ((grpName, grpItems) in groupedRaw) {
                val (rows, baseScore) = parseTsdbRows(grpItems)
                if (rows.isEmpty()) continue
                val stageBonus = if (grpName.isNotBlank() && match.stageOrRound.isNotBlank() &&
                    (grpName.contains(match.stageOrRound, ignoreCase = true) || match.stageOrRound.contains(grpName, ignoreCase = true))
                ) 20 else 0
                val totalScore = baseScore + stageBonus
                if (totalScore > bestScore) {
                    bestScore = totalScore
                    bestRows = rows
                    bestGroupName = grpName.takeIf { it.isNotBlank() }
                }
            }
            if (bestRows.isNotEmpty() && (groupedRaw.size == 1 || bestScore > 0)) {
                return ParsedStandingsSnapshot(
                    publishedRows = bestRows,
                    eligibility = resolveEligibilityFromMetadata(listOf(tsdbTableJson)),
                    competitionName = match.tournamentName,
                    groupLabel = bestGroupName
                )
            }
        }

        // Return empty list when upstream standings table is unavailable (no fake rows)
        return ParsedStandingsSnapshot(
            publishedRows = emptyList(),
            eligibility = StandingsProjectionEligibility.UNKNOWN,
            competitionName = match.tournamentName
        )
    }

    /**
     * Builds the broadcast channel guide for Tab 5 with honest provenance tagging
     * ([ChannelConfidence.USER_PLAYLIST], [ChannelConfidence.CONFIRMED], or [ChannelConfidence.INFERRED]).
     * Never fabricates commentator names, satellite orbital positions, or unverified broadcast feeds.
     */
    internal fun buildMenaBroadcastGuide(
        match: FootballMatch,
        seed: Int,
        countryZone: UserCountryZone = UserZoneRegistry.getZoneByCode(UserZoneRegistry.DEFAULT_COUNTRY_CODE),
        sofascoreTvChannels: List<String> = emptyList()
    ): List<MenaBroadcastChannelInfo> {
        val normalizeKey: (String) -> String = { raw ->
            raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        }
        val (regionalPlaylistChannels, foreignPlaylistChannels) =
            FootballRepository.partitionRegionalVsForeignPlaylistChannels(
                match.userPlaylistChannels,
                countryZone
            )
        val playlistKeys = match.userPlaylistChannels
            .map(normalizeKey)
            .filter { it.isNotBlank() }
            .toSet()
        val confirmedKeys = (sofascoreTvChannels + match.sourceTvChannels)
            .map(normalizeKey)
            .filter { it.isNotBlank() }
            .toSet()
        val foreignKeys = foreignPlaylistChannels
            .map(normalizeKey)
            .filter { it.isNotBlank() }
            .toSet()

        val allOrderedChannels = (
            regionalPlaylistChannels +
                sofascoreTvChannels +
                match.sourceTvChannels +
                listOf(match.beinChannel) +
                match.fallbackMenaChannels +
                foreignPlaylistChannels
            )
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { normalizeKey(it) }

        val firstNonForeignIndex = allOrderedChannels.indexOfFirst { chName ->
            val key = normalizeKey(chName)
            !(key in foreignKeys && key !in confirmedKeys)
        }

        return allOrderedChannels.mapIndexed { index, chName ->
            val key = normalizeKey(chName)
            val lower = key
            val isForeign = key in foreignKeys && key !in confirmedKeys
            val confidence = when {
                key in playlistKeys -> ChannelConfidence.USER_PLAYLIST
                key in confirmedKeys -> ChannelConfidence.CONFIRMED
                else -> ChannelConfidence.INFERRED
            }
            val detectedProvider = when {
                lower.contains("arryadia") || lower.contains("snrt") || lower.contains("al aoula") || lower.contains("tamazight") ->
                    "SNRT / Arryadia"
                lower.contains("ssc") || lower.contains("thmanyah") || lower.contains("shahid") ->
                    "SSC Sports / Thmanyah"
                lower.contains("ad sport") || lower.contains("abu dhabi") || lower.contains("starz") ->
                    "Abu Dhabi Sports / STARZPLAY"
                lower.contains("alkass") || lower.contains("kass") ->
                    "Alkass Sports"
                lower.contains("on time") || lower.contains("ontime") ->
                    "ON Time Sports"
                lower.contains("dubai sport") ->
                    "Dubai Sports"
                else ->
                    UserZoneRegistry.detectProviderNameForChannel(chName, countryZone)
            }
            val provider = if (isForeign) {
                "Other Playlist Feed"
            } else {
                when (confidence) {
                    ChannelConfidence.INFERRED -> "Typical broadcaster"
                    ChannelConfidence.USER_PLAYLIST -> detectedProvider
                    ChannelConfidence.CONFIRMED -> detectedProvider
                }
            }
            val quality = when {
                lower.contains("4k") || lower.contains("uhd") || lower.contains("ultra") -> "4K UHD"
                lower.contains("max") -> "Max"
                lower.contains("extra") || lower.contains("xtra") -> "Extra"
                lower.contains("tnt") -> "TNT"
                lower.contains("fhd") -> "FHD"
                lower.contains("hd") -> "HD"
                else -> ""
            }
            MenaBroadcastChannelInfo(
                channelName = chName,
                providerGroup = provider,
                qualityBadge = quality,
                commentaryInfo = "",
                satelliteInfo = "",
                isPrimaryBroadcaster = !isForeign && index == firstNonForeignIndex,
                confidence = confidence,
                isForeignBackup = isForeign
            )
        }
    }

    private val playerPhotoCache = ConcurrentHashMap<String, String>()

    private fun normalizePhotoCacheScope(scopeKey: String): String =
        scopeKey.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")

    internal fun cachePlayerPhoto(playerName: String, url: String, scopeKey: String = "") {
        if (url.isBlank()) return
        val scopePrefix = normalizePhotoCacheScope(scopeKey).ifBlank { "global" }
        val rawLower = playerName.trim().lowercase(Locale.ROOT)
        if (rawLower.isNotBlank()) {
            playerPhotoCache["$scopePrefix:$rawLower"] = url
        }
        val normKey = normalizePlayerNameForMatch(playerName)
        if (normKey.isNotBlank()) {
            playerPhotoCache["$scopePrefix:$normKey"] = url
        }
    }

    internal fun resolveCuratedOrCachedPlayerPhoto(playerName: String, scopeKey: String = ""): String {
        val clean = playerName.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return ""
        val scopePrefix = normalizePhotoCacheScope(scopeKey).ifBlank { "global" }
        playerPhotoCache["$scopePrefix:$clean"]?.takeIf { it.isNotBlank() }?.let { return it }
        val normKey = normalizePlayerNameForMatch(playerName)
        if (normKey.isNotBlank()) {
            playerPhotoCache["$scopePrefix:$normKey"]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    /**
     * Substring-based hardcoded Sofascore portrait fallback table was intentionally removed (T-029)
     * to prevent misattributing portraits across namesakes (e.g. "Fred", "Pepe", "Nunez").
     * Portraits are resolved exclusively from real provider IDs or scoped team rosters.
     */
    internal fun resolveSofascoreFallbackPlayerPhoto(playerName: String): String = ""

    companion object {
        const val DOSSIER_CACHE_TTL_MS = 2 * 60 * 60 * 1000L

        internal fun matchesStandingTeamIdentity(
            rowTeamId: String,
            rowTeamName: String,
            matchTeamId: String,
            matchTeamName: String
        ): Boolean {
            fun normalizeTeamId(raw: String): String =
                raw.trim().removePrefix("espn_").removePrefix("apif_").removePrefix("tsdb_")
                    .lowercase(Locale.ROOT)
            val normRowId = normalizeTeamId(rowTeamId)
            val normMatchId = normalizeTeamId(matchTeamId)
            if (normRowId.isNotBlank() && normMatchId.isNotBlank() && normRowId == normMatchId) {
                return true
            }
            if (rowTeamName.isBlank() || matchTeamName.isBlank()) return false
            return FootballRepository.areSameClubNames(rowTeamName, matchTeamName)
        }

        /**
         * Single authoritative standings resolution policy shared across Overview, Insights,
         * PHONE Standings, and TV Standings.
         * - Preserves immutable published provider standings unchanged.
         * - Never applies live projection to FINISHED/UPCOMING matches or when inclusion is UNKNOWN/already included.
         * - Never projects from previously projected rows; always computes once from original publishedRows.
         */
        fun resolveStandingsState(
            publishedRows: List<LeagueStandingRow>,
            match: FootballMatch,
            eligibility: StandingsProjectionEligibility,
            competitionTitle: String = match.tournamentName,
            groupLabel: String? = null
        ): ResolvedStandingsState {
            val cleanPublished = publishedRows.filter { it.rank > 0 && it.teamName.isNotBlank() }
            if (cleanPublished.isEmpty()) {
                return ResolvedStandingsState(
                    publishedRows = emptyList(),
                    projectedRows = null,
                    eligibility = eligibility,
                    competitionTitle = competitionTitle.ifBlank { match.tournamentName },
                    groupLabel = groupLabel
                )
            }
            val isLiveOrHalf = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
            val hasValidScore = match.homeScore != null && match.awayScore != null && match.homeScore >= 0 && match.awayScore >= 0
            val alreadyProjected = cleanPublished.any { it.isProjected }
            val homeIdx = cleanPublished.indexOfFirst {
                it.isHomeTeam || matchesStandingTeamIdentity(it.teamId, it.teamName, match.homeTeamId, match.homeTeamName)
            }
            val awayIdx = cleanPublished.indexOfFirst {
                val idx = cleanPublished.indexOf(it)
                idx != homeIdx && (it.isAwayTeam || matchesStandingTeamIdentity(it.teamId, it.teamName, match.awayTeamId, match.awayTeamName))
            }
            val eligibleToProject = eligibility == StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE &&
                isLiveOrHalf &&
                hasValidScore &&
                !alreadyProjected &&
                homeIdx >= 0 &&
                awayIdx >= 0

            val projected = if (eligibleToProject) {
                computeLiveInPlayStandings(cleanPublished, match)
            } else {
                null
            }
            return ResolvedStandingsState(
                publishedRows = cleanPublished,
                projectedRows = projected,
                eligibility = if (eligibleToProject) eligibility else if (!isLiveOrHalf) StandingsProjectionEligibility.ALREADY_INCLUDED_OR_FINAL else eligibility,
                competitionTitle = competitionTitle.ifBlank { match.tournamentName },
                groupLabel = groupLabel
            )
        }

        fun resolveStandingsState(dossier: MatchFullDossier): ResolvedStandingsState =
            resolveStandingsState(
                publishedRows = dossier.standingsTable,
                match = dossier.match,
                eligibility = dossier.standingsProjectionEligibility,
                competitionTitle = dossier.standingsCompetitionName.ifBlank { dossier.match.tournamentName },
                groupLabel = dossier.standingsGroupLabel
            )

        fun computeLiveInPlayStandings(
            officialStandings: List<LeagueStandingRow>,
            match: FootballMatch
        ): List<LeagueStandingRow> {
            if (officialStandings.isEmpty()) return emptyList()
            // Guard 1: Never project from already-projected rows (prevents double-counting)
            if (officialStandings.any { it.isProjected }) return officialStandings
            // Guard 2: Never apply live projection to FINISHED, UPCOMING, or non-in-play matches
            if (match.status != MatchStatus.LIVE && match.status != MatchStatus.HALFTIME) return officialStandings
            val hScore = match.homeScore ?: return officialStandings
            val aScore = match.awayScore ?: return officialStandings
            if (hScore < 0 || aScore < 0) return officialStandings

            fun parseGoalDiff(gd: String): Int =
                gd.replace("+", "").trim().toIntOrNull() ?: 0

            fun formatGoalDiff(gd: Int): String =
                if (gd > 0) "+$gd" else gd.toString()

            val homeIdx = officialStandings.indexOfFirst {
                it.isHomeTeam || matchesStandingTeamIdentity(it.teamId, it.teamName, match.homeTeamId, match.homeTeamName)
            }
            val awayIdx = officialStandings.indexOfFirst { row ->
                val idx = officialStandings.indexOf(row)
                idx != homeIdx && (row.isAwayTeam || matchesStandingTeamIdentity(row.teamId, row.teamName, match.awayTeamId, match.awayTeamName))
            }
            if (homeIdx < 0 && awayIdx < 0) return officialStandings

            val adjusted = officialStandings.mapIndexed { idx, row ->
                when (idx) {
                    homeIdx -> {
                        val winInc = if (hScore > aScore) 1 else 0
                        val drawInc = if (hScore == aScore) 1 else 0
                        val lossInc = if (hScore < aScore) 1 else 0
                        val ptsInc = when {
                            hScore > aScore -> 3
                            hScore == aScore -> 1
                            else -> 0
                        }
                        val newGd = parseGoalDiff(row.goalDiffFormatted) + (hScore - aScore)
                        row.copy(
                            played = row.played + 1,
                            wins = row.wins + winInc,
                            draws = row.draws + drawInc,
                            losses = row.losses + lossInc,
                            goalDiffFormatted = formatGoalDiff(newGd),
                            points = row.points + ptsInc,
                            isHomeTeam = true,
                            isProjected = true
                        )
                    }
                    awayIdx -> {
                        val winInc = if (aScore > hScore) 1 else 0
                        val drawInc = if (aScore == hScore) 1 else 0
                        val lossInc = if (aScore < hScore) 1 else 0
                        val ptsInc = when {
                            aScore > hScore -> 3
                            aScore == hScore -> 1
                            else -> 0
                        }
                        val newGd = parseGoalDiff(row.goalDiffFormatted) + (aScore - hScore)
                        row.copy(
                            played = row.played + 1,
                            wins = row.wins + winInc,
                            draws = row.draws + drawInc,
                            losses = row.losses + lossInc,
                            goalDiffFormatted = formatGoalDiff(newGd),
                            points = row.points + ptsInc,
                            isAwayTeam = true,
                            isProjected = true
                        )
                    }
                    else -> row.copy(isProjected = true)
                }
            }

            val sorted = adjusted.sortedWith(
                compareByDescending<LeagueStandingRow> { it.points }
                    .thenByDescending { parseGoalDiff(it.goalDiffFormatted) }
                    .thenByDescending { it.wins }
                    .thenBy { it.rank }
            )

            return sorted.mapIndexed { index, row ->
                val newRank = index + 1
                val delta = row.rank - newRank
                row.copy(
                    rank = newRank,
                    liveRankDelta = delta,
                    isProjected = true
                )
            }
        }

        fun buildApiSportsPlayerPhotoUrl(playerId: Long): String =
            if (playerId > 0L) "https://media.api-sports.io/football/players/$playerId.png" else ""

        /**
         * Retired Sofascore portrait endpoint removed (T-059); portraits now come exclusively
         * from API-Football, ESPN headshots, 365Scores, and team-scoped TheSportsDB rosters.
         */
        fun buildSofascorePlayerPhotoUrl(playerId: Long): String = ""

        fun build365ScoresAthletePhotoUrl(athleteId: Long): String =
            if (athleteId > 0L) "https://imagecache.365scores.com/image/upload/f_png,w_120,h_120,c_limit,q_auto:eco/v1/Athletes/$athleteId" else ""
    }
}
