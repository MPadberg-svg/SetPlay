package com.example.data.repository

import android.content.Context
import com.example.BuildConfig
import com.example.data.local.FavoriteTeamDao
import com.example.data.local.KickoffDaySnapshotDao
import com.example.data.local.StreamDao
import com.example.data.local.StreamVaultDatabase
import com.example.data.local.TournamentPreferenceDao
import com.example.data.model.FavoriteTeamEntity
import com.example.data.model.KickoffDaySnapshotEntity
import com.example.data.model.StreamEntity
import com.example.data.model.TournamentPreferenceEntity
import com.example.data.remote.KickoffEdgeClient
import com.example.data.remote.KickoffStaticIndexManager
import com.example.ui.home.KickoffUiPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 5-Day Interactive Matchday Timeline for SetPlay KickOff Arena.
 * Upgrades the previous 2-day view into a full 5-day match week (Yesterday, Today, Tomorrow, +2 Days, +3 Days)
 * formatted in Morocco timezone (Africa/Casablanca • GMT+1).
 */
enum class MatchDayTab(val defaultLabel: String, val dayOffset: Int) {
    YESTERDAY("Yesterday", -1),
    TODAY("Today", 0),
    TOMORROW("Tomorrow", 1),
    DAY_PLUS_2("+2 Days", 2),
    DAY_PLUS_3("+3 Days", 3),
    DAY_PLUS_4("+4 Days", 4),
    DAY_PLUS_5("+5 Days", 5),
    DAY_PLUS_6("+6 Days", 6);

    private fun resolveTabTimeZone(timeZoneId: String): TimeZone {
        val nowMs = System.currentTimeMillis()
        val offsetMs = KickoffTimeEngine.resolveOffsetMillis(timeZoneId, nowMs)
        return KickoffTimeEngine.buildFixedOffsetTimeZone(offsetMs, timeZoneId)
    }

    fun getDynamicTitle(timeZoneId: String = "Africa/Casablanca"): String {
        return when (this) {
            YESTERDAY -> "Yesterday"
            TODAY -> "Today"
            TOMORROW -> "Tomorrow"
            DAY_PLUS_2, DAY_PLUS_3, DAY_PLUS_4, DAY_PLUS_5, DAY_PLUS_6 -> {
                val tz = resolveTabTimeZone(timeZoneId)
                val cal = Calendar.getInstance(tz)
                cal.add(Calendar.DAY_OF_YEAR, dayOffset)
                SimpleDateFormat("EEE d", Locale.US).apply {
                    timeZone = tz
                }.format(cal.time)
            }
        }
    }

    fun getDynamicDateSubtitle(timeZoneId: String = "Africa/Casablanca"): String {
        val tz = resolveTabTimeZone(timeZoneId)
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return SimpleDateFormat("dd MMM", Locale.US).apply {
            timeZone = tz
        }.format(cal.time)
    }

    fun getDayOfMonthNumber(timeZoneId: String = "Africa/Casablanca"): String {
        val tz = resolveTabTimeZone(timeZoneId)
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return SimpleDateFormat("dd", Locale.US).apply {
            timeZone = tz
        }.format(cal.time)
    }

    fun getMonthShortUpper(timeZoneId: String = "Africa/Casablanca"): String {
        val tz = resolveTabTimeZone(timeZoneId)
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return SimpleDateFormat("MMM", Locale.US).apply {
            timeZone = tz
        }.format(cal.time).uppercase(Locale.US)
    }

    fun getWeekdayFullUpper(timeZoneId: String = "Africa/Casablanca"): String {
        val tz = resolveTabTimeZone(timeZoneId)
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return SimpleDateFormat("EEEE", Locale.US).apply {
            timeZone = tz
        }.format(cal.time).uppercase(Locale.US)
    }

    fun getShortDayCode(timeZoneId: String = "Africa/Casablanca"): String {
        return when (this) {
            YESTERDAY -> "YEST"
            TODAY -> "TODAY"
            TOMORROW -> "TOM"
            DAY_PLUS_2, DAY_PLUS_3, DAY_PLUS_4, DAY_PLUS_5, DAY_PLUS_6 -> {
                val tz = resolveTabTimeZone(timeZoneId)
                val cal = Calendar.getInstance(tz)
                cal.add(Calendar.DAY_OF_YEAR, dayOffset)
                SimpleDateFormat("EEE", Locale.US).apply {
                    timeZone = tz
                }.format(cal.time).uppercase(Locale.US)
            }
        }
    }

    fun getCompactNavigatorLabel(timeZoneId: String = "Africa/Casablanca"): String {
        val tz = resolveTabTimeZone(timeZoneId)
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        val datePart = SimpleDateFormat("dd/MM", Locale.US).apply {
            timeZone = tz
        }.format(cal.time)
        val weekdayPart = SimpleDateFormat("EEE", Locale.US).apply {
            timeZone = tz
        }.format(cal.time).uppercase(Locale.US)
        return when (this) {
            TODAY -> "Today · $datePart $weekdayPart"
            YESTERDAY -> "Yesterday · $datePart $weekdayPart"
            TOMORROW -> "Tomorrow · $datePart $weekdayPart"
            DAY_PLUS_2, DAY_PLUS_3, DAY_PLUS_4, DAY_PLUS_5, DAY_PLUS_6 -> "$datePart $weekdayPart"
        }
    }

    // Backwards-compatible property used by UI components
    val label: String
        get() = getDynamicTitle()

    companion object {
        val FORWARD_SEVEN_DAYS: List<MatchDayTab> = listOf(
            TODAY,
            TOMORROW,
            DAY_PLUS_2,
            DAY_PLUS_3,
            DAY_PLUS_4,
            DAY_PLUS_5,
            DAY_PLUS_6
        )

        val forwardTimelineTabs: List<MatchDayTab> = FORWARD_SEVEN_DAYS

        val ALL_NAVIGABLE_DAYS: List<MatchDayTab> = listOf(
            YESTERDAY,
            TODAY,
            TOMORROW,
            DAY_PLUS_2,
            DAY_PLUS_3,
            DAY_PLUS_4,
            DAY_PLUS_5,
            DAY_PLUS_6
        )
    }
}

enum class MatchStatus {
    LIVE,
    HALFTIME,
    UPCOMING,
    FINISHED,
    POSTPONED,
    CANCELLED,
    SUSPENDED
}

data class FootballTeam(
    val teamId: String,
    val name: String,
    val shortName: String,
    val badgeUrl: String,
    val country: String,
    val primaryLeague: String
)

enum class CompetitionCategory(
    val id: String,
    val displayTitle: String,
    val shortTitle: String
) {
    EUROPEAN("EUROPEAN", "European Competitions", "European"),
    AFRICAN_ARAB("AFRICAN_ARAB", "African & Arab Competitions", "African & Arab"),
    INTERNATIONAL("INTERNATIONAL", "International Fixtures", "International")
}

data class TournamentCatalogItem(
    val tournamentId: String,
    val name: String,
    val countryOrRegion: String,
    val espnSlug: String,
    val sportsDbLeagueId: String,
    val primaryMenaProvider: String,
    val defaultBeinPool: List<String>,
    val fallbackMenaPool: List<String>,
    val defaultSortOrder: Int,
    val category: CompetitionCategory = CompetitionCategory.EUROPEAN
)

enum class DataFreshness {
    LIVE,
    RECENT,
    CACHED,
    STALE,
    UNAVAILABLE
}

data class FootballMatch(
    val matchId: String,
    val tournamentId: String,
    val tournamentName: String,
    val tournamentRegion: String,
    val dayTab: MatchDayTab,
    val kickoffTimeFormatted: String, // e.g. "20:00" (Morocco GMT+1)
    val kickoffDateFormatted: String, // e.g. "Today • GMT+1"
    val status: MatchStatus,
    val liveMinuteOrBadge: String,    // e.g. "67'", "1H", "HT", "2H", "FT", "20:00"
    val homeTeamId: String,
    val homeTeamName: String,
    val homeTeamBadge: String,
    val homeScore: Int?,
    val awayTeamId: String,
    val awayTeamName: String,
    val awayTeamBadge: String,
    val awayScore: Int?,
    val stadiumName: String,
    val cityName: String,
    val beinChannel: String,          // Primary MENA broadcaster channel (beIN Sports or regional MENA rights holder)
    val beinChannelNumberHint: String,
    val menaProviderName: String = "beIN Sports", // e.g., "beIN Sports", "Arryadia TNT", "SSC Sports", "AD Sports", "SNRT"
    val fallbackMenaChannels: List<String> = emptyList(), // Alternate MENA broadcasters if primary doesn't offer the game
    val sourceTvChannels: List<String> = emptyList(), // Exact TV channel names as provided directly by the upstream source
    val userPlaylistChannels: List<String> = emptyList(), // Channels verified directly in the user's active IPTV playlist
    val stageOrRound: String = "Regular Season",
    val sportsDbEventId: String = "",
    val espnEventId: String = "",
    val apiFootballFixtureId: String = "",
    val halfTimeScore: String? = null,      // e.g. "1 - 0"
    val fullTimeScore: String? = null,      // e.g. "2 - 1"
    val homeRedCards: Int = 0,
    val awayRedCards: Int = 0,
    val goalScorersSummary: String? = null, // e.g. "Mbappé 18', Bellingham 67'"
    val referenceMoroccoTime: String = kickoffTimeFormatted, // Canonical GMT+1 reference time for instant Country Zone conversion
    val kickoffEpochMs: Long = FootballRepository.deriveDefaultKickoffEpochMs(dayTab, kickoffTimeFormatted),
    val sourceProvider: String = "",
    val fetchedAtEpochMs: Long = 0L,
    val dataFreshness: DataFreshness = DataFreshness.RECENT
)

data class MenaChannelMatchResult(
    val favoriteMatches: List<StreamEntity>,
    val livePlaylistCandidates: List<StreamEntity>,
    val resolvedChannelLabel: String,
    val resolvedProviderName: String,
    val usedMenaFallbackProvider: Boolean,
    val availableMenaChannelOptions: List<String>,
    val optionsAvailableInFavorites: Set<String> = emptySet()
)

internal data class SportsDbTvBroadcastEntry(
    val eventId: String,
    val eventTitleNormalized: String,
    val channelName: String,
    val country: String,
    val eventTitleRaw: String = ""
)

internal data class NormalizedChannelProfile(
    val normalizedText: String,
    val canonicalProvider: String,
    val channelNumbers: List<String>,
    val subBrandTokens: Set<String>,
    val languageTokens: Set<String> = emptySet(),
    val is4kFeed: Boolean = false,
    val canonicalKey: String = ""
)

data class LiveScoreSyncState(
    val isPollingActive: Boolean = false,
    val isSyncingDelta: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
    val lastSyncedTimeFormatted: String = "",
    val pollCycleCount: Int = 0,
    val activeLiveMatchesCount: Int = 0,
    val primaryLiveSource: String = "SportAPI.ai Live"
)

/**
 * Dual-API Hybrid Football Service tailored for Morocco & MENA region:
 * - API #1: SportAPI.ai (`https://sportapi.ai/api`) — Primary for Live Scores, Real-Time Match Status (`1H`, `HT`, `2H`, `FT`) & Fixtures.
 *   Authenticated via `X-Api-Key: BuildConfig.SPORTAPI_AI_KEY` and `Accept: application/json`.
 *   Rate-limited to 2,000 requests/day; polled every 60s only when at least one displayed match is currently `LIVE`.
 * - API #2: TheSportsDB Free v1 API (`https://www.thesportsdb.com/api/v1/json/123`) — Primary for TV Broadcast Listings (`eventstv.php`),
 *   High-Res `/tiny` Team Badges (`strBadge/tiny`, `strHomeTeamBadge/tiny`, `strAwayTeamBadge/tiny`), and League Schedules (`eventsday.php` + Botola Pro `4520`).
 *   Rate-limited to 30 requests/minute.
 */
class FootballRepository(
    context: Context,
    private val favoriteTeamDao: FavoriteTeamDao,
    private val tournamentPreferenceDao: TournamentPreferenceDao,
    private val streamDao: StreamDao,
    private val injectedSnapshotDao: KickoffDaySnapshotDao? = null
) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("setplay_football_prefs", Context.MODE_PRIVATE)
    private val kickoffDaySnapshotDao: KickoffDaySnapshotDao by lazy {
        injectedSnapshotDao ?: StreamVaultDatabase.getInstance(appContext).kickoffDaySnapshotDao()
    }

    init {
        ensureClubAliasDictionaryLoaded(appContext)
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    // Rate-limiters & caches:
    // 1. SportAPI.ai: 2,000 requests/day max, 55-second cache for live polls
    private val sportApiDayCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()
    private val sportApiDailyCounter = AtomicInteger(0)

    // 2. TheSportsDB v1/json/123: 30 requests/minute sliding window + per-day cache
    private val sportsDbEventsCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()
    private val sportsDbTvCache = ConcurrentHashMap<String, Pair<Long, List<SportsDbTvBroadcastEntry>>>()
    private val sofascoreDayTvCache = ConcurrentHashMap<String, Pair<Long, List<SportsDbTvBroadcastEntry>>>()
    private val sofascoreEventTvCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val sofascoreChannelNameCache = ConcurrentHashMap<Long, String>()

    // 3. API-Football cache (6-hour TTL; caps background schedule calls at 4/day, reserving 96/day for Match Center dossiers)
    private val apiFootballDayCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()
    internal val apiFootballRemainingQuota: AtomicInteger
        get() = sharedApiFootballRemainingQuota

    // 4. Football-Data.org v4 cache (10 req/min sliding window + 30m per-day cache)
    private val footballDataDayCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()

    // 5. 365Scores zero-key web API cache (90s TTL for TODAY, 30m TTL for other tabs)
    private val scores365DayCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()

    // 6. Active playlist Live TV streams in-memory snapshot cache (60s TTL; eliminates per-match SQLite queries)
    @Volatile
    private var cachedLiveStreamsSnapshot: Pair<Long, List<StreamEntity>>? = null
    @Volatile
    private var cachedLiveStreamsPlaylistId: Long = -1L

    // 5. 5-Tab Match Center Enricher (Lineups, 2D Pitch, Timeline, Stats, H2H/Standings, MENA TV Guide)
    private val matchCenterEnricher = MatchCenterEnricher(
        httpClient = httpClient,
        canAcquireSportsDbPermit = ::canAcquireSportsDbPermit
    )

    // 6. Dynamic FIFA World Ranking & Confederation Top-N Qualification Engine
    val internationalRankingResolver = InternationalRankingResolver(
        context = context,
        httpClient = httpClient
    )

    // 7. API Key Monitoring & Source Management Engine
    val sourceMonitor = KickoffSourceMonitor(
        context = context,
        httpClient = httpClient
    )

    // 8. Per-day in-memory TTL cache keyed by "${isoDateStr}_${zone.countryCode}"
    private val dayMatchesTtlCache = ConcurrentHashMap<String, Pair<Long, List<FootballMatch>>>()

    // 9. Single-flight deduplication map for concurrent fetchMatchesForDay calls
    private val inFlightDayFetches = ConcurrentHashMap<String, CompletableDeferred<List<FootballMatch>>>()

    internal fun passesInternationalQualificationFilter(
        tournament: TournamentCatalogItem,
        homeTeamName: String,
        awayTeamName: String,
        homeCountryCode: String = "",
        awayCountryCode: String = ""
    ): Boolean {
        if (tournament.category != CompetitionCategory.INTERNATIONAL) return true
        return internationalRankingResolver.isQualifiedInternationalFixture(
            homeTeamName = homeTeamName,
            awayTeamName = awayTeamName,
            homeCountryCode = homeCountryCode,
            awayCountryCode = awayCountryCode
        )
    }

    suspend fun fetchMatchFullDossier(
        match: FootballMatch,
        forceRefresh: Boolean = false,
        countryZone: UserCountryZone = getSelectedCountryZone(),
        seasonTimeMode: SeasonTimeMode = getSelectedSeasonTimeMode()
    ): MatchFullDossier = matchCenterEnricher.fetchMatchFullDossier(match, forceRefresh, countryZone, seasonTimeMode)

    val favoriteTeamsFlow: Flow<List<FavoriteTeamEntity>> = favoriteTeamDao.getAllFavoriteTeams()
    val tournamentPreferencesFlow: Flow<List<TournamentPreferenceEntity>> =
        tournamentPreferenceDao.getAllTournamentPreferences()

    fun hasCompletedTeamsOnboarding(): Boolean {
        return prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
    }

    fun setTeamsOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    fun hasCompletedCountryZoneOnboarding(): Boolean {
        return prefs.getBoolean(KEY_COUNTRY_ONBOARDING_COMPLETED, false)
    }

    fun setCountryZoneOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_COUNTRY_ONBOARDING_COMPLETED, completed).apply()
    }

    private val zonePrefsLock = Any()

    init {
        migrateLegacyMoroccoManualOffsetIfNeeded()
    }

    private fun migrateLegacyMoroccoManualOffsetIfNeeded() = synchronized(zonePrefsLock) {
        if (!prefs.getBoolean(KEY_MA_2026C_OFFSET_MIGRATED, false)) {
            val savedCode = prefs.getString(KEY_SELECTED_COUNTRY_CODE, UserZoneRegistry.DEFAULT_COUNTRY_CODE)
            val zone = UserZoneRegistry.getZoneByCode(savedCode)
            val editor = prefs.edit().putBoolean(KEY_MA_2026C_OFFSET_MIGRATED, true)
            if (zone.countryCode == "MA" && prefs.getInt(KEY_MANUAL_TIME_OFFSET_MINUTES, 0) != 0) {
                editor.putInt(KEY_MANUAL_TIME_OFFSET_MINUTES, 0)
            }
            editor.apply()
        }
    }

    fun getSelectedCountryZone(): UserCountryZone {
        val savedCode = prefs.getString(KEY_SELECTED_COUNTRY_CODE, UserZoneRegistry.DEFAULT_COUNTRY_CODE)
        return UserZoneRegistry.getZoneByCode(savedCode)
    }

    fun setSelectedCountryZone(countryCode: String): UserCountryZone = synchronized(zonePrefsLock) {
        val zone = UserZoneRegistry.getZoneByCode(countryCode)
        prefs.edit()
            .putString(KEY_SELECTED_COUNTRY_CODE, zone.countryCode)
            .apply()
        zone
    }

    fun getManualTimeOffsetMinutes(): Int {
        val raw = prefs.getInt(KEY_MANUAL_TIME_OFFSET_MINUTES, 0)
        val snapped = (raw / 60) * 60
        return snapped.coerceIn(-180, 180)
    }

    fun setManualTimeOffsetMinutes(offsetMinutes: Int): Int = synchronized(zonePrefsLock) {
        val snapped = (offsetMinutes / 60) * 60
        val clamped = snapped.coerceIn(-180, 180)
        prefs.edit()
            .putInt(KEY_MANUAL_TIME_OFFSET_MINUTES, clamped)
            .apply()
        clamped
    }

    fun getSelectedSeasonTimeMode(): SeasonTimeMode {
        val savedMode = prefs.getString(KEY_SELECTED_SEASON_TIME_MODE, SeasonTimeMode.AUTO.code)
        return SeasonTimeMode.fromCode(savedMode)
    }

    fun setSelectedSeasonTimeMode(mode: SeasonTimeMode): SeasonTimeMode = synchronized(zonePrefsLock) {
        prefs.edit()
            .putString(KEY_SELECTED_SEASON_TIME_MODE, mode.code)
            .apply()
        mode
    }

    /**
     * Atomically persists country zone, manual time offset, and season mode in a single
     * SharedPreferences transaction under [zonePrefsLock] so rapid updates never race or tear.
     */
    fun saveZoneClockPreferences(
        countryCode: String,
        manualOffsetMinutes: Int,
        seasonTimeMode: SeasonTimeMode
    ) = synchronized(zonePrefsLock) {
        val zone = UserZoneRegistry.getZoneByCode(countryCode)
        val clampedOffset = ((manualOffsetMinutes / 60) * 60).coerceIn(-180, 180)
        prefs.edit()
            .putString(KEY_SELECTED_COUNTRY_CODE, zone.countryCode)
            .putInt(KEY_MANUAL_TIME_OFFSET_MINUTES, clampedOffset)
            .putString(KEY_SELECTED_SEASON_TIME_MODE, seasonTimeMode.code)
            .apply()
    }

    fun getKickoffUiPreferences(): KickoffUiPreferences {
        return KickoffUiPreferences(
            use24HourFormat = prefs.getBoolean("kickoff_pref_24h", true),
            hideLiveAndFinalScores = prefs.getBoolean("kickoff_pref_hide_scores", false),
            compactCardDensity = prefs.getBoolean("kickoff_pref_compact_cards", false),
            autoFallbackEmptyLeagueDay = prefs.getBoolean("kickoff_pref_auto_fallback_day", true)
        )
    }

    fun saveKickoffUiPreferences(prefsModel: KickoffUiPreferences): KickoffUiPreferences {
        prefs.edit()
            .putBoolean("kickoff_pref_24h", prefsModel.use24HourFormat)
            .putBoolean("kickoff_pref_hide_scores", prefsModel.hideLiveAndFinalScores)
            .putBoolean("kickoff_pref_compact_cards", prefsModel.compactCardDensity)
            .putBoolean("kickoff_pref_auto_fallback_day", prefsModel.autoFallbackEmptyLeagueDay)
            .apply()
        return prefsModel
    }

    suspend fun prioritizeCountrySpotlightTournament(zone: UserCountryZone = getSelectedCountryZone()) {
        ensureDefaultTournamentsInitialized()
        val spotlightId = zone.spotlightTournamentId
        if (spotlightId.isBlank()) return
        val existing = tournamentPreferenceDao.getAllTournamentPreferencesOnce()
        val target = existing.firstOrNull { it.tournamentId == spotlightId } ?: return
        val updated = existing.map { pref ->
            if (pref.tournamentId == target.tournamentId) {
                pref.copy(isEnabled = true, isPinned = true, sortOrder = 0)
            } else if (pref.sortOrder < target.sortOrder) {
                pref.copy(sortOrder = pref.sortOrder + 1)
            } else {
                pref
            }
        }
        tournamentPreferenceDao.upsertPreferences(updated)
    }

    suspend fun toggleFavoriteTeam(team: FootballTeam) {
        val current = favoriteTeamDao.getAllFavoriteTeamsOnce()
        val exists = current.any {
            it.teamId.equals(team.teamId, ignoreCase = true) ||
                it.teamName.equals(team.name, ignoreCase = true)
        }
        if (exists) {
            val match = current.first {
                it.teamId.equals(team.teamId, ignoreCase = true) ||
                    it.teamName.equals(team.name, ignoreCase = true)
            }
            favoriteTeamDao.removeFavoriteTeam(match.teamId)
        } else {
            favoriteTeamDao.insertFavoriteTeam(
                FavoriteTeamEntity(
                    teamId = team.teamId,
                    teamName = team.name,
                    shortName = team.shortName.ifBlank { team.name.take(3).uppercase() },
                    badgeUrl = toTinySportsDbBadgeUrl(team.badgeUrl),
                    country = team.country,
                    primaryLeague = team.primaryLeague
                )
            )
        }
    }

    suspend fun removeFavoriteTeam(teamId: String) {
        favoriteTeamDao.removeFavoriteTeam(teamId)
    }

    suspend fun ensureDefaultTournamentsInitialized() {
        val existing = tournamentPreferenceDao.getAllTournamentPreferencesOnce()
        if (existing.isEmpty()) {
            val defaults = ALL_TOURNAMENTS.map { item ->
                TournamentPreferenceEntity(
                    tournamentId = item.tournamentId,
                    tournamentName = item.name,
                    countryOrRegion = item.countryOrRegion,
                    isEnabled = true,
                    isPinned = item.defaultSortOrder <= 3,
                    sortOrder = item.defaultSortOrder
                )
            }
            tournamentPreferenceDao.upsertPreferences(defaults)
        } else {
            val catalogMap = ALL_TOURNAMENTS.associateBy { it.tournamentId }
            val existingById = existing.associateBy { it.tournamentId }
            val synced = ALL_TOURNAMENTS.map { catalogItem ->
                val prev = existingById[catalogItem.tournamentId]
                if (prev != null) {
                    prev.copy(
                        tournamentName = catalogItem.name,
                        countryOrRegion = catalogItem.countryOrRegion,
                        sortOrder = catalogItem.defaultSortOrder
                    )
                } else {
                    TournamentPreferenceEntity(
                        tournamentId = catalogItem.tournamentId,
                        tournamentName = catalogItem.name,
                        countryOrRegion = catalogItem.countryOrRegion,
                        isEnabled = true,
                        isPinned = catalogItem.defaultSortOrder <= 3,
                        sortOrder = catalogItem.defaultSortOrder
                    )
                }
            }
            tournamentPreferenceDao.upsertPreferences(synced)
        }
    }

    suspend fun setTournamentEnabled(tournamentId: String, enabled: Boolean) {
        val existing = tournamentPreferenceDao.getAllTournamentPreferencesOnce()
            .find { it.tournamentId == tournamentId }
        if (existing != null) {
            tournamentPreferenceDao.upsertPreference(existing.copy(isEnabled = enabled))
        }
    }

    suspend fun toggleTournamentPinned(tournamentId: String) {
        val existing = tournamentPreferenceDao.getAllTournamentPreferencesOnce()
            .find { it.tournamentId == tournamentId }
        if (existing != null) {
            tournamentPreferenceDao.upsertPreference(existing.copy(isPinned = !existing.isPinned))
        }
    }

    suspend fun enableAllTournaments() {
        val existing = tournamentPreferenceDao.getAllTournamentPreferencesOnce()
        tournamentPreferenceDao.upsertPreferences(existing.map { it.copy(isEnabled = true) })
    }

    /**
     * Searches global football teams manually by user query across:
     * 1. TheSportsDB v1 API (`https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t={TeamName}`) with `/tiny` badge URLs
     * 2. SportAPI.ai (`https://sportapi.ai/api`) if configured
     * 3. ESPN Public Soccer Team Search API (`site.web.api.espn.com/apis/common/v3/search`)
     * 4. Built-in global team index for instant zero-latency matching
     */
    suspend fun searchGlobalTeams(query: String): List<FootballTeam> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return@withContext emptyList()
        }

        val combined = LinkedHashMap<String, FootballTeam>()

        // 1. Instant local global index match so partial queries immediately return crests
        GLOBAL_TEAM_INDEX.filter { team ->
            team.name.contains(trimmed, ignoreCase = true) ||
                team.shortName.contains(trimmed, ignoreCase = true) ||
                team.country.contains(trimmed, ignoreCase = true) ||
                team.primaryLeague.contains(trimmed, ignoreCase = true)
        }.forEach { team ->
            combined[normalizeTeamNameForMerge(team.name)] = team.copy(
                badgeUrl = toTinySportsDbBadgeUrl(team.badgeUrl)
            )
        }

        // 2. Live API queries in parallel with fault-tolerant supervisorScope + runCatching (Promise.allSettled equivalent)
        supervisorScope {
            val sportsDbDeferred = async { runCatching { searchTeamsFromTheSportsDb(trimmed) }.getOrDefault(emptyList()) }
            val sportApiDeferred = async { runCatching { searchTeamsFromSportApiAi(trimmed) }.getOrDefault(emptyList()) }
            val espnDeferred = async { runCatching { searchTeamsFromEspn(trimmed) }.getOrDefault(emptyList()) }
            val apiFootballDeferred = async { runCatching { searchTeamsFromApiFootball(trimmed) }.getOrDefault(emptyList()) }

            // Prioritize TheSportsDB first for `/tiny` high-res badges
            val liveResults = awaitAll(sportsDbDeferred, sportApiDeferred, espnDeferred, apiFootballDeferred).flatten()
            for (team in liveResults) {
                val key = normalizeTeamNameForMerge(team.name).ifBlank { team.name.lowercase(Locale.ROOT) }
                val existing = combined[key]
                if (existing == null) {
                    combined[key] = team
                } else if ((existing.badgeUrl.isBlank() || !existing.badgeUrl.endsWith("/tiny")) && team.badgeUrl.isNotBlank()) {
                    combined[key] = existing.copy(badgeUrl = team.badgeUrl)
                }
            }
        }

        combined.values.take(35).toList()
    }

    internal fun resolveSportApiKey(): String {
        val defaultKey = Companion.resolveSportApiKey()
        return sourceMonitor.resolveActiveApiKey(KickoffProviderId.SPORT_API_AI, defaultKey)
    }

    fun isSportApiKeyConfigured(): Boolean {
        return resolveSportApiKey().isNotEmpty()
    }

    internal fun isApiFootballKeyConfigured(): Boolean = resolveApiFootballKey().isNotEmpty()

    internal fun resolveApiFootballKey(): String {
        val defaultKey = Companion.resolveApiFootballKey()
        return sourceMonitor.resolveActiveApiKey(KickoffProviderId.API_FOOTBALL, defaultKey)
    }

    internal fun resolveFootballDataKey(): String {
        val defaultKey = Companion.resolveFootballDataKey()
        return sourceMonitor.resolveActiveApiKey(KickoffProviderId.FOOTBALL_DATA_ORG, defaultKey)
    }

    fun isFootballDataKeyConfigured(): Boolean = resolveFootballDataKey().isNotEmpty()

    /**
     * Enforces TheSportsDB Free v1 rate limit of 30 requests/minute across both FootballRepository and MatchCenterEnricher.
     */
    internal fun canAcquireSportsDbPermit(): Boolean = Companion.tryAcquireSharedSportsDbPermit()

    /**
     * Appends `/tiny` to TheSportsDB badge URLs (`strBadge`, `strHomeTeamBadge`, `strAwayTeamBadge`)
     * for fast mobile rendering, as specified in the TheSportsDB v1 API integration guidelines.
     */
    fun toTinySportsDbBadgeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed == "null") return ""
        return if (trimmed.contains("thesportsdb.com", ignoreCase = true) && !trimmed.endsWith("/tiny")) {
            "${trimmed.trimEnd('/')}/tiny"
        } else {
            trimmed
        }
    }

    /**
     * Normalizes team names by stripping accents/diacritics, common club prefixes/suffixes
     * ("FC", "AC", "CA", "Club", "CF", "SC", "AS", "RS", "FK", "SK", "LOSC", "OGC", "SL", "BSC", "SV"),
     * and resolving multi-language / city-suffixed club names (e.g. "Feyenoord Rotterdam" -> "feyenoord",
     * "Internazionale" / "Inter Milan" -> "inter milan", "Paris Saint-Germain" / "PSG" -> "paris saint germain")
     * so records from SportAPI.ai, ESPN, API-Football, and TheSportsDB always merge into a single match.
     */
    fun normalizeTeamNameForMerge(rawName: String): String =
        Companion.normalizeTeamNameForMerge(rawName)

    internal fun buildCanonicalMatchId(
        tournamentId: String,
        isoDate: String,
        homeTeamName: String,
        awayTeamName: String
    ): String {
        val cleanTournament = tournamentId.trim().lowercase(Locale.ROOT)
        val cleanDate = isoDate.trim()
        val normHome = normalizeTeamNameForMerge(homeTeamName)
        val normAway = normalizeTeamNameForMerge(awayTeamName)
        return "${cleanTournament}|${cleanDate}|${normHome}|${normAway}"
    }

    internal fun canonicalizeClubMergeName(normalized: String): String =
        Companion.canonicalizeClubMergeName(normalized)

    internal fun canonicalizeDisplayTeamName(rawName: String): String =
        Companion.canonicalizeDisplayTeamName(rawName)

    internal fun isSeniorFirstTeamFixture(
        homeTeamName: String,
        awayTeamName: String,
        rawLeagueName: String = "",
        stageOrRound: String = ""
    ): Boolean = Companion.isSeniorFirstTeamFixture(homeTeamName, awayTeamName, rawLeagueName, stageOrRound)

    internal fun doesEventMatchExpectedIsoDate(
        rawIsoOrDate: String,
        expectedIsoDate: String?,
        rawFallbackDate: String = ""
    ): Boolean = Companion.doesEventMatchExpectedIsoDate(
        rawIsoOrDate = rawIsoOrDate,
        expectedIsoDate = expectedIsoDate,
        rawFallbackDate = rawFallbackDate,
        timeZoneId = getSelectedCountryZone().timeZoneId,
        manualOffsetMinutes = if (getSelectedSeasonTimeMode() == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else 0
    )

    internal fun areSameClubNames(nameA: String, nameB: String): Boolean =
        Companion.areSameClubNames(nameA, nameB)

    /**
     * O(1) hash-indexed secondary lookup structure for merging large multi-provider match slates
     * in O(n) total time instead of O(n^2) linear scans.
     */
    internal class MatchMergeIndex {
        private val pairIndex = HashMap<String, String>()
        private val swappedPairIndex = HashMap<String, String>()
        private val slotHomeIndex = HashMap<String, String>()
        private val slotAwayIndex = HashMap<String, String>()

        fun lookupPair(canonicalHome: String, canonicalAway: String): String? =
            pairIndex["${canonicalHome}__${canonicalAway}"]

        fun lookupSwappedPair(canonicalHome: String, canonicalAway: String): String? =
            swappedPairIndex["${canonicalHome}__${canonicalAway}"]

        fun lookupSlotHome(tournamentId: String, kickoffTimeFormatted: String, canonicalHome: String): String? =
            slotHomeIndex["$tournamentId|$kickoffTimeFormatted|H|$canonicalHome"]

        fun lookupSlotAway(tournamentId: String, kickoffTimeFormatted: String, canonicalAway: String): String? =
            slotAwayIndex["$tournamentId|$kickoffTimeFormatted|A|$canonicalAway"]

        fun register(
            mergeKey: String,
            canonicalHome: String,
            canonicalAway: String,
            tournamentId: String,
            kickoffTimeFormatted: String
        ) {
            if (canonicalHome.isNotBlank() && canonicalAway.isNotBlank()) {
                pairIndex.putIfAbsent("${canonicalHome}__${canonicalAway}", mergeKey)
                swappedPairIndex.putIfAbsent("${canonicalAway}__${canonicalHome}", mergeKey)
            }
            if (tournamentId.isNotBlank() &&
                kickoffTimeFormatted.isNotBlank() &&
                !kickoffTimeFormatted.equals("TBD", ignoreCase = true)
            ) {
                if (canonicalHome.isNotBlank()) {
                    slotHomeIndex.putIfAbsent("$tournamentId|$kickoffTimeFormatted|H|$canonicalHome", mergeKey)
                }
                if (canonicalAway.isNotBlank()) {
                    slotAwayIndex.putIfAbsent("$tournamentId|$kickoffTimeFormatted|A|$canonicalAway", mergeKey)
                }
            }
        }
    }

    internal fun findOrBuildMergeKey(
        mergedMap: Map<String, FootballMatch>,
        homeName: String,
        awayName: String,
        tournamentId: String = "",
        kickoffTimeFormatted: String = "",
        mergeIndex: MatchMergeIndex? = null
    ): String {
        val h = normalizeTeamNameForMerge(homeName).ifBlank { homeName.lowercase(Locale.ROOT).trim() }
        val a = normalizeTeamNameForMerge(awayName).ifBlank { awayName.lowercase(Locale.ROOT).trim() }
        val exactKey = "${h}__${a}"
        if (mergedMap.containsKey(exactKey)) {
            mergeIndex?.register(exactKey, h, a, tournamentId, kickoffTimeFormatted)
            return exactKey
        }

        if (mergeIndex != null) {
            val indexedPairKey = mergeIndex.lookupPair(h, a)
            if (indexedPairKey != null && mergedMap.containsKey(indexedPairKey)) {
                return indexedPairKey
            }
            val hasValidSlot = tournamentId.isNotBlank() &&
                kickoffTimeFormatted.isNotBlank() &&
                !kickoffTimeFormatted.equals("TBD", ignoreCase = true)
            if (hasValidSlot) {
                val homeSlotKey = mergeIndex.lookupSlotHome(tournamentId, kickoffTimeFormatted, h)
                if (homeSlotKey != null) {
                    val existing = mergedMap[homeSlotKey]
                    if (existing != null &&
                        existing.tournamentId == tournamentId &&
                        existing.kickoffTimeFormatted == kickoffTimeFormatted &&
                        areSameClubNames(existing.homeTeamName, homeName) &&
                        !Companion.areConflictingClubs(existing.awayTeamName, awayName)
                    ) {
                        mergeIndex.register(homeSlotKey, h, a, tournamentId, kickoffTimeFormatted)
                        return homeSlotKey
                    }
                }
                val awaySlotKey = mergeIndex.lookupSlotAway(tournamentId, kickoffTimeFormatted, a)
                if (awaySlotKey != null) {
                    val existing = mergedMap[awaySlotKey]
                    if (existing != null &&
                        existing.tournamentId == tournamentId &&
                        existing.kickoffTimeFormatted == kickoffTimeFormatted &&
                        areSameClubNames(existing.awayTeamName, awayName) &&
                        !Companion.areConflictingClubs(existing.homeTeamName, homeName)
                    ) {
                        mergeIndex.register(awaySlotKey, h, a, tournamentId, kickoffTimeFormatted)
                        return awaySlotKey
                    }
                }
                val swappedKey = mergeIndex.lookupSwappedPair(h, a)
                if (swappedKey != null) {
                    val existing = mergedMap[swappedKey]
                    if (existing != null &&
                        existing.tournamentId == tournamentId &&
                        existing.kickoffTimeFormatted == kickoffTimeFormatted
                    ) {
                        return swappedKey
                    }
                }
            }
            mergeIndex.register(exactKey, h, a, tournamentId, kickoffTimeFormatted)
            return exactKey
        }

        for ((existingKey, existingMatch) in mergedMap) {
            if (areSameClubNames(existingMatch.homeTeamName, homeName) &&
                areSameClubNames(existingMatch.awayTeamName, awayName)
            ) {
                return existingKey
            }
        }
        if (tournamentId.isNotBlank() &&
            kickoffTimeFormatted.isNotBlank() &&
            !kickoffTimeFormatted.equals("TBD", ignoreCase = true)
        ) {
            for ((existingKey, existingMatch) in mergedMap) {
                if (existingMatch.tournamentId == tournamentId &&
                    existingMatch.kickoffTimeFormatted == kickoffTimeFormatted &&
                    ((areSameClubNames(existingMatch.homeTeamName, homeName) &&
                        !Companion.areConflictingClubs(existingMatch.awayTeamName, awayName)) ||
                        (areSameClubNames(existingMatch.awayTeamName, awayName) &&
                            !Companion.areConflictingClubs(existingMatch.homeTeamName, homeName)))
                ) {
                    return existingKey
                }
            }
        }
        return exactKey
    }

    /**
     * Resolves common club aliases & abbreviations so TV broadcast entries (`eventstv.php`, ESPN, etc.)
     * reliably link to the corresponding fixture even when one source uses "Man City" and the other uses "Manchester City",
     * or "PSG" vs "Paris Saint-Germain", "Inter" vs "Internazionale", "Raja" vs "Raja Casablanca".
     */
    internal fun canonicalizeClubForTvMatch(rawName: String): Set<String> {
        val norm = normalizeTeamNameForMerge(rawName)
        if (norm.isBlank()) return emptySet()
        val spaced = norm.replace("_", " ")
        val aliases = mutableSetOf(norm, spaced)
        when {
            spaced.contains("manchester city") || spaced == "man city" || spaced == "mancity" -> {
                aliases.addAll(listOf("manchester city", "man city"))
            }
            spaced.contains("manchester united") || spaced == "man utd" || spaced == "man united" -> {
                aliases.addAll(listOf("manchester united", "man utd", "man united"))
            }
            spaced.contains("paris saint") || spaced == "psg" || spaced == "paris sg" -> {
                aliases.addAll(listOf("paris saint germain", "paris sg", "psg"))
            }
            norm == "inter_milan" || spaced == "inter milan" -> {
                aliases.addAll(listOf("internazionale", "inter milan", "inter"))
            }
            spaced.contains("feyenoord") -> {
                aliases.addAll(listOf("feyenoord", "feyenoord rotterdam"))
            }
            spaced.contains("atletico madrid") || spaced == "atletico" || spaced == "atl madrid" -> {
                aliases.addAll(listOf("atletico madrid", "atletico"))
            }
            spaced.contains("athletic bilbao") || spaced == "athletic" -> {
                aliases.addAll(listOf("athletic bilbao", "athletic club", "athletic"))
            }
            spaced.contains("tottenham") || spaced == "spurs" -> {
                aliases.addAll(listOf("tottenham hotspur", "tottenham", "spurs"))
            }
            spaced.contains("bayern") -> {
                aliases.addAll(listOf("bayern munich", "bayern munchen", "bayern"))
            }
            spaced.contains("dortmund") || spaced == "bvb" -> {
                aliases.addAll(listOf("borussia dortmund", "dortmund"))
            }
            spaced.contains("leverkusen") -> {
                aliases.addAll(listOf("bayer leverkusen", "leverkusen"))
            }
            spaced.contains("monchengladbach") || spaced.contains("gladbach") -> {
                aliases.addAll(listOf("borussia monchengladbach", "monchengladbach", "gladbach"))
            }
            spaced.contains("barcelona") || spaced == "barca" -> {
                aliases.addAll(listOf("barcelona", "barca"))
            }
            spaced.contains("real madrid") -> {
                aliases.add("real madrid")
            }
            spaced.contains("lille") -> {
                aliases.addAll(listOf("lille", "losc lille", "losc"))
            }
            spaced.contains("bodo") -> {
                aliases.addAll(listOf("bodo glimt", "bodo"))
            }
            spaced.contains("raja") -> {
                aliases.addAll(listOf("raja", "raja casablanca", "raja athletic"))
            }
            spaced.contains("wydad") -> {
                aliases.addAll(listOf("wydad", "wydad casablanca"))
            }
            spaced.contains("far rabat") || spaced == "far" -> {
                aliases.addAll(listOf("far rabat", "as far", "far"))
            }
            spaced.contains("berkane") -> {
                aliases.addAll(listOf("berkane", "rs berkane", "renaissance berkane"))
            }
            norm == "al_ahly_egypt" -> {
                aliases.addAll(listOf("al ahly", "ahly", "ahly cairo"))
            }
            norm == "al_ahli_ksa" -> {
                aliases.addAll(listOf("al ahli", "al ahli jeddah", "al ahli saudi"))
            }
        }
        return aliases
    }

    internal fun doesTvEntryMatchFixtureTeams(
        entry: SportsDbTvBroadcastEntry,
        homeTeamName: String,
        awayTeamName: String
    ): Boolean {
        val rawTitle = entry.eventTitleRaw.ifBlank { entry.eventTitleNormalized }.trim()
        if (rawTitle.isNotBlank()) {
            val splitParts = rawTitle.split(
                Regex("""\s+(?:vs\.?|v\.?|-|–|—)\s+""", RegexOption.IGNORE_CASE),
                limit = 2
            )
            if (splitParts.size == 2) {
                val sideA = splitParts[0].trim()
                val sideB = splitParts[1].trim()
                if ((areSameClubNames(sideA, homeTeamName) && areSameClubNames(sideB, awayTeamName)) ||
                    (areSameClubNames(sideA, awayTeamName) && areSameClubNames(sideB, homeTeamName))
                ) {
                    return true
                }
            }
        }

        val normEvent = entry.eventTitleNormalized.ifBlank { normalizeTeamNameForMerge(rawTitle) }
        if (normEvent.isBlank()) return false
        val homeAliases = canonicalizeClubForTvMatch(homeTeamName)
        val awayAliases = canonicalizeClubForTvMatch(awayTeamName)
        if (homeAliases.isEmpty() || awayAliases.isEmpty()) return false

        val homeMatches = homeAliases.any { alias ->
            alias.isNotBlank() && normEvent.contains(alias)
        }
        val awayMatches = awayAliases.any { alias ->
            alias.isNotBlank() && normEvent.contains(alias)
        }
        return homeMatches && awayMatches
    }

    /**
     * TheSportsDB Team Search & Badge Lookup:
     * `GET https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t={TeamName}`
     * Appends `/tiny` to `strBadge` / `strTeamBadge` URLs for fast mobile rendering.
     */
    private fun searchTeamsFromTheSportsDb(query: String): List<FootballTeam> {
        if (!canAcquireSportsDbPermit()) return emptyList()
        return try {
            val url = "$THESPORTSDB_BASE_URL/searchteams.php".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("t", query)
                ?.build() ?: return emptyList()

            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val teams = root.optJSONArray("teams") ?: return emptyList()
                val results = mutableListOf<FootballTeam>()
                for (i in 0 until teams.length()) {
                    val t = teams.optJSONObject(i) ?: continue
                    val sport = t.optString("strSport", "Soccer")
                    if (!sport.equals("Soccer", ignoreCase = true)) continue
                    val id = t.optString("idTeam", "")
                    val name = t.optString("strTeam", "").trim()
                    if (name.isBlank()) continue
                    val shortName = t.optString("strTeamShort", name.take(3).uppercase())
                    val rawBadge = t.optString("strBadge", t.optString("strTeamBadge", ""))
                    val tinyBadge = toTinySportsDbBadgeUrl(rawBadge)
                    val country = t.optString("strCountry", "Global")
                    val league = t.optString("strLeague", "Football")
                    results.add(
                        FootballTeam(
                            teamId = "tsdb_${id.ifBlank { name.lowercase(Locale.ROOT) }}",
                            name = name,
                            shortName = shortName.ifBlank { name.take(3).uppercase() },
                            badgeUrl = tinyBadge,
                            country = country,
                            primaryLeague = league
                        )
                    )
                }
                results
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchTeamsFromSportApiAi(query: String): List<FootballTeam> {
        if (!isSportApiKeyConfigured()) return emptyList()
        if (sportApiDailyCounter.get() >= SPORTAPI_MAX_REQ_PER_DAY) return emptyList()
        return try {
            val url = "$SPORTAPI_BASE_URL/v1/football/teams/search".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("X-Api-Key", resolveSportApiKey())
                .header("Accept", "application/json")
                .build()

            sportApiDailyCounter.incrementAndGet()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val arr = root.optJSONArray("data")
                    ?: root.optJSONArray("teams")
                    ?: root.optJSONArray("results")
                    ?: return emptyList()
                val results = mutableListOf<FootballTeam>()
                for (i in 0 until minOf(arr.length(), 20)) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id", item.optString("team_id", ""))
                    val name = item.optString("name", item.optString("short_name", "")).trim()
                    if (name.isBlank()) continue
                    val shortName = item.optString("short_code", item.optString("code", name.take(3).uppercase()))
                    val logo = item.optString("logo", item.optString("badge", item.optString("image_path", "")))
                    val country = item.optString("country", "Global")
                    val league = item.optString("league", "$country Football")
                    results.add(
                        FootballTeam(
                            teamId = "sportapi_${id.ifBlank { name.lowercase(Locale.ROOT) }}",
                            name = name,
                            shortName = shortName,
                            badgeUrl = logo,
                            country = country,
                            primaryLeague = league
                        )
                    )
                }
                results
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchTeamsFromApiFootball(query: String): List<FootballTeam> {
        if (!isApiFootballKeyConfigured()) return emptyList()
        return try {
            val url = "https://v3.football.api-sports.io/teams".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search", query)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("x-apisports-key", resolveApiFootballKey())
                .build()

            httpClient.newCall(request).execute().use { response ->
                val remainingStr = response.header("x-ratelimit-requests-remaining")
                updateApiFootballRemainingQuota(remainingStr)
                sourceMonitor.recordRuntimeResponse(
                    provider = KickoffProviderId.API_FOOTBALL,
                    httpCode = response.code,
                    remainingQuota = remainingStr?.trim()?.toIntOrNull()
                )
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val arr = root.optJSONArray("response") ?: return emptyList()
                val list = mutableListOf<FootballTeam>()
                for (i in 0 until minOf(arr.length(), 20)) {
                    val item = arr.optJSONObject(i) ?: continue
                    val teamObj = item.optJSONObject("team") ?: continue
                    val id = teamObj.optInt("id", 0).toString()
                    val name = teamObj.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val code = teamObj.optString("code", name.take(3).uppercase())
                    val country = teamObj.optString("country", "International")
                    val logo = teamObj.optString("logo", "")
                    list.add(
                        FootballTeam(
                            teamId = "apif_$id",
                            name = name,
                            shortName = code,
                            badgeUrl = logo,
                            country = country,
                            primaryLeague = "$country Football"
                        )
                    )
                }
                list
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchTeamsFromEspn(query: String): List<FootballTeam> {
        return try {
            val url = "https://site.web.api.espn.com/apis/common/v3/search".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("query", query)
                ?.addQueryParameter("limit", "20")
                ?.addQueryParameter("type", "team")
                ?.addQueryParameter("sport", "soccer")
                ?.build() ?: return emptyList()

            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val items = root.optJSONArray("items") ?: return emptyList()
                val results = mutableListOf<FootballTeam>()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val id = item.optString("id", "")
                    val displayName = item.optString("displayName", "").trim()
                    if (displayName.isBlank()) continue
                    val shortName = item.optString("abbreviation", displayName.take(3).uppercase())
                    val logos = item.optJSONArray("logos")
                    val logoUrl = if (logos != null && logos.length() > 0) {
                        logos.optJSONObject(0)?.optString("href", "") ?: ""
                    } else ""
                    val league = item.optString("league", "Football")
                    results.add(
                        FootballTeam(
                            teamId = "espn_${id.ifBlank { displayName.lowercase(Locale.ROOT) }}",
                            name = displayName,
                            shortName = shortName,
                            badgeUrl = logoUrl,
                            country = "Global",
                            primaryLeague = league
                        )
                    )
                }
                results
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Dual-API Hybrid Pipeline (`fetchMatchesForDay`):
     *
     * 1. **Fetch & Merge Fixtures + Live Scores in Parallel (`coroutineScope` + `async` + `runCatching` = `Promise.allSettled`)**:
     *    - Fetches the selected date's matches from **TheSportsDB v1 (`123`)** (`eventsday.php?d={YYYY-MM-DD}&s=Soccer` +
     *      specific league events including Moroccan Botola Pro `4520`), **TheSportsDB TV Broadcast Listings**
     *      (`eventstv.php?d={YYYY-MM-DD}&s=Soccer`), AND **SportAPI.ai** (`https://sportapi.ai/api`) in parallel.
     *    - Normalizes team names (strips accents, "FC", "AC", "CA", "Club") to match records between SportAPI.ai and TheSportsDB.
     *    - Uses **SportAPI.ai** as the primary source of truth for real-time scores, minute clock, and live status (`1H`, `HT`, `2H`, `FT`),
     *      and **TheSportsDB** for high-res `/tiny` team badges (`strHomeTeamBadge/tiny`, `strAwayTeamBadge/tiny`) and league schedules.
     *
     * 2. **TV Channel Provider Resolution (TheSportsDB `eventstv.php` + Smart MENA Fallback Map)**:
     *    - Cross-references each match `idEvent` (and normalized team pair) with `eventstv.php?d={YYYY-MM-DD}&s=Soccer` (`tvevents` -> `strChannel`).
     *    - Filters and prioritizes MENA & regional broadcasters first (`beIN Sports`, `Arryadia`, `SNRT`, `Tamazight`, `SSC`, `AD Sports`, `Alkass`).
     *    - Applies the **Smart MENA Fallback Map** if `eventstv.php` returns no MENA channel for a match.
     */
    private fun resolveEffectiveUserTimeZone(nowMs: Long = System.currentTimeMillis()): TimeZone {
        val zone = getSelectedCountryZone()
        val seasonMode = getSelectedSeasonTimeMode()
        val manualOffsetMinutes = getManualTimeOffsetMinutes()
        val effectiveOffsetMs = if (seasonMode == SeasonTimeMode.AUTO) {
            KickoffTimeEngine.resolveOffsetMillis(zone.timeZoneId, nowMs, manualOffsetMinutes)
        } else {
            (zone.getEffectiveOffsetMinutes(seasonMode, nowMs) + manualOffsetMinutes) * 60_000
        }
        return KickoffTimeEngine.buildFixedOffsetTimeZone(effectiveOffsetMs, zone.timeZoneId)
    }

    suspend fun fetchMatchesForDay(
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> {
        val zone = getSelectedCountryZone()
        val seasonMode = getSelectedSeasonTimeMode()
        val manualOffsetMinutes = if (seasonMode == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else 0
        val flightKey = "${dayTab.name}_${zone.countryCode}_${manualOffsetMinutes}_${forceLiveRefresh}"
        val newDeferred = CompletableDeferred<List<FootballMatch>>()
        val existingDeferred = inFlightDayFetches.putIfAbsent(flightKey, newDeferred)
        if (existingDeferred != null) {
            return existingDeferred.await()
        }
        return try {
            val result = fetchMatchesForDayInternal(
                dayTab = dayTab,
                forceLiveRefresh = forceLiveRefresh
            )
            newDeferred.complete(result)
            result
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightDayFetches.remove(flightKey, newDeferred)
        }
    }

    private suspend fun fetchMatchesForDayInternal(
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean
    ): List<FootballMatch> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val effectiveTz = resolveEffectiveUserTimeZone(nowMs)
        val calendar = Calendar.getInstance(effectiveTz)
        calendar.add(Calendar.DAY_OF_YEAR, dayTab.dayOffset)
        val targetDate = calendar.time

        val espnDateStr = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(targetDate)

        val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(targetDate)

        val zone = getSelectedCountryZone()
        val seasonMode = getSelectedSeasonTimeMode()
        val manualOffset = if (seasonMode == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else 0
        val use24Hour = getKickoffUiPreferences().use24HourFormat
        val cacheKey = "${isoDateStr}_${zone.countryCode}_${seasonMode.name}_${manualOffset}_${use24Hour}"
        val utcSnapshotDateKey = "utc_${KickoffTimeEngine.formatUtcIsoDate(targetDate.time)}"
        val cacheTtlMs = if (dayTab == MatchDayTab.TODAY) 60_000L else 10L * 60_000L
        val cachedEntry = dayMatchesTtlCache[cacheKey]
        if (!forceLiveRefresh && cachedEntry != null && (nowMs - cachedEntry.first) < cacheTtlMs && cachedEntry.second.isNotEmpty()) {
            return@withContext cachedEntry.second.map { match ->
                match.copy(dataFreshness = DataFreshness.CACHED)
            }
        }

        // Va2 Static-First Fast Path: hydrate ETag-cached 8-day GitHub Pages schedule window
        KickoffStaticIndexManager.ensureLoaded(appContext, IptvRepository.syncOkHttpClient)
        val staticMatches = KickoffStaticIndexManager.getMatchesForIsoDate(
            isoDate = isoDateStr,
            dayTab = dayTab,
            zone = zone,
            manualOffsetMinutes = manualOffset,
            nowMs = nowMs
        )

        // For non-TODAY days when not force-refreshing, inspect static snapshot tournament coverage:
        // - If all configured tournaments are covered, return fresh static schedule immediately with ZERO upstream API calls.
        // - If some tournaments are uncovered (e.g., MENA/CAF missing when snapshot only has Football-Data Europe Top 5),
        //   keep staticMatches as the base and run targeted Tier 2/fallback fetches ONLY for the uncovered tournaments.
        if (dayTab != MatchDayTab.TODAY &&
            !forceLiveRefresh &&
            staticMatches.isNotEmpty() &&
            staticMatches.none { it.dataFreshness == DataFreshness.STALE }
        ) {
            val allConfiguredTournamentIds = ALL_TOURNAMENTS.map { it.tournamentId }.toSet()
            val uncoveredTournamentIds = KickoffStaticIndexManager.getUncoveredTournamentIds(allConfiguredTournamentIds)
            val supplementedMatches = if (uncoveredTournamentIds.isEmpty()) {
                emptyList()
            } else {
                supervisorScope {
                    val uncoveredTournaments = ALL_TOURNAMENTS.filter { it.tournamentId in uncoveredTournamentIds }
                    val espnUncovered = if (sourceMonitor.isProviderAllowed(KickoffProviderId.ESPN_SOCCER, nowMs)) {
                        uncoveredTournaments
                            .filter { it.espnSlug.isNotBlank() }
                            .map { tournament ->
                                async {
                                    runCatching { fetchEspnLeagueScoreboard(tournament, espnDateStr, isoDateStr, dayTab) }
                                        .getOrDefault(emptyList())
                                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.ESPN_SOCCER.id }) }
                                }
                            }
                            .awaitAll()
                            .flatten()
                    } else {
                        emptyList()
                    }
                    val coveredByEspn = espnUncovered.map { it.tournamentId }.toSet()
                    val stillUncovered = uncoveredTournaments.filter {
                        it.tournamentId !in coveredByEspn && it.sportsDbLeagueId.isNotBlank()
                    }
                    val tsdbUncovered = if (stillUncovered.isNotEmpty() &&
                        sourceMonitor.isProviderAllowed(KickoffProviderId.THESPORTSDB, nowMs)
                    ) {
                        stillUncovered
                            .map { tournament ->
                                async {
                                    runCatching { fetchTheSportsDbLeagueEvents(isoDateStr, tournament.sportsDbLeagueId, dayTab) }
                                        .getOrDefault(emptyList())
                                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.THESPORTSDB.id }) }
                                }
                            }
                            .awaitAll()
                            .flatten()
                    } else {
                        emptyList()
                    }
                    espnUncovered + tsdbUncovered
                }
            }

            val nonTodayMergedMap = LinkedHashMap<String, FootballMatch>()
            val nonTodayMergeIndex = MatchMergeIndex()
            for (staticMatch in staticMatches) {
                val key = findOrBuildMergeKey(
                    nonTodayMergedMap,
                    staticMatch.homeTeamName,
                    staticMatch.awayTeamName,
                    staticMatch.tournamentId,
                    staticMatch.kickoffTimeFormatted,
                    nonTodayMergeIndex
                )
                val existing = nonTodayMergedMap[key]
                nonTodayMergedMap[key] = if (existing == null) {
                    staticMatch
                } else {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = staticMatch)
                }
            }
            for (extraMatch in supplementedMatches) {
                val key = findOrBuildMergeKey(
                    nonTodayMergedMap,
                    extraMatch.homeTeamName,
                    extraMatch.awayTeamName,
                    extraMatch.tournamentId,
                    extraMatch.kickoffTimeFormatted,
                    nonTodayMergeIndex
                )
                val existing = nonTodayMergedMap[key]
                nonTodayMergedMap[key] = if (existing == null) {
                    extraMatch
                } else {
                    val preferExtra = shouldPreferCandidateLiveState(existing = existing, candidate = extraMatch)
                    if (preferExtra) {
                        mergeMatchRecords(primaryLive = extraMatch, badgeAndTvSource = existing)
                    } else {
                        mergeMatchRecords(primaryLive = existing, badgeAndTvSource = extraMatch)
                    }
                }
            }

            val filteredStatic = nonTodayMergedMap.values
                .filter { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS }
                .map { match -> synchronizeElapsedMatchClock(match, dayTab) }
            if (filteredStatic.isNotEmpty()) {
                val liveStreamsSnapshot = loadActivePlaylistLiveStreamsSnapshot()
                val resolvedStatic = resolveDayMatchesTvChannelsWithMenaPriority(
                    matches = filteredStatic,
                    tvBroadcasts = emptyList(),
                    zone = zone,
                    seasonTimeMode = seasonMode,
                    manualOffsetMinutes = if (seasonMode == SeasonTimeMode.AUTO) manualOffset else null,
                    playlistLiveStreamsSnapshot = liveStreamsSnapshot
                ).map { match ->
                    if (match.tournamentId in uncoveredTournamentIds) {
                        match
                    } else {
                        match.copy(dataFreshness = DataFreshness.CACHED)
                    }
                }
                val isDegradedStaticRun = uncoveredTournamentIds.isNotEmpty() && supplementedMatches.isEmpty()
                dayMatchesTtlCache[cacheKey] = nowMs to resolvedStatic
                persistDaySnapshot(utcSnapshotDateKey, resolvedStatic, nowMs, isDegradedRun = isDegradedStaticRun)
                return@withContext resolvedStatic
            }
        }

        // Va3 Edge-First Live Overlay (TODAY): when Cloudflare Worker Edge URL is configured,
        // overlay /v1/live directly onto the static/cached slate to eliminate redundant direct fan-out.
        if (dayTab == MatchDayTab.TODAY && KickoffEdgeClient.isConfigured()) {
            val edgeLiveMatches = KickoffEdgeClient.fetchLiveDelta(
                okHttpClient = IptvRepository.syncOkHttpClient,
                zone = zone,
                manualOffsetMinutes = manualOffset
            )
            if (edgeLiveMatches != null) {
                val baseSlate = if (staticMatches.isNotEmpty()) {
                    staticMatches
                } else {
                    cachedEntry?.second.orEmpty()
                }
                if (baseSlate.isNotEmpty() || edgeLiveMatches.isNotEmpty()) {
                    val edgeMergedMap = LinkedHashMap<String, FootballMatch>()
                    val edgeMergeIndex = MatchMergeIndex()
                    for (baseMatch in baseSlate) {
                        val key = findOrBuildMergeKey(
                            edgeMergedMap,
                            baseMatch.homeTeamName,
                            baseMatch.awayTeamName,
                            baseMatch.tournamentId,
                            baseMatch.kickoffTimeFormatted,
                            edgeMergeIndex
                        )
                        edgeMergedMap[key] = baseMatch
                    }
                    for (liveMatch in edgeLiveMatches) {
                        val key = findOrBuildMergeKey(
                            edgeMergedMap,
                            liveMatch.homeTeamName,
                            liveMatch.awayTeamName,
                            liveMatch.tournamentId,
                            liveMatch.kickoffTimeFormatted,
                            edgeMergeIndex
                        )
                        val existing = edgeMergedMap[key]
                        edgeMergedMap[key] = if (existing == null) {
                            liveMatch
                        } else {
                            val preferLive = shouldPreferCandidateLiveState(
                                existing = existing,
                                candidate = liveMatch
                            )
                            if (preferLive) {
                                mergeMatchRecords(primaryLive = liveMatch, badgeAndTvSource = existing)
                                    .copy(
                                        sourceProvider = liveMatch.sourceProvider,
                                        fetchedAtEpochMs = liveMatch.fetchedAtEpochMs,
                                        dataFreshness = DataFreshness.LIVE
                                    )
                            } else {
                                mergeMatchRecords(primaryLive = existing, badgeAndTvSource = liveMatch)
                            }
                        }
                    }

                    // Targeted ESPN reconciliation: if any TODAY match is still UPCOMING >15m past kickoff
                    // or stuck LIVE >210m (without ET/PEN), fetch only the affected leagues from ESPN.
                    val reconcileTournamentIds = findTournamentsNeedingReconciliation(
                        matches = edgeMergedMap.values.toList(),
                        nowMs = nowMs
                    )
                    if (reconcileTournamentIds.isNotEmpty() &&
                        sourceMonitor.isProviderAllowed(KickoffProviderId.ESPN_SOCCER, nowMs)
                    ) {
                        val reconcileTargets = ALL_TOURNAMENTS.filter {
                            it.tournamentId in reconcileTournamentIds && it.espnSlug.isNotBlank()
                        }
                        if (reconcileTargets.isNotEmpty()) {
                            val reconciledEspnMatches = supervisorScope {
                                reconcileTargets.map { tournament ->
                                    async {
                                        runCatching {
                                            fetchEspnLeagueScoreboard(tournament, espnDateStr, isoDateStr, dayTab)
                                        }.getOrDefault(emptyList())
                                            .map {
                                                it.copy(
                                                    sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.ESPN_SOCCER.id }
                                                )
                                            }
                                    }
                                }.awaitAll().flatten()
                            }
                            for (espnMatch in reconciledEspnMatches) {
                                val key = findOrBuildMergeKey(
                                    edgeMergedMap,
                                    espnMatch.homeTeamName,
                                    espnMatch.awayTeamName,
                                    espnMatch.tournamentId,
                                    espnMatch.kickoffTimeFormatted,
                                    edgeMergeIndex
                                )
                                val existing = edgeMergedMap[key]
                                edgeMergedMap[key] = if (existing == null) {
                                    espnMatch
                                } else {
                                    val preferEspn = shouldPreferCandidateLiveState(
                                        existing = existing,
                                        candidate = espnMatch
                                    ) || (existing.status != MatchStatus.FINISHED &&
                                        (espnMatch.status == MatchStatus.POSTPONED ||
                                            espnMatch.status == MatchStatus.CANCELLED))
                                    if (preferEspn) {
                                        mergeMatchRecords(primaryLive = espnMatch, badgeAndTvSource = existing)
                                            .copy(
                                                sourceProvider = espnMatch.sourceProvider.ifBlank { KickoffProviderId.ESPN_SOCCER.id },
                                                fetchedAtEpochMs = espnMatch.fetchedAtEpochMs.takeIf { it > 0L } ?: nowMs,
                                                dataFreshness = DataFreshness.LIVE
                                            )
                                    } else {
                                        mergeMatchRecords(primaryLive = existing, badgeAndTvSource = espnMatch)
                                    }
                                }
                            }
                        }
                    }

                    val syncedEdgeMatches = edgeMergedMap.values
                        .filter { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS }
                        .map { match -> synchronizeElapsedMatchClock(match, dayTab) }
                    if (syncedEdgeMatches.isNotEmpty()) {
                        val liveStreamsSnapshot = loadActivePlaylistLiveStreamsSnapshot()
                        val resolvedEdge = resolveDayMatchesTvChannelsWithMenaPriority(
                            matches = syncedEdgeMatches,
                            tvBroadcasts = emptyList(),
                            zone = zone,
                            seasonTimeMode = seasonMode,
                            manualOffsetMinutes = if (seasonMode == SeasonTimeMode.AUTO) manualOffset else null,
                            playlistLiveStreamsSnapshot = liveStreamsSnapshot
                        )
                        val edgeCompletedMs = System.currentTimeMillis()
                        val isDegradedEdgeRun = staticMatches.isEmpty() && resolvedEdge.size < 3
                        dayMatchesTtlCache[cacheKey] = edgeCompletedMs to resolvedEdge
                        persistDaySnapshot(utcSnapshotDateKey, resolvedEdge, edgeCompletedMs, isDegradedRun = isDegradedEdgeRun)
                        return@withContext resolvedEdge
                    }
                }
            }
        }

        // =========================================================================
        // TIER 1 (Primary — at most 3 calls, gated by Circuit Breaker & API key):
        //   1. Football-Data.org v4 (European Top-5 & UCL)
        //   2. API-Football v3 (single date call — global + MENA/CAF)
        //   3. TheSportsDB eventstv.php (TV broadcast listings)
        // =========================================================================
        val (footballDataMatches, apiFootballMatches, tier1TvBroadcasts) = supervisorScope {
            val footballDataDeferred = async {
                if (resolveFootballDataKey().isNotBlank() &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.FOOTBALL_DATA_ORG, nowMs)
                ) {
                    runCatching { fetchFootballDataOrgDayMatches(isoDateStr, dayTab, forceLiveRefresh) }
                        .getOrDefault(emptyList())
                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.FOOTBALL_DATA_ORG.id }) }
                } else {
                    emptyList()
                }
            }
            val apiFootballDeferred = async {
                if (resolveApiFootballKey().isNotBlank() &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.API_FOOTBALL, nowMs)
                ) {
                    runCatching { fetchApiFootballDayMatches(isoDateStr, dayTab, forceLiveRefresh = false) }
                        .getOrDefault(emptyList())
                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.API_FOOTBALL.id }) }
                } else {
                    emptyList()
                }
            }
            val sportsDbTvDeferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.THESPORTSDB, nowMs)) {
                    runCatching { fetchTheSportsDbTvListings(isoDateStr) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            Triple(
                footballDataDeferred.await(),
                apiFootballDeferred.await(),
                sportsDbTvDeferred.await()
            )
        }

        val tier1CoveredTournaments = buildSet {
            footballDataMatches.forEach { add(it.tournamentId) }
            apiFootballMatches.forEach { add(it.tournamentId) }
        }

        // =========================================================================
        // TIER 2 (Targeted Secondary — ONLY uncovered leagues or Today live authority):
        //   1. SportAPI.ai (only if key configured, allowed, and TODAY)
        //   2. ESPN Soccer (only tournaments not already covered by Tier 1)
        // =========================================================================
        val (sportApiMatches, espnMatches) = supervisorScope {
            val sportApiDeferred = async {
                if (dayTab == MatchDayTab.TODAY &&
                    resolveSportApiKey().isNotBlank() &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.SPORT_API_AI, nowMs)
                ) {
                    runCatching { fetchSportApiAiDayMatches(isoDateStr, dayTab, forceLiveRefresh) }
                        .getOrDefault(emptyList())
                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.SPORT_API_AI.id }) }
                } else {
                    emptyList()
                }
            }
            val espnJobs = if (sourceMonitor.isProviderAllowed(KickoffProviderId.ESPN_SOCCER, nowMs)) {
                ALL_TOURNAMENTS
                    .filter { it.espnSlug.isNotBlank() && it.tournamentId !in tier1CoveredTournaments }
                    .map { tournament ->
                        async {
                            runCatching { fetchEspnLeagueScoreboard(tournament, espnDateStr, isoDateStr, dayTab) }
                                .getOrDefault(emptyList())
                                .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.ESPN_SOCCER.id }) }
                        }
                    }
            } else {
                emptyList()
            }
            sportApiDeferred.await() to espnJobs.awaitAll().flatten()
        }

        // =========================================================================
        // TIER 3 (Fallback — ONLY when Tier 1 + Tier 2 returned zero fixtures or zero TV entries):
        //   1. TheSportsDB all-soccer / per-league fallback & 365Scores (when zero fixtures)
        //   2. Sofascore TV listings (when zero TV entries)
        // =========================================================================
        val hasFixturesFromPrimaryAndSecondary =
            footballDataMatches.isNotEmpty() ||
                apiFootballMatches.isNotEmpty() ||
                sportApiMatches.isNotEmpty() ||
                espnMatches.isNotEmpty()
        val hasTvFromPrimary = tier1TvBroadcasts.isNotEmpty()

        val (sportsDbMatches, scores365Matches, sofascoreTvBroadcasts) = supervisorScope {
            val sportsDbFallbackDeferred = async {
                if (!hasFixturesFromPrimaryAndSecondary &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.THESPORTSDB, nowMs)
                ) {
                    val allSoccer = runCatching { fetchTheSportsDbDayMatches(isoDateStr, dayTab, forceLiveRefresh) }
                        .getOrDefault(emptyList())
                    val leagueFallback = if (allSoccer.isEmpty()) {
                        ALL_TOURNAMENTS
                            .filter { it.sportsDbLeagueId.isNotBlank() }
                            .map { tournament ->
                                async {
                                    runCatching { fetchTheSportsDbLeagueEvents(isoDateStr, tournament.sportsDbLeagueId, dayTab) }
                                        .getOrDefault(emptyList())
                                }
                            }
                            .awaitAll()
                            .flatten()
                    } else {
                        emptyList()
                    }
                    (allSoccer + leagueFallback).map {
                        it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.THESPORTSDB.id })
                    }
                } else {
                    emptyList()
                }
            }
            val scores365FallbackDeferred = async {
                if (!hasFixturesFromPrimaryAndSecondary &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.SCORES_365, nowMs)
                ) {
                    runCatching { fetch365ScoresDayMatches(dayTab, isoDateStr) }
                        .getOrDefault(emptyList())
                        .map { it.copy(sourceProvider = it.sourceProvider.ifBlank { KickoffProviderId.SCORES_365.id }) }
                } else {
                    emptyList()
                }
            }
            val sofascoreTvDeferred = async {
                if (!hasTvFromPrimary &&
                    sourceMonitor.isProviderAllowed(KickoffProviderId.SOFASCORE_LIVE, nowMs)
                ) {
                    runCatching { fetchSofascoreDayTvListings(isoDateStr, zone) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            Triple(
                sportsDbFallbackDeferred.await(),
                scores365FallbackDeferred.await(),
                sofascoreTvDeferred.await()
            )
        }

        val parallelResults = HybridParallelPayload(
            sportApiMatches = sportApiMatches,
            sportsDbMatches = sportsDbMatches,
            tvBroadcasts = sofascoreTvBroadcasts + tier1TvBroadcasts,
            espnMatches = espnMatches,
            apiFootballMatches = apiFootballMatches,
            footballDataMatches = footballDataMatches,
            scores365Matches = scores365Matches
        )

        val mergedMap = LinkedHashMap<String, FootballMatch>()
        val mergeIndex = MatchMergeIndex()

        // Step 0: Seed with Va2 static schedule snapshot first so live overlays enrich/replace scores cleanly
        for (staticMatch in staticMatches) {
            val key = findOrBuildMergeKey(mergedMap, staticMatch.homeTeamName, staticMatch.awayTeamName, staticMatch.tournamentId, staticMatch.kickoffTimeFormatted, mergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = staticMatch
            } else {
                mergedMap[key] = mergeMatchRecords(primaryLive = existing, badgeAndTvSource = staticMatch)
            }
        }

        // Step 1: Seed with TheSportsDB v1 fixtures (authoritative for `/tiny` badges & `idEvent`)
        for (tsdbMatch in parallelResults.sportsDbMatches) {
            val key = findOrBuildMergeKey(mergedMap, tsdbMatch.homeTeamName, tsdbMatch.awayTeamName, tsdbMatch.tournamentId, tsdbMatch.kickoffTimeFormatted, mergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = tsdbMatch
            } else {
                mergedMap[key] = mergeMatchRecords(primaryLive = existing, badgeAndTvSource = tsdbMatch)
            }
        }

        // Step 2: Merge SportAPI.ai fixtures & real-time live scores (guarded via ProviderAuthorityEngine)
        for (sportApiMatch in parallelResults.sportApiMatches) {
            val key = findOrBuildMergeKey(mergedMap, sportApiMatch.homeTeamName, sportApiMatch.awayTeamName, sportApiMatch.tournamentId, sportApiMatch.kickoffTimeFormatted, mergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = sportApiMatch
            } else {
                val preferSportApi = ProviderAuthorityEngine.shouldPreferCandidateLiveState(existing = existing, candidate = sportApiMatch)
                mergedMap[key] = if (preferSportApi) {
                    mergeMatchRecords(primaryLive = sportApiMatch, badgeAndTvSource = existing)
                } else {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = sportApiMatch)
                }
            }
        }

        // Step 3: Supplement with API-Football, Football-Data.org, 365Scores & ESPN real-time scoreboard fixtures
        for (extraMatch in (parallelResults.apiFootballMatches + parallelResults.footballDataMatches + parallelResults.scores365Matches + parallelResults.espnMatches)) {
            val key = findOrBuildMergeKey(mergedMap, extraMatch.homeTeamName, extraMatch.awayTeamName, extraMatch.tournamentId, extraMatch.kickoffTimeFormatted, mergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = extraMatch
            } else {
                val preferExtraLive = shouldPreferCandidateLiveState(existing = existing, candidate = extraMatch)
                mergedMap[key] = if (preferExtraLive) {
                    mergeMatchRecords(primaryLive = extraMatch, badgeAndTvSource = existing)
                } else {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = extraMatch)
                }
            }
        }

        // Step 4: Drop any non-Tier-1 competition matches, synchronize elapsed live minute clocks, and cross-reference TV listings
        val syncedMatches = mergedMap.values
            .filter { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS }
            .map { match ->
                synchronizeElapsedMatchClock(match, dayTab)
            }

        if (syncedMatches.isEmpty()) {
            if (cachedEntry != null && cachedEntry.second.isNotEmpty()) {
                return@withContext cachedEntry.second.map { staleMatch ->
                    staleMatch.copy(dataFreshness = DataFreshness.STALE)
                }
            }
            val offlineRoomSnapshot = loadOfflineDaySnapshot(dayTab, nowMs)
            if (offlineRoomSnapshot.isNotEmpty()) {
                return@withContext offlineRoomSnapshot.map { staleMatch ->
                    staleMatch.copy(dataFreshness = DataFreshness.STALE)
                }
            }
            return@withContext emptyList()
        }

        val liveStreamsSnapshot = loadActivePlaylistLiveStreamsSnapshot()
        val resolvedMatches = resolveDayMatchesTvChannelsWithMenaPriority(
            matches = syncedMatches,
            tvBroadcasts = parallelResults.tvBroadcasts,
            zone = zone,
            seasonTimeMode = getSelectedSeasonTimeMode(),
            manualOffsetMinutes = if (getSelectedSeasonTimeMode() == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else null,
            playlistLiveStreamsSnapshot = liveStreamsSnapshot
        )

        val fetchCompletedMs = System.currentTimeMillis()
        val stampedMatches = resolvedMatches.map { match ->
            val freshness = if (match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME) {
                DataFreshness.LIVE
            } else {
                DataFreshness.RECENT
            }
            match.copy(
                sourceProvider = match.sourceProvider.ifBlank { "kickoff_merged" },
                fetchedAtEpochMs = fetchCompletedMs,
                dataFreshness = freshness
            )
        }
        val anyProviderOpen = KickoffProviderId.entries.any {
            sourceMonitor.getCircuitState(it) == CircuitState.OPEN
        }
        val contributingProviders = stampedMatches
            .map { it.sourceProvider }
            .filter { it.isNotBlank() }
            .distinct()
            .size
        val isDegradedRun = anyProviderOpen || (staticMatches.isEmpty() && contributingProviders <= 1)
        dayMatchesTtlCache[cacheKey] = fetchCompletedMs to stampedMatches
        persistDaySnapshot(utcSnapshotDateKey, stampedMatches, fetchCompletedMs, isDegradedRun = isDegradedRun)
        stampedMatches
    }

    internal fun serializeDayMatchesToJson(matches: List<FootballMatch>): String {
        val arr = JSONArray()
        for (match in matches) {
            val obj = JSONObject()
            obj.put("matchId", match.matchId)
            obj.put("tournamentId", match.tournamentId)
            obj.put("tournamentName", match.tournamentName)
            obj.put("tournamentRegion", match.tournamentRegion)
            obj.put("kickoffEpochMs", match.kickoffEpochMs)
            obj.put("status", match.status.name)
            obj.put("liveMinuteOrBadge", match.liveMinuteOrBadge)
            obj.put("homeTeamId", match.homeTeamId)
            obj.put("homeTeamName", match.homeTeamName)
            obj.put("homeTeamBadge", match.homeTeamBadge)
            if (match.homeScore != null) obj.put("homeScore", match.homeScore) else obj.put("homeScore", JSONObject.NULL)
            obj.put("awayTeamId", match.awayTeamId)
            obj.put("awayTeamName", match.awayTeamName)
            obj.put("awayTeamBadge", match.awayTeamBadge)
            if (match.awayScore != null) obj.put("awayScore", match.awayScore) else obj.put("awayScore", JSONObject.NULL)
            obj.put("stadiumName", match.stadiumName)
            obj.put("cityName", match.cityName)
            obj.put("beinChannel", match.beinChannel)
            obj.put("beinChannelNumberHint", match.beinChannelNumberHint)
            obj.put("menaProviderName", match.menaProviderName)
            obj.put("fallbackMenaChannels", JSONArray(match.fallbackMenaChannels))
            obj.put("sourceTvChannels", JSONArray(match.sourceTvChannels))
            obj.put("stageOrRound", match.stageOrRound)
            obj.put("sportsDbEventId", match.sportsDbEventId)
            obj.put("espnEventId", match.espnEventId)
            obj.put("apiFootballFixtureId", match.apiFootballFixtureId)
            if (match.halfTimeScore != null) obj.put("halfTimeScore", match.halfTimeScore)
            if (match.fullTimeScore != null) obj.put("fullTimeScore", match.fullTimeScore)
            obj.put("homeRedCards", match.homeRedCards)
            obj.put("awayRedCards", match.awayRedCards)
            if (match.goalScorersSummary != null) obj.put("goalScorersSummary", match.goalScorersSummary)
            obj.put("sourceProvider", match.sourceProvider)
            arr.put(obj)
        }
        return arr.toString()
    }

    internal fun deserializeDayMatchesFromJson(
        rawJson: String,
        dayTab: MatchDayTab,
        zone: UserCountryZone,
        manualOffsetMinutes: Int,
        snapshotFetchedAtMs: Long,
        freshness: DataFreshness
    ): List<FootballMatch> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            val moroccoZone = UserZoneRegistry.ALL_COUNTRY_ZONES.firstOrNull { it.countryCode == "MA" } ?: zone
            val result = ArrayList<FootballMatch>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val matchId = obj.optString("matchId", "").trim()
                val tournamentId = obj.optString("tournamentId", "").trim()
                val homeTeamName = obj.optString("homeTeamName", "").trim()
                val awayTeamName = obj.optString("awayTeamName", "").trim()
                if (tournamentId.isEmpty() || homeTeamName.isEmpty() || awayTeamName.isEmpty()) continue

                val kickoffEpochMs = obj.optLong("kickoffEpochMs", 0L)
                val status = runCatching {
                    MatchStatus.valueOf(obj.optString("status", MatchStatus.UPCOMING.name).trim())
                }.getOrDefault(MatchStatus.UPCOMING)

                val localizedKickoffTime = if (kickoffEpochMs > 0L) {
                    formatDynamicKickoffTime(
                        kickoffEpochMs = kickoffEpochMs,
                        zone = zone,
                        manualOffsetMinutes = manualOffsetMinutes
                    )
                } else {
                    "TBD"
                }
                val referenceMoroccoTime = if (kickoffEpochMs > 0L) {
                    formatDynamicKickoffTime(
                        kickoffEpochMs = kickoffEpochMs,
                        zone = moroccoZone,
                        manualOffsetMinutes = 0
                    )
                } else {
                    localizedKickoffTime
                }

                val effectiveOffsetMins = zone.getEffectiveOffsetMinutes(
                    SeasonTimeMode.AUTO,
                    if (kickoffEpochMs > 0L) kickoffEpochMs else snapshotFetchedAtMs
                ) + manualOffsetMinutes
                val sign = if (effectiveOffsetMins >= 0) "+" else "-"
                val absMins = kotlin.math.abs(effectiveOffsetMins)
                val offsetLabel = if (absMins % 60 == 0) {
                    "GMT$sign${absMins / 60}"
                } else {
                    String.format(Locale.US, "GMT%s%d:%02d", sign, absMins / 60, absMins % 60)
                }

                val homeScore = if (obj.has("homeScore") && !obj.isNull("homeScore")) {
                    runCatching { obj.getInt("homeScore") }.getOrNull()
                } else null
                val awayScore = if (obj.has("awayScore") && !obj.isNull("awayScore")) {
                    runCatching { obj.getInt("awayScore") }.getOrNull()
                } else null

                val fallbackMenaChannels = ArrayList<String>()
                val fallbackArr = obj.optJSONArray("fallbackMenaChannels")
                if (fallbackArr != null) {
                    for (j in 0 until fallbackArr.length()) {
                        val item = fallbackArr.optString(j, "").trim()
                        if (item.isNotEmpty()) fallbackMenaChannels.add(item)
                    }
                }
                val sourceTvChannels = ArrayList<String>()
                val tvArr = obj.optJSONArray("sourceTvChannels")
                if (tvArr != null) {
                    for (j in 0 until tvArr.length()) {
                        val item = tvArr.optString(j, "").trim()
                        if (item.isNotEmpty()) sourceTvChannels.add(item)
                    }
                }

                val rawBadge = obj.optString("liveMinuteOrBadge", "").trim()
                val resolvedBadge = if (rawBadge.isNotBlank() && status != MatchStatus.UPCOMING) {
                    rawBadge
                } else {
                    localizedKickoffTime
                }

                result.add(
                    FootballMatch(
                        matchId = matchId.ifBlank { "${tournamentId}|${homeTeamName}|${awayTeamName}" },
                        tournamentId = tournamentId,
                        tournamentName = obj.optString("tournamentName", tournamentId),
                        tournamentRegion = obj.optString("tournamentRegion", "International"),
                        dayTab = dayTab,
                        kickoffTimeFormatted = localizedKickoffTime,
                        kickoffDateFormatted = "${dayTab.getDynamicTitle(zone.timeZoneId)} • $offsetLabel",
                        status = status,
                        liveMinuteOrBadge = resolvedBadge,
                        homeTeamId = obj.optString("homeTeamId", ""),
                        homeTeamName = homeTeamName,
                        homeTeamBadge = obj.optString("homeTeamBadge", ""),
                        homeScore = homeScore,
                        awayTeamId = obj.optString("awayTeamId", ""),
                        awayTeamName = awayTeamName,
                        awayTeamBadge = obj.optString("awayTeamBadge", ""),
                        awayScore = awayScore,
                        stadiumName = obj.optString("stadiumName", ""),
                        cityName = obj.optString("cityName", ""),
                        beinChannel = obj.optString("beinChannel", "beIN Sports 1 HD"),
                        beinChannelNumberHint = obj.optString("beinChannelNumberHint", ""),
                        menaProviderName = obj.optString("menaProviderName", "beIN Sports"),
                        fallbackMenaChannels = fallbackMenaChannels,
                        sourceTvChannels = sourceTvChannels,
                        stageOrRound = obj.optString("stageOrRound", "Regular Season"),
                        sportsDbEventId = obj.optString("sportsDbEventId", ""),
                        espnEventId = obj.optString("espnEventId", ""),
                        apiFootballFixtureId = obj.optString("apiFootballFixtureId", ""),
                        halfTimeScore = if (obj.has("halfTimeScore") && !obj.isNull("halfTimeScore")) obj.optString("halfTimeScore") else null,
                        fullTimeScore = if (obj.has("fullTimeScore") && !obj.isNull("fullTimeScore")) obj.optString("fullTimeScore") else null,
                        homeRedCards = obj.optInt("homeRedCards", 0),
                        awayRedCards = obj.optInt("awayRedCards", 0),
                        goalScorersSummary = if (obj.has("goalScorersSummary") && !obj.isNull("goalScorersSummary")) obj.optString("goalScorersSummary") else null,
                        referenceMoroccoTime = referenceMoroccoTime,
                        kickoffEpochMs = kickoffEpochMs,
                        sourceProvider = obj.optString("sourceProvider", "offline_snapshot"),
                        fetchedAtEpochMs = snapshotFetchedAtMs,
                        dataFreshness = freshness
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    /**
     * Non-shrinking Room snapshot write guard:
     * - Always persists when [existingMatchCount] == 0 or [incomingMatchCount] >= [existingMatchCount].
     * - Rejects writes when [isDegradedRun] is true, [incomingMatchCount] < [existingMatchCount],
     *   and the existing snapshot is fresher than 6 hours so a partial/degraded single-provider run
     *   never overwrites a richer recent Room snapshot.
     */
    internal fun shouldPersistSnapshotUpdate(
        existingMatchCount: Int,
        existingFetchedAtMs: Long,
        incomingMatchCount: Int,
        nowMs: Long,
        isDegradedRun: Boolean
    ): Boolean {
        if (incomingMatchCount <= 0) return false
        if (existingMatchCount <= 0 || incomingMatchCount >= existingMatchCount) return true
        if (isDegradedRun && (nowMs - existingFetchedAtMs) < 6L * 3600_000L) {
            return false
        }
        return true
    }

    internal suspend fun persistDaySnapshot(
        isoDateStr: String,
        matches: List<FootballMatch>,
        fetchedAtMs: Long,
        isDegradedRun: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (matches.isEmpty()) return@withContext
        runCatching {
            val cleanIso = isoDateStr.removePrefix("utc_")
            val utcDateKey = "utc_$cleanIso"
            val existingSnapshot = kickoffDaySnapshotDao.getSnapshotOnce(utcDateKey)
                ?: kickoffDaySnapshotDao.getSnapshotOnce(isoDateStr)
            if (!shouldPersistSnapshotUpdate(
                    existingMatchCount = existingSnapshot?.matchCount ?: 0,
                    existingFetchedAtMs = existingSnapshot?.fetchedAtEpochMs ?: 0L,
                    incomingMatchCount = matches.size,
                    nowMs = fetchedAtMs,
                    isDegradedRun = isDegradedRun
                )
            ) {
                return@withContext
            }
            val payloadJson = serializeDayMatchesToJson(matches)
            val sourceSummary = matches.mapNotNull { it.sourceProvider.takeIf { s -> s.isNotBlank() } }
                .distinct()
                .take(4)
                .joinToString(",")
                .ifBlank { "kickoff_merged" }
            kickoffDaySnapshotDao.upsertSnapshot(
                KickoffDaySnapshotEntity(
                    dateKey = utcDateKey,
                    payloadJson = payloadJson,
                    sourceSummary = sourceSummary,
                    fetchedAtEpochMs = fetchedAtMs,
                    matchCount = matches.size
                )
            )
            if (isoDateStr != utcDateKey) {
                kickoffDaySnapshotDao.upsertSnapshot(
                    KickoffDaySnapshotEntity(
                        dateKey = isoDateStr,
                        payloadJson = payloadJson,
                        sourceSummary = sourceSummary,
                        fetchedAtEpochMs = fetchedAtMs,
                        matchCount = matches.size
                    )
                )
            }
            val pruneCutoffMs = fetchedAtMs - (14L * 24L * 60L * 60L * 1000L)
            kickoffDaySnapshotDao.pruneOlderThan(pruneCutoffMs)
        }
    }

    suspend fun loadOfflineDaySnapshot(
        dayTab: MatchDayTab,
        nowMs: Long = System.currentTimeMillis()
    ): List<FootballMatch> = withContext(Dispatchers.IO) {
        val effectiveTz = resolveEffectiveUserTimeZone(nowMs)
        val calendar = Calendar.getInstance(effectiveTz)
        calendar.add(Calendar.DAY_OF_YEAR, dayTab.dayOffset)
        val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(calendar.time)
        val utcIsoDate = KickoffTimeEngine.formatUtcIsoDate(nowMs + dayTab.dayOffset * 86_400_000L)
        val utcDateKey = "utc_$utcIsoDate"
        val localUtcDateKey = "utc_$isoDateStr"

        val snapshot = runCatching {
            kickoffDaySnapshotDao.getSnapshotOnce(localUtcDateKey)
                ?: kickoffDaySnapshotDao.getSnapshotOnce(utcDateKey)
                ?: kickoffDaySnapshotDao.getSnapshotOnce(isoDateStr)
        }.getOrNull()
            ?: return@withContext emptyList()
        if (snapshot.payloadJson.isBlank()) return@withContext emptyList()

        val zone = getSelectedCountryZone()
        val seasonMode = getSelectedSeasonTimeMode()
        val manualOffset = if (seasonMode == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else 0
        val provisional = deserializeDayMatchesFromJson(
            rawJson = snapshot.payloadJson,
            dayTab = dayTab,
            zone = zone,
            manualOffsetMinutes = manualOffset,
            snapshotFetchedAtMs = snapshot.fetchedAtEpochMs,
            freshness = DataFreshness.CACHED
        )
        if (provisional.isEmpty()) return@withContext emptyList()

        val isAgeStale = (nowMs - snapshot.fetchedAtEpochMs) >= (6L * 60L * 60_000L)
        val hadLiveOrHalftime = provisional.any {
            it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
        }
        val finalFreshness = if (isAgeStale || hadLiveOrHalftime) {
            DataFreshness.STALE
        } else {
            DataFreshness.CACHED
        }
        provisional.map { it.copy(dataFreshness = finalFreshness) }
    }

    internal suspend fun fetchLiveMatchesForDayFromApis(
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> = fetchMatchesForDay(dayTab, forceLiveRefresh)

    private data class HybridParallelPayload(
        val sportApiMatches: List<FootballMatch>,
        val sportsDbMatches: List<FootballMatch>,
        val tvBroadcasts: List<SportsDbTvBroadcastEntry>,
        val espnMatches: List<FootballMatch>,
        val apiFootballMatches: List<FootballMatch>,
        val footballDataMatches: List<FootballMatch> = emptyList(),
        val scores365Matches: List<FootballMatch> = emptyList()
    )

    internal fun shouldPreferCandidateLiveState(
        existing: FootballMatch,
        candidate: FootballMatch
    ): Boolean {
        return MatchClockEngine.shouldPreferCandidateByAuthority(
            existing = existing,
            candidate = candidate
        )
    }

    internal fun mergeDayFixtures(
        primaryLive: FootballMatch,
        badgeAndTvSource: FootballMatch
    ): FootballMatch = mergeMatchRecords(primaryLive, badgeAndTvSource)

    /**
     * Merges a live-authoritative match record (SportAPI.ai / ESPN Live) with a badge/TV-authoritative match record (TheSportsDB).
     */
    internal fun mergeMatchRecords(
        primaryLive: FootballMatch,
        badgeAndTvSource: FootballMatch
    ): FootballMatch {
        val primaryHomeIsPng = primaryLive.homeTeamBadge.isNotBlank() && !isSvgBadgeUrl(primaryLive.homeTeamBadge)
        val secondaryHomeIsPng = badgeAndTvSource.homeTeamBadge.isNotBlank() && !isSvgBadgeUrl(badgeAndTvSource.homeTeamBadge)
        val primaryAwayIsPng = primaryLive.awayTeamBadge.isNotBlank() && !isSvgBadgeUrl(primaryLive.awayTeamBadge)
        val secondaryAwayIsPng = badgeAndTvSource.awayTeamBadge.isNotBlank() && !isSvgBadgeUrl(badgeAndTvSource.awayTeamBadge)

        val resolvedHomeName = canonicalizeDisplayTeamName(
            if (!primaryHomeIsPng && secondaryHomeIsPng && badgeAndTvSource.homeTeamName.isNotBlank()) {
                badgeAndTvSource.homeTeamName
            } else {
                primaryLive.homeTeamName
            }
        )
        val resolvedAwayName = canonicalizeDisplayTeamName(
            if (!primaryAwayIsPng && secondaryAwayIsPng && badgeAndTvSource.awayTeamName.isNotBlank()) {
                badgeAndTvSource.awayTeamName
            } else {
                primaryLive.awayTeamName
            }
        )

        val rawBestHomeBadge = when {
            badgeAndTvSource.homeTeamBadge.endsWith("/tiny") -> badgeAndTvSource.homeTeamBadge
            primaryLive.homeTeamBadge.endsWith("/tiny") -> primaryLive.homeTeamBadge
            secondaryHomeIsPng -> toTinySportsDbBadgeUrl(badgeAndTvSource.homeTeamBadge)
            primaryHomeIsPng -> toTinySportsDbBadgeUrl(primaryLive.homeTeamBadge)
            badgeAndTvSource.homeTeamBadge.isNotBlank() -> toTinySportsDbBadgeUrl(badgeAndTvSource.homeTeamBadge)
            else -> toTinySportsDbBadgeUrl(primaryLive.homeTeamBadge)
        }
        val rawBestAwayBadge = when {
            badgeAndTvSource.awayTeamBadge.endsWith("/tiny") -> badgeAndTvSource.awayTeamBadge
            primaryLive.awayTeamBadge.endsWith("/tiny") -> primaryLive.awayTeamBadge
            secondaryAwayIsPng -> toTinySportsDbBadgeUrl(badgeAndTvSource.awayTeamBadge)
            primaryAwayIsPng -> toTinySportsDbBadgeUrl(primaryLive.awayTeamBadge)
            badgeAndTvSource.awayTeamBadge.isNotBlank() -> toTinySportsDbBadgeUrl(badgeAndTvSource.awayTeamBadge)
            else -> toTinySportsDbBadgeUrl(primaryLive.awayTeamBadge)
        }
        val bestHomeBadge = resolveFallbackClubCrestPngUrl(resolvedHomeName, rawBestHomeBadge)
        val bestAwayBadge = resolveFallbackClubCrestPngUrl(resolvedAwayName, rawBestAwayBadge)
        val resolvedEventId = badgeAndTvSource.sportsDbEventId.ifBlank { primaryLive.sportsDbEventId }
        val resolvedEspnId = primaryLive.espnEventId.ifBlank { badgeAndTvSource.espnEventId }
        val resolvedApiFootballId = primaryLive.apiFootballFixtureId.ifBlank { badgeAndTvSource.apiFootballFixtureId }
        val resolvedStadium = if (primaryLive.stadiumName != "Main Stadium" && primaryLive.stadiumName.isNotBlank()) {
            primaryLive.stadiumName
        } else {
            badgeAndTvSource.stadiumName
        }
        val mergedFallbacks = deduplicateMenaChannelOptions(
            primaryLive.fallbackMenaChannels + badgeAndTvSource.fallbackMenaChannels
        )
        val mergedSourceTv = (primaryLive.sourceTvChannels + badgeAndTvSource.sourceTvChannels)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        // If badgeAndTvSource carried an explicit source TV channel (or primaryLive only had a generic placeholder),
        // preserve the source TV channel on the merged record.
        val resolvedBeinChannel = when {
            primaryLive.sourceTvChannels.isNotEmpty() -> primaryLive.sourceTvChannels.first()
            badgeAndTvSource.sourceTvChannels.isNotEmpty() -> badgeAndTvSource.sourceTvChannels.first()
            isGenericPlaceholderMenaChannel(primaryLive.beinChannel) && !isGenericPlaceholderMenaChannel(badgeAndTvSource.beinChannel) ->
                badgeAndTvSource.beinChannel
            else -> primaryLive.beinChannel
        }

        // Ensure we never lose an explicit live minute badge or higher live score when merging two live records
        val primaryHasMinute = primaryLive.liveMinuteOrBadge.contains("'") && primaryLive.liveMinuteOrBadge.any { it.isDigit() }
        val secondaryHasMinute = badgeAndTvSource.liveMinuteOrBadge.contains("'") && badgeAndTvSource.liveMinuteOrBadge.any { it.isDigit() }
        val resolvedLiveBadge = if (!primaryHasMinute && secondaryHasMinute && primaryLive.status == MatchStatus.LIVE) {
            badgeAndTvSource.liveMinuteOrBadge
        } else {
            primaryLive.liveMinuteOrBadge
        }

        // Resolve scores and red cards via ProviderAuthorityEngine so VAR disallowed-goal and
        // red-card reversals roll back cleanly instead of locking forever via maxOf(...)
        val scoreResolution = ProviderAuthorityEngine.resolvePairwiseScores(
            existing = badgeAndTvSource,
            candidate = primaryLive
        )
        val resolvedHomeScore = if (primaryLive.status == MatchStatus.UPCOMING) {
            null
        } else {
            scoreResolution.homeScore
        }
        val resolvedAwayScore = if (primaryLive.status == MatchStatus.UPCOMING) {
            null
        } else {
            scoreResolution.awayScore
        }

        return primaryLive.copy(
            homeTeamName = resolvedHomeName,
            awayTeamName = resolvedAwayName,
            beinChannel = resolvedBeinChannel,
            liveMinuteOrBadge = resolvedLiveBadge,
            homeScore = resolvedHomeScore,
            awayScore = resolvedAwayScore,
            homeTeamBadge = bestHomeBadge,
            awayTeamBadge = bestAwayBadge,
            stadiumName = resolvedStadium,
            sportsDbEventId = resolvedEventId,
            espnEventId = resolvedEspnId,
            apiFootballFixtureId = resolvedApiFootballId,
            fallbackMenaChannels = mergedFallbacks,
            sourceTvChannels = mergedSourceTv,
            halfTimeScore = primaryLive.halfTimeScore ?: badgeAndTvSource.halfTimeScore,
            fullTimeScore = primaryLive.fullTimeScore ?: badgeAndTvSource.fullTimeScore,
            goalScorersSummary = primaryLive.goalScorersSummary ?: badgeAndTvSource.goalScorersSummary,
            homeRedCards = scoreResolution.homeRedCards,
            awayRedCards = scoreResolution.awayRedCards,
            kickoffEpochMs = if (primaryLive.kickoffEpochMs > 0L) primaryLive.kickoffEpochMs else badgeAndTvSource.kickoffEpochMs,
            sourceProvider = primaryLive.sourceProvider.ifBlank { badgeAndTvSource.sourceProvider },
            fetchedAtEpochMs = maxOf(primaryLive.fetchedAtEpochMs, badgeAndTvSource.fetchedAtEpochMs),
            dataFreshness = primaryLive.dataFreshness
        )
    }

    /**
     * Resolves MENA TV Broadcast Channels across the entire day's schedule so concurrent matches
     * in beIN-broadcast competitions receive distinct, authentic beIN Sports MENA channels
     * (`beIN Sports 1 HD` through `beIN Sports 9 HD`, `beIN Sports 1 4K`, `beIN Sports 1 English`, `beIN Sports 1 French`,
     * `beIN Sports Xtra 1..3`, `beIN Sports Max 4..6`), and non-beIN competitions display the real MENA broadcaster
     * (`AD Sports Premium 1`, `STARZPLAY`, `Arryadia HD`, `SSC 1 HD`, etc.).
     *
     * Simultaneous matches across beIN competitions at the same kickoff time coordinate their slot indices
     * so two concurrent games never collide on the same beIN channel number.
     */
    internal fun resolveDayMatchesTvChannelsWithMenaPriority(
        matches: List<FootballMatch>,
        tvBroadcasts: List<SportsDbTvBroadcastEntry>,
        zone: UserCountryZone = getSelectedCountryZone(),
        seasonTimeMode: SeasonTimeMode = getSelectedSeasonTimeMode(),
        manualOffsetMinutes: Int? = null,
        playlistLiveStreamsSnapshot: List<StreamEntity> = emptyList()
    ): List<FootballMatch> {
        if (matches.isEmpty()) return emptyList()

        // Track slot indices per tournament+time AND track already-claimed beIN channel numbers at each kickoff time
        // so simultaneous games across the beIN network get distinct channels.
        val slotCounterByGroupAndTime = HashMap<String, Int>()
        val claimedBeinChannelsByTime = HashMap<String, MutableSet<String>>()

        // Order matches so marquee games and higher-priority tournaments claim flagship channels first
        val indexedMatches = matches.withIndex().sortedWith(
            compareBy<IndexedValue<FootballMatch>> { it.value.kickoffTimeFormatted }
                .thenByDescending { isMarqueeMenaMatch(it.value.homeTeamName, it.value.awayTeamName) }
                .thenBy { tournamentPriorityRank(it.value.tournamentId) }
                .thenBy { it.index }
        )

        val resolvedByOriginalIndex = arrayOfNulls<FootballMatch>(matches.size)
        val use24Hour = getKickoffUiPreferences().use24HourFormat

        for (indexed in indexedMatches) {
            val match = indexed.value
            val isBeinTournament = isBeinProvidedTournament(match.tournamentId, match.tournamentName)
            val groupKey = if (isBeinTournament) {
                "bein_${match.tournamentId}_${match.kickoffTimeFormatted}"
            } else {
                "nonbein_${match.tournamentId}_${match.kickoffTimeFormatted}"
            }
            val currentSlotIdx = slotCounterByGroupAndTime.getOrDefault(groupKey, 0)
            slotCounterByGroupAndTime[groupKey] = currentSlotIdx + 1

            val claimedSet = claimedBeinChannelsByTime.getOrPut(match.kickoffTimeFormatted) { mutableSetOf() }

            val playlistFixtureChannels = findPlaylistLiveChannelsNamingFixture(
                match = match,
                playlistLiveStreamsSnapshot = playlistLiveStreamsSnapshot
            )
            val matchWithPlaylistSource = if (playlistFixtureChannels.isNotEmpty()) {
                match.copy(
                    sourceTvChannels = (playlistFixtureChannels + match.sourceTvChannels).distinct()
                )
            } else {
                match
            }

            val resolvedMatch = resolveMatchTvChannelsWithMenaPriority(
                match = matchWithPlaylistSource,
                tvBroadcasts = tvBroadcasts,
                slotIndex = currentSlotIdx,
                claimedChannelsAtKickoff = claimedSet,
                zone = zone,
                seasonTimeMode = seasonTimeMode,
                playlistExplicitChannels = playlistFixtureChannels,
                manualOffsetMinutes = manualOffsetMinutes,
                use24Hour = use24Hour
            )

            if (isBeinTournament && resolvedMatch.beinChannel.isNotBlank()) {
                val normKey = normalizeChannelNameForFavoritesMatch(resolvedMatch.beinChannel).canonicalKey
                if (normKey.isNotBlank()) {
                    claimedSet.add(normKey)
                }
            }

            resolvedByOriginalIndex[indexed.index] = resolvedMatch
        }

        return resolvedByOriginalIndex.filterNotNull()
    }

    /**
     * Loads the active playlist's Live TV streams once on [Dispatchers.IO] and caches them in memory
     * for [LIVE_STREAMS_SNAPSHOT_CACHE_TTL_MS] (60s), eliminating repeated per-match SQLite `LIKE` queries.
     */
    suspend fun loadActivePlaylistLiveStreamsSnapshot(): List<StreamEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedPlaylistId = streamDao.getActiveOrLatestPlaylistIdOnce()
            if (resolvedPlaylistId <= 0L) {
                cachedLiveStreamsPlaylistId = 0L
                cachedLiveStreamsSnapshot = System.currentTimeMillis() to emptyList()
                return@runCatching emptyList()
            }
            val nowMs = System.currentTimeMillis()
            val existing = cachedLiveStreamsSnapshot
            if (existing != null &&
                cachedLiveStreamsPlaylistId == resolvedPlaylistId &&
                (nowMs - existing.first) < LIVE_STREAMS_SNAPSHOT_CACHE_TTL_MS
            ) {
                return@runCatching existing.second
            }

            val result = ArrayList<StreamEntity>(512)
            val pageSize = 2500
            var offset = 0
            val maxRows = 25_000
            while (offset < maxRows) {
                val chunk = streamDao.getStreamsChunkByType(
                    playlistId = resolvedPlaylistId,
                    streamType = "live",
                    limit = pageSize,
                    offset = offset
                )
                if (chunk.isEmpty()) break
                result.addAll(chunk)
                if (chunk.size < pageSize) break
                offset += pageSize
            }
            cachedLiveStreamsPlaylistId = resolvedPlaylistId
            cachedLiveStreamsSnapshot = nowMs to result
            result
        }.getOrDefault(emptyList())
    }

    /**
     * Scans a pre-fetched in-memory Live TV stream snapshot for channel names that explicitly contain
     * both clubs of [match] (e.g. `"beIN Sports 2 HD : Real Madrid vs Milan"`).
     * Strictly zero database I/O and zero `runBlocking`.
     */
    internal fun findPlaylistLiveChannelsNamingFixture(
        match: FootballMatch,
        playlistLiveStreamsSnapshot: List<StreamEntity> = emptyList()
    ): List<String> {
        if (playlistLiveStreamsSnapshot.isEmpty()) return emptyList()
        return runCatching {
            val keywords = extractClubSearchKeywordsForPlaylist(match.homeTeamName, match.awayTeamName)
            if (keywords.isEmpty()) return@runCatching emptyList()

            val matchedChannels = mutableListOf<String>()
            for (stream in playlistLiveStreamsSnapshot) {
                val streamName = stream.name
                val hasKeyword = keywords.any { kw -> streamName.contains(kw, ignoreCase = true) }
                if (hasKeyword &&
                    isPlaylistStreamDateCompatibleWithMatch(streamName, match.kickoffEpochMs) &&
                    doesLiveStreamExplicitlyNameFixture(streamName, match.homeTeamName, match.awayTeamName)
                ) {
                    val extractedBroadcaster = extractBroadcasterChannelFromFixtureStream(streamName)
                    if (extractedBroadcaster.isNotBlank()) {
                        matchedChannels.add(extractedBroadcaster)
                    }
                    matchedChannels.add(streamName.trim())
                }
            }
            matchedChannels.distinct()
        }.getOrDefault(emptyList())
    }

    internal fun extractClubSearchKeywordsForPlaylist(homeTeamName: String, awayTeamName: String): List<String> {
        val keywords = mutableListOf<String>()
        for (raw in listOf(homeTeamName, awayTeamName)) {
            val norm = normalizeTeamNameForMerge(raw)
            val tokens = norm.split(" ").filter { it.length >= 3 && it !in setOf("real", "club", "city", "united") }
            tokens.firstOrNull()?.let { keywords.add(it) }
            val rawTokens = raw.trim().split(Regex("\\s+")).map { it.replace(Regex("[^A-Za-z0-9]"), "") }.filter { it.length >= 3 }
            rawTokens.firstOrNull()?.let { keywords.add(it) }
        }
        return keywords.distinct().take(3)
    }

    internal fun doesLiveStreamExplicitlyNameFixture(
        streamName: String,
        homeTeamName: String,
        awayTeamName: String
    ): Boolean {
        val raw = streamName.trim()
        if (raw.isBlank()) return false

        // 1. Check if streamName contains a "Team A vs Team B" / "Team A v Team B" / "Team A - Team B" segment
        val segments = raw.split(Regex("""[:|┃]""")).map { it.trim() }.filter { it.isNotBlank() }
        for (seg in (segments + listOf(raw))) {
            val vsParts = seg.split(Regex("""\s+(?:vs\.?|v\.?|-|–|—)\s+""", RegexOption.IGNORE_CASE), limit = 2)
            if (vsParts.size == 2) {
                val sideA = vsParts[0].trim()
                val sideB = vsParts[1].trim()
                if ((areSameClubNames(sideA, homeTeamName) && areSameClubNames(sideB, awayTeamName)) ||
                    (areSameClubNames(sideA, awayTeamName) && areSameClubNames(sideB, homeTeamName))
                ) {
                    return true
                }
            }
        }

        // 2. Check normalized alias presence for both clubs inside the stream name
        val normStream = normalizeTeamNameForMerge(raw)
        if (normStream.isBlank()) return false
        val homeAliases = canonicalizeClubForTvMatch(homeTeamName)
        val awayAliases = canonicalizeClubForTvMatch(awayTeamName)
        val hasHome = homeAliases.any { alias ->
            alias.length >= 3 && Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(normStream)
        }
        val hasAway = awayAliases.any { alias ->
            alias.length >= 3 && Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(normStream)
        }
        return hasHome && hasAway
    }

    internal fun extractBroadcasterChannelFromFixtureStream(streamName: String): String {
        val segments = streamName.split(Regex("""[:|┃]""")).map { it.trim() }.filter { it.isNotBlank() }
        if (segments.size >= 2) {
            for (seg in segments) {
                val hasVs = Regex("""\s+(?:vs\.?|v\.?)\s+""", RegexOption.IGNORE_CASE).containsMatchIn(seg)
                if (!hasVs && BROADCASTER_START_REGEX.containsMatchIn(seg.lowercase(Locale.ROOT))) {
                    return formatCanonicalMenaChannelName(seg)
                }
            }
        }
        return streamName.trim()
    }

    /**
     * Synchronous legacy helper kept strictly free of `runBlocking` / DB queries (passes an empty playlist snapshot).
     */
    fun reapplyCountryZoneToMatches(
        matches: List<FootballMatch>,
        zone: UserCountryZone = getSelectedCountryZone(),
        seasonTimeMode: SeasonTimeMode = getSelectedSeasonTimeMode()
    ): List<FootballMatch> {
        if (matches.isEmpty()) return emptyList()
        val sampleDay = matches.first().dayTab
        val effectiveTz = resolveEffectiveUserTimeZone()
        val cal = Calendar.getInstance(effectiveTz)
        cal.add(Calendar.DAY_OF_YEAR, sampleDay.dayOffset)
        val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(cal.time)
        val cachedTv = sofascoreDayTvCache["${isoDateStr}_${zone.countryCode}"]?.second.orEmpty() +
            sportsDbTvCache[isoDateStr]?.second.orEmpty()
        return resolveDayMatchesTvChannelsWithMenaPriority(
            matches = matches,
            tvBroadcasts = cachedTv,
            zone = zone,
            seasonTimeMode = seasonTimeMode,
            manualOffsetMinutes = null,
            playlistLiveStreamsSnapshot = emptyList()
        )
    }

    /**
     * Pure in-memory time-only relocalization on [Dispatchers.Default] for instant manual hour-offset
     * adjustments. Updates only `kickoffTimeFormatted` (and corresponding date/upcoming badge) using
     * each match's `kickoffEpochMs` and `zone.formatLocalTime(...)` with ZERO DB queries and ZERO TV re-scans.
     */
    suspend fun relocalizeMatchTimesOnly(
        matches: List<FootballMatch>,
        zone: UserCountryZone,
        manualOffsetMinutes: Int
    ): List<FootballMatch> = withContext(Dispatchers.Default) {
        if (matches.isEmpty()) return@withContext emptyList()
        val use24Hour = getKickoffUiPreferences().use24HourFormat
        matches.map { match ->
            val canonicalRefMoroccoTime = match.referenceMoroccoTime.ifBlank { match.kickoffTimeFormatted }
            val effectiveEpochMs = if (match.kickoffEpochMs > 0L) {
                match.kickoffEpochMs
            } else {
                deriveDefaultKickoffEpochMs(match.dayTab, canonicalRefMoroccoTime)
            }
            val refEpochForBadge = if (effectiveEpochMs > 0L) effectiveEpochMs else System.currentTimeMillis()
            val localizedKickoffTime = if (effectiveEpochMs > 0L) {
                zone.formatLocalTime(
                    epochMs = effectiveEpochMs,
                    manualOffsetMinutes = manualOffsetMinutes,
                    use24Hour = use24Hour
                )
            } else {
                match.kickoffTimeFormatted
            }
            val utcOffsetBadge = zone.getUtcOffsetBadge(
                epochMs = refEpochForBadge,
                manualOffsetMinutes = manualOffsetMinutes
            )
            val effectiveOffsetMins = zone.getEffectiveOffsetMinutes(
                epochMs = refEpochForBadge,
                manualOffsetMinutes = manualOffsetMinutes
            )
            val zoneTzId = formatGmtZoneIdFromOffsetMinutes(effectiveOffsetMins)
            val localizedDateFormatted = "${match.dayTab.getDynamicTitle(zoneTzId)} • $utcOffsetBadge"
            val localizedLiveBadge = if (match.status == MatchStatus.UPCOMING) {
                localizedKickoffTime
            } else {
                match.liveMinuteOrBadge
            }
            match.copy(
                kickoffTimeFormatted = localizedKickoffTime,
                kickoffDateFormatted = localizedDateFormatted,
                liveMinuteOrBadge = localizedLiveBadge,
                referenceMoroccoTime = canonicalRefMoroccoTime,
                kickoffEpochMs = effectiveEpochMs
            )
        }
    }

    /**
     * Full non-blocking country-zone relocalization on [Dispatchers.Default]/[Dispatchers.IO].
     * Uses the 60s cached live-stream snapshot and applies per-match IANA + [manualOffsetMinutes] kickoff times
     * alongside regional TV broadcaster mappings.
     */
    suspend fun reapplyCountryZoneToMatchesAsync(
        matches: List<FootballMatch>,
        zone: UserCountryZone = getSelectedCountryZone(),
        manualOffsetMinutes: Int = getManualTimeOffsetMinutes()
    ): List<FootballMatch> {
        if (matches.isEmpty()) return emptyList()
        val liveSnapshot = loadActivePlaylistLiveStreamsSnapshot()
        return withContext(Dispatchers.Default) {
            val sampleDay = matches.first().dayTab
            val effectiveTz = resolveEffectiveUserTimeZone()
            val cal = Calendar.getInstance(effectiveTz)
            cal.add(Calendar.DAY_OF_YEAR, sampleDay.dayOffset)
            val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = effectiveTz
            }.format(cal.time)
            val cachedTv = sofascoreDayTvCache["${isoDateStr}_${zone.countryCode}"]?.second.orEmpty() +
                sportsDbTvCache[isoDateStr]?.second.orEmpty()
            resolveDayMatchesTvChannelsWithMenaPriority(
                matches = matches,
                tvBroadcasts = cachedTv,
                zone = zone,
                seasonTimeMode = SeasonTimeMode.AUTO,
                manualOffsetMinutes = manualOffsetMinutes,
                playlistLiveStreamsSnapshot = liveSnapshot
            )
        }
    }

    private fun formatGmtZoneIdFromOffsetMinutes(totalOffsetMinutes: Int): String {
        val sign = if (totalOffsetMinutes >= 0) "+" else "-"
        val absMins = kotlin.math.abs(totalOffsetMinutes)
        return String.format(Locale.US, "GMT%s%02d:%02d", sign, absMins / 60, absMins % 60)
    }

    private fun tournamentPriorityRank(tournamentId: String): Int {
        return ALL_TOURNAMENTS.firstOrNull { it.tournamentId == tournamentId }?.defaultSortOrder ?: 99
    }

    /**
     * Step 2 of Hybrid Pipeline: TV Channel Provider Resolution (TheSportsDB `eventstv.php` + Canonical MENA Broadcaster Engine).
     *
     * Rules:
     * 1. **If an upstream source (`eventstv.php`, `strTVStation`, `tv_channel`, `broadcasts`, or custom source) provides a specific MENA channel**:
     *    Preserves the exact channel name from the source (e.g., `"beIN Sports max 5"`, `"beIN Sports 1 HD"`, `"beIN Sports 1 4K"`, `"beIN Sports Xtra 1"`).
     * 2. **If beIN Sports provides the competition and no specific numbered channel was in the raw feed**:
     *    Allocates an authentic **beIN Sports MENA** channel according to real beIN Sports league participation:
     *    - UEFA Champions League: `beIN Sports 1 HD` .. `beIN Sports 6 HD`, `beIN Sports 1 4K`, `beIN Sports 1 English`, `beIN Sports 1 French`, `beIN Sports Xtra 1`
     *    - Premier League: `beIN Sports 1 HD`, `beIN Sports 2 HD`, `beIN Sports 1 English`, `beIN Sports 3 HD`, `beIN Sports 4 HD`, `beIN Sports 1 4K`
     *    - LaLiga EA Sports: `beIN Sports 3 HD`, `beIN Sports 1 HD`, `beIN Sports 2 HD`, `beIN Sports 4 HD`, `beIN Sports 1 4K`
     *    - Ligue 1 McDonald's: `beIN Sports 4 HD`, `beIN Sports 2 HD`, `beIN Sports 1 French`, `beIN Sports 5 HD`, `beIN Sports Max 4`
     *    - Bundesliga: `beIN Sports 5 HD`, `beIN Sports 6 HD`, `beIN Sports 4 HD`, `beIN Sports Xtra 1`, `beIN Sports Max 5`
     *    - CAF Champions League: `beIN Sports 6 HD`, `beIN Sports 5 HD`, `Arryadia TNT`, `ON Time Sports 1`
     *    - UEFA Europa League: `beIN Sports 1 HD` .. `beIN Sports 6 HD`, `beIN Sports Xtra 1`
     * 3. **If beIN Sports does NOT provide the game**:
     *    Displays the real MENA broadcaster (`AD Sports Premium 1`, `STARZPLAY`, `Arryadia HD`, `Arryadia TNT`, `SSC 1 HD`, `SSC Extra 1`, etc.).
     */
    internal fun resolveMatchTvChannelsWithMenaPriority(
        match: FootballMatch,
        tvBroadcasts: List<SportsDbTvBroadcastEntry>,
        slotIndex: Int = 0,
        claimedChannelsAtKickoff: Set<String> = emptySet(),
        zone: UserCountryZone = getSelectedCountryZone(),
        seasonTimeMode: SeasonTimeMode = getSelectedSeasonTimeMode(),
        playlistExplicitChannels: List<String> = emptyList(),
        manualOffsetMinutes: Int? = null,
        use24Hour: Boolean = true
    ): FootballMatch {
        val isMarquee = isMarqueeMenaMatch(match.homeTeamName, match.awayTeamName)

        val matchingTvEntries = tvBroadcasts.filter { entry ->
            (match.sportsDbEventId.isNotBlank() && entry.eventId == match.sportsDbEventId) ||
                doesTvEntryMatchFixtureTeams(entry, match.homeTeamName, match.awayTeamName)
        }

        val rawMenaSlotFallbacks = getSmartMenaFallbackChannels(
            tournamentId = match.tournamentId,
            tournamentName = match.tournamentName,
            slotIndex = slotIndex,
            isMarquee = isMarquee,
            homeTeamName = match.homeTeamName,
            awayTeamName = match.awayTeamName
        )

        val rawSlotFallbacks = if (zone.countryCode == "MA") {
            rawMenaSlotFallbacks
        } else {
            UserZoneRegistry.getCountryZoneChannelsForTournament(
                zone = zone,
                tournamentId = match.tournamentId,
                tournamentName = match.tournamentName,
                slotIndex = slotIndex,
                isMarquee = isMarquee,
                homeTeamName = match.homeTeamName,
                awayTeamName = match.awayTeamName,
                baseMenaFallbacks = rawMenaSlotFallbacks
            )
        }

        // Reorder slotFallbacks so any channel not yet claimed at this exact kickoff time is preferred first
        val slotFallbacks = if (claimedChannelsAtKickoff.isEmpty()) {
            rawSlotFallbacks
        } else {
            val unclaimed = rawSlotFallbacks.filter { ch ->
                normalizeChannelNameForFavoritesMatch(ch).canonicalKey !in claimedChannelsAtKickoff
            }
            val claimed = rawSlotFallbacks.filter { ch ->
                normalizeChannelNameForFavoritesMatch(ch).canonicalKey in claimedChannelsAtKickoff
            }
            unclaimed + claimed
        }

        val defaultSlotPrimary = slotFallbacks.firstOrNull() ?: rawSlotFallbacks.first()
        val defaultChannelNum = extractChannelNumberOrDefault(defaultSlotPrimary, (slotIndex % 9) + 1)
        val defaultBeinTier = extractBeinTierOrDefault(defaultSlotPrimary, "HD")

        // 0. Live channels from user's synced IPTV playlist that explicitly name this fixture.
        // Partition strictly into regional vs. foreign backup streams so foreign IPTV PPV channels
        // (e.g. PARAMOUNT PPV, PRIME MX, PRIME FR, VIX PPV) NEVER override regional broadcasters
        // as primaryChannel or in "WHERE TO WATCH", while staying available in userPlaylistChannels.
        val formattedPlaylistChannels = playlistExplicitChannels
            .map { it.trim() }
            .filter { it.isNotBlank() && !isGenericPlaceholderMenaChannel(it) }
            .map { rawCh ->
                if (zone.macroRegion == BroadcastMacroRegion.MENA && isMenaBroadcasterChannel(rawCh)) {
                    formatCanonicalMenaChannelName(
                        rawChannel = rawCh,
                        defaultChannelNum = defaultChannelNum,
                        defaultBeinTier = defaultBeinTier
                    )
                } else {
                    rawCh
                }
            }
            .distinct()

        val (regionalPlaylistChannels, foreignPlaylistChannels) =
            partitionRegionalVsForeignPlaylistChannels(formattedPlaylistChannels, zone)

        // 1. Channels from Sofascore `country-channels` & TheSportsDB `eventstv.php`
        val menaChannelsFromTvDb = if (zone.macroRegion == BroadcastMacroRegion.MENA) {
            matchingTvEntries
                .map { it.channelName.trim() }
                .filter { isMenaBroadcasterChannel(it) && !isGenericPlaceholderMenaChannel(it) }
                .map { rawCh ->
                    formatCanonicalMenaChannelName(
                        rawChannel = rawCh,
                        defaultChannelNum = defaultChannelNum,
                        defaultBeinTier = defaultBeinTier
                    )
                }
                .distinct()
                .sortedBy { menaBroadcasterPriorityRank(it, match.tournamentId) }
        } else {
            // Filter Sofascore / TheSportsDB TV listings matching the user's selected European/American country
            matchingTvEntries
                .filter { entry ->
                    val countryLower = entry.country.trim().lowercase(Locale.ROOT)
                    countryLower.equals(zone.countryCode, ignoreCase = true) ||
                        zone.sportsDbCountryMatchers.any { matcher -> countryLower.contains(matcher) }
                }
                .map { it.channelName.trim() }
                .filter { it.isNotBlank() && !isGenericPlaceholderMenaChannel(it) }
                .distinct()
        }

        // 2. Channels explicitly provided by upstream match payload (`strTVStation`, `tv_channel`, `broadcast`, or explicit custom channel)
        val upstreamSourceChannels = if (zone.macroRegion == BroadcastMacroRegion.MENA) {
            match.sourceTvChannels
                .map { it.trim() }
                .filter { it.isNotBlank() && isMenaBroadcasterChannel(it) && !isGenericPlaceholderMenaChannel(it) }
                .map { rawCh ->
                    formatCanonicalMenaChannelName(
                        rawChannel = rawCh,
                        defaultChannelNum = defaultChannelNum,
                        defaultBeinTier = defaultBeinTier
                    )
                }
        } else {
            regionalPlaylistChannels
        }

        val existingSpecificChannels = if (zone.macroRegion == BroadcastMacroRegion.MENA) {
            (listOf(match.beinChannel) + match.fallbackMenaChannels)
                .map { it.trim() }
                .filter { it.isNotBlank() && isMenaBroadcasterChannel(it) && !isGenericPlaceholderMenaChannel(it) }
                .map { rawCh ->
                    formatCanonicalMenaChannelName(
                        rawChannel = rawCh,
                        defaultChannelNum = defaultChannelNum,
                        defaultBeinTier = defaultBeinTier
                    )
                }
        } else {
            rawMenaSlotFallbacks.take(2)
        }

        // If `match.beinChannel` was explicitly set to a custom source channel (not from default fallback pools),
        // treat it as a source channel so its exact name is preserved first in MENA mode.
        val isCustomExplicitBein = zone.macroRegion == BroadcastMacroRegion.MENA &&
            match.beinChannel.isNotBlank() &&
            !isGenericPlaceholderMenaChannel(match.beinChannel) &&
            isMenaBroadcasterChannel(match.beinChannel) &&
            match.beinChannel.trim() !in DEFAULT_GENERATED_POOL_CHANNELS

        val prioritizedSourceChannels = buildList {
            addAll(menaChannelsFromTvDb)
            addAll(upstreamSourceChannels)
            addAll(regionalPlaylistChannels)
            if (isCustomExplicitBein) {
                add(
                    formatCanonicalMenaChannelName(
                        rawChannel = match.beinChannel,
                        defaultChannelNum = defaultChannelNum,
                        defaultBeinTier = defaultBeinTier
                    )
                )
            }
        }

        // Deduplicate equivalent channel variations (e.g. 'beIN Sports max 5' vs 'beIN Sports 5 Max')
        // while preserving official regional broadcasters first.
        val combinedRegionalChannels = deduplicateMenaChannelOptions(
            prioritizedSourceChannels + slotFallbacks + existingSpecificChannels
        )

        val primaryChannel = combinedRegionalChannels.firstOrNull() ?: defaultSlotPrimary
        val fallbackList = combinedRegionalChannels.drop(1)
        val providerName = if (zone.countryCode == "MA") {
            detectMenaProviderFromLabel(primaryChannel)
        } else {
            UserZoneRegistry.detectProviderNameForChannel(primaryChannel, zone)
        }

        val hGoals = match.homeScore ?: 0
        val aGoals = match.awayScore ?: 0
        val realHt = when {
            match.halfTimeScore != null -> match.halfTimeScore
            match.status == MatchStatus.HALFTIME && match.homeScore != null && match.awayScore != null ->
                "$hGoals - $aGoals"
            else -> null
        }
        val realFt = match.fullTimeScore ?: if (match.status == MatchStatus.FINISHED && match.homeScore != null && match.awayScore != null) {
            "$hGoals - $aGoals"
        } else null

        val canonicalRefMoroccoTime = match.referenceMoroccoTime.ifBlank { match.kickoffTimeFormatted }
        val effectiveEpochMs = if (match.kickoffEpochMs > 0L) {
            match.kickoffEpochMs
        } else {
            deriveDefaultKickoffEpochMs(match.dayTab, canonicalRefMoroccoTime)
        }

        val localizedKickoffTime: String
        val utcOffsetBadge: String
        val zoneTzId: String
        if (manualOffsetMinutes != null) {
            val refEpochForBadge = if (effectiveEpochMs > 0L) effectiveEpochMs else System.currentTimeMillis()
            localizedKickoffTime = if (effectiveEpochMs > 0L) {
                zone.formatLocalTime(
                    epochMs = effectiveEpochMs,
                    manualOffsetMinutes = manualOffsetMinutes,
                    use24Hour = use24Hour
                )
            } else {
                zone.convertMoroccoTimeToZoneTime(
                    moroccoTimeHHmm = canonicalRefMoroccoTime,
                    mode = SeasonTimeMode.AUTO,
                    epochMs = System.currentTimeMillis() + (match.dayTab.dayOffset * 86_400_000L)
                )
            }
            utcOffsetBadge = zone.getUtcOffsetBadge(
                epochMs = refEpochForBadge,
                manualOffsetMinutes = manualOffsetMinutes
            )
            val effectiveOffsetMins = zone.getEffectiveOffsetMinutes(
                epochMs = refEpochForBadge,
                manualOffsetMinutes = manualOffsetMinutes
            )
            zoneTzId = formatGmtZoneIdFromOffsetMinutes(effectiveOffsetMins)
        } else if (seasonTimeMode == SeasonTimeMode.AUTO) {
            val refEpochForBadge = if (effectiveEpochMs > 0L) effectiveEpochMs else System.currentTimeMillis()
            localizedKickoffTime = if (effectiveEpochMs > 0L) {
                zone.formatLocalTime(
                    epochMs = effectiveEpochMs,
                    manualOffsetMinutes = 0,
                    use24Hour = use24Hour
                )
            } else {
                zone.convertMoroccoTimeToZoneTime(
                    moroccoTimeHHmm = canonicalRefMoroccoTime,
                    mode = SeasonTimeMode.AUTO,
                    epochMs = refEpochForBadge
                )
            }
            utcOffsetBadge = zone.getUtcOffsetBadge(epochMs = refEpochForBadge, mode = SeasonTimeMode.AUTO)
            val effectiveOffsetMins = zone.getEffectiveOffsetMinutes(mode = SeasonTimeMode.AUTO, epochMs = refEpochForBadge)
            zoneTzId = formatGmtZoneIdFromOffsetMinutes(effectiveOffsetMins)
        } else {
            val isSummer = zone.isSummerTimeActive(mode = seasonTimeMode, epochMs = effectiveEpochMs)
            val isSyntheticCopiedLegacyFixture = match.sourceProvider.isBlank() &&
                canonicalRefMoroccoTime.isNotBlank() &&
                canonicalRefMoroccoTime != "20:00" &&
                match.kickoffEpochMs == deriveDefaultKickoffEpochMs(match.dayTab, "20:00")
            localizedKickoffTime = if (effectiveEpochMs > 0L && !isSyntheticCopiedLegacyFixture) {
                formatDynamicKickoffTime(effectiveEpochMs, zone, isSummer)
            } else {
                zone.convertMoroccoTimeToZoneTime(
                    moroccoTimeHHmm = canonicalRefMoroccoTime,
                    mode = seasonTimeMode,
                    epochMs = System.currentTimeMillis() + (match.dayTab.dayOffset * 86_400_000L)
                )
            }
            utcOffsetBadge = zone.getUtcOffsetBadge(epochMs = effectiveEpochMs, mode = seasonTimeMode)
            zoneTzId = zone.getTimeZoneId(isSummer)
        }
        val localizedDateFormatted = "${match.dayTab.getDynamicTitle(zoneTzId)} • $utcOffsetBadge"
        val localizedLiveBadge = if (match.status == MatchStatus.UPCOMING) {
            localizedKickoffTime
        } else {
            match.liveMinuteOrBadge
        }

        return match.copy(
            kickoffTimeFormatted = localizedKickoffTime,
            kickoffDateFormatted = localizedDateFormatted,
            liveMinuteOrBadge = localizedLiveBadge,
            referenceMoroccoTime = canonicalRefMoroccoTime,
            kickoffEpochMs = effectiveEpochMs,
            beinChannel = primaryChannel,
            beinChannelNumberHint = extractBeinHint(primaryChannel),
            menaProviderName = providerName,
            fallbackMenaChannels = fallbackList,
            sourceTvChannels = (menaChannelsFromTvDb + upstreamSourceChannels).distinct(),
            userPlaylistChannels = (regionalPlaylistChannels + foreignPlaylistChannels).distinct(),
            halfTimeScore = realHt,
            fullTimeScore = realFt
        )
    }

    /**
     * Detects un-numbered or region-generic beIN Sports placeholder strings (such as `"beIN Sports"`,
     * `"beIN Sports MENA"`, `"beIN Sports Connect"`, `"beIN Sports Arabia"`, `"beIN Sports HD"`,
     * `"beIN Sports 1 MENA"`, `"beIN Sports 2 MENA"`, `"beIN SPORTS CONNECT Arabia"`) so the resolver
     * upgrades them to the match's specific numbered beIN Sports channel (`beIN Sports 1 HD` .. `beIN Sports 9 HD`).
     */
    private fun isGenericPlaceholderMenaChannel(rawChannel: String): Boolean {
        val lower = rawChannel.trim().lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        if (lower in setOf(
                "bein sports 1 mena",
                "bein sports 2 mena",
                "bein sports mena",
                "bein sports",
                "bein sport",
                "bein sports hd",
                "bein sports connect",
                "bein sports connect arabia",
                "bein connect",
                "bein connect mena",
                "bein sports arabia",
                "bein sports france",
                "bein sports us",
                "bein sports usa",
                "bein sports en espanol",
                "bein sports australia",
                "tod",
                "tod tv"
            )
        ) {
            return true
        }
        // If it's a beIN channel with NO channel number and NO specific sub-brand (4K, AFC, News), treat as generic
        if ((lower.contains("bein") || lower.contains("be in")) &&
            !Regex("""\b\d+\b""").containsMatchIn(lower) &&
            !lower.contains("4k") &&
            !lower.contains("uhd") &&
            !lower.contains("afc") &&
            !lower.contains("one") &&
            !lower.contains("two") &&
            !lower.contains("three")
        ) {
            return true
        }
        return false
    }

    internal fun isBeinProvidedTournament(tournamentId: String, tournamentName: String = ""): Boolean {
        val lowerName = tournamentName.lowercase(Locale.ROOT)
        if (tournamentId in setOf("botola_pro", "serie_a", "saudi_pro")) return false
        if (lowerName.contains("botola") ||
            lowerName.contains("coupe du tr") ||
            lowerName.contains("serie a") ||
            lowerName.contains("coppa italia") ||
            lowerName.contains("saudi") ||
            lowerName.contains("roshn")
        ) {
            return false
        }
        return true
    }

    private fun isMarqueeMenaMatch(homeTeamName: String, awayTeamName: String): Boolean {
        val combined = "${homeTeamName.lowercase(Locale.ROOT)} ${awayTeamName.lowercase(Locale.ROOT)}"
        val marqueeKeywords = listOf(
            "real madrid", "barcelona", "manchester city", "liverpool", "arsenal",
            "bayern", "paris saint-germain", "psg", "inter", "internazionale",
            "milan", "juventus", "chelsea", "manchester united", "atletico madrid",
            "dortmund", "raja", "wydad", "as far", "berkane", "al ahly", "al hilal", "al nassr"
        )
        return marqueeKeywords.any { combined.contains(it) }
    }

    private fun extractChannelNumberOrDefault(channelLabel: String, defaultNum: Int): Int {
        val withoutRes = channelLabel.lowercase(Locale.ROOT)
            .replace("4k", " ")
            .replace("2160p", " ")
            .replace("1080p", " ")
            .replace("1080i", " ")
            .replace("720p", " ")
            .replace("h265", " ")
            .replace("h264", " ")
        val num = Regex("""\b([1-9]\d?)\b""").find(withoutRes)?.groupValues?.get(1)?.toIntOrNull()
        return num ?: defaultNum
    }

    private fun extractBeinTierOrDefault(channelLabel: String, defaultTier: String): String {
        val lower = channelLabel.lowercase(Locale.ROOT)
        return when {
            lower.contains("4k") || lower.contains("uhd") -> "4K"
            lower.contains("max") -> "Max"
            lower.contains("extra") || lower.contains("xtra") -> "Extra"
            lower.contains("premium") -> "Premium"
            lower.contains("english") || Regex("""\ben\b""").containsMatchIn(lower) -> "English"
            lower.contains("french") || Regex("""\bfr\b""").containsMatchIn(lower) -> "French"
            lower.contains("afc") -> "AFC"
            Regex("""\bhd\b""").containsMatchIn(lower) -> "HD"
            else -> defaultTier
        }
    }

    /**
     * Formats MENA broadcaster channels:
     * - **If beIN Sports provides the game**:
     *   Preserves and displays the name of the channel from the source **EXACTLY as it is** (`trimmed`),
     *   e.g. `"beIN Sports max 5"`, `"beIN Sports HD 2 Max"`, `"beIN Sports Xtra 1"`, `"beIN Sports 1 4K"`, `"beIN Sports 1 HD"`.
     * - **If beIN Sports does NOT provide the game**:
     *   Returns the authentic MENA broadcaster channel name (`AD Sports Premium 1`, `STARZPLAY`,
     *   `Arryadia HD`, `Arryadia TNT`, `Al Aoula HD`, `Tamazight HD`, `SSC 1 HD`, `SSC Extra 1`, `Alkass One HD`, `ON Time Sports 1`, etc.).
     */
    fun formatCanonicalMenaChannelName(
        rawChannel: String,
        defaultChannelNum: Int = 1,
        defaultBeinTier: String = "HD"
    ): String {
        val trimmed = rawChannel.trim()
        if (trimmed.isBlank()) return "beIN Sports $defaultChannelNum $defaultBeinTier"
        val lower = trimmed.lowercase(Locale.ROOT)

        // 1. If beIN Sports provides the game: display the channel name from the source EXACTLY as it is
        if (lower.contains("bein") || lower.contains("be in")) {
            return trimmed
        }

        // 2. Non-beIN MENA Broadcasters — preserve/normalize real channel name for the MENA Zone
        val num = extractChannelNumberOrDefault(trimmed, 1)
        return when {
            lower.contains("arryadia") || lower.contains("riyadia") -> {
                if (lower.contains("tnt")) "Arryadia TNT" else "Arryadia HD"
            }
            lower.contains("al aoula") || lower.contains("aoula") -> "Al Aoula HD"
            lower.contains("tamazight") -> "Tamazight HD"
            lower.contains("maghribia") -> "Al Maghribia"
            lower.contains("snrt") -> "SNRT Live"
            lower.contains("starz") -> "STARZPLAY"
            lower.contains("ad sport") || lower.contains("abu dhabi") -> {
                when {
                    lower.contains("asia") || lower.contains("afc") -> "AD Sports Asia $num"
                    else -> "AD Sports Premium $num"
                }
            }
            lower.contains("thmanyah") -> "Thmanyah Sports $num"
            lower.contains("ssc") -> {
                when {
                    lower.contains("extra") || lower.contains("xtra") -> "SSC Extra $num"
                    lower.contains("4k") || lower.contains("uhd") -> "SSC $num 4K"
                    else -> "SSC $num HD"
                }
            }
            lower.contains("shahid") -> "Shahid VIP"
            lower.contains("alkass") || lower.contains("al kass") || lower.contains("kass") -> {
                val wordNum = when {
                    lower.contains("two") || num == 2 -> "Two"
                    lower.contains("three") || num == 3 -> "Three"
                    lower.contains("four") || num == 4 -> "Four"
                    else -> "One"
                }
                "Alkass $wordNum HD"
            }
            lower.contains("on time") || lower.contains("ontime") -> "ON Time Sports $num"
            lower.contains("dubai sport") -> "Dubai Sports $num"
            lower.contains("sharjah sport") -> "Sharjah Sports"
            lower.contains("kuwait sport") -> "Kuwait Sports"
            lower.contains("oman sport") -> "Oman Sports"
            lower.contains("bahrain sport") -> "Bahrain Sports"
            lower.contains("iraqia") -> "Iraqia Sports"
            lower.contains("watania") -> "El Watania $num"
            else -> trimmed
        }
    }

    private fun isMenaBroadcasterChannel(channelName: String): Boolean {
        val lower = channelName.lowercase(Locale.ROOT)
        return MENA_BROADCASTER_KEYWORDS.any { keyword -> lower.contains(keyword) }
    }

    private fun menaBroadcasterPriorityRank(channelName: String, tournamentId: String = ""): Int {
        val lower = channelName.lowercase(Locale.ROOT)
        // If competition is exclusively on a non-beIN MENA network, prioritize that network first
        if (tournamentId == "serie_a" && (lower.contains("ad sport") || lower.contains("starz"))) return 0
        if (tournamentId == "botola_pro" && (lower.contains("arryadia") || lower.contains("snrt") || lower.contains("al aoula") || lower.contains("tamazight"))) return 0
        if (tournamentId == "saudi_pro" && (lower.contains("ssc") || lower.contains("thmanyah") || lower.contains("shahid"))) return 0

        return when {
            lower.contains("bein") -> 1
            lower.contains("arryadia") || lower.contains("riyadia") -> 2
            lower.contains("snrt") || lower.contains("al aoula") || lower.contains("maghribia") -> 3
            lower.contains("tamazight") -> 4
            lower.contains("ssc") || lower.contains("thmanyah") -> 5
            lower.contains("ad sport") || lower.contains("abu dhabi") || lower.contains("starz") -> 6
            lower.contains("alkass") || lower.contains("al kass") -> 7
            lower.contains("on time") || lower.contains("dubai sport") -> 8
            else -> 99
        }
    }

    /**
     * Authentic beIN Sports MENA & Regional Broadcaster Participation Map:
     *
     * Reflects how **beIN Sports MENA** actually allocates its linear and overflow channels across competitions:
     * - **Flagship Channels (`beIN Sports 1 HD` & `beIN Sports 2 HD`)**:
     *   Premier League top clashes, UEFA Champions League headline fixtures, LaLiga El Clásico / Madrid / Barça.
     * - **`beIN Sports 3 HD`**: Dedicated primary channel for **LaLiga EA Sports** + simultaneous UCL / EPL fixtures.
     * - **`beIN Sports 4 HD`**: Dedicated primary channel for **Ligue 1 McDonald's** + UCL / EPL / LaLiga overflow.
     * - **`beIN Sports 5 HD`**: Dedicated primary channel for **German Bundesliga** + European / CAF overflow.
     * - **`beIN Sports 6 HD`**: Dedicated primary channel for **CAF Champions League / Confederation Cup** & **UEFA Europa League**.
     * - **`beIN Sports 7 HD`, `8 HD`, `9 HD`**: Simultaneous multi-match UEFA Champions League / Europa League matchdays.
     * - **Language Feeds (`beIN Sports 1 English`, `beIN Sports 2 English`, `beIN Sports 1 French`)**: English & French commentary feeds.
     * - **Overflow & Tournament Feeds (`beIN Sports 1 4K`, `beIN Sports Xtra 1..3`, `beIN Sports Max 4..6`, `beIN Sports 1 AFC`)**:
     *   Included as additional selectable options in the match's channel switcher.
     */
    fun getSmartMenaFallbackChannels(
        tournamentId: String,
        tournamentName: String,
        slotIndex: Int = 0,
        isMarquee: Boolean = false,
        homeTeamName: String = "",
        awayTeamName: String = ""
    ): List<String> {
        val lowerName = tournamentName.lowercase(Locale.ROOT)
        val idx = slotIndex.coerceAtLeast(0)

        return when {
            // 1. Botola Pro Inwi & Coupe du Trône (Morocco — SNRT / Arryadia)
            tournamentId == "botola_pro" ||
                lowerName.contains("botola") ||
                lowerName.contains("coupe du tr") ||
                lowerName.contains("throne cup") -> {
                val pool = listOf("Arryadia HD", "Arryadia TNT", "Al Aoula HD", "Tamazight HD")
                val primary = pool[idx % pool.size]
                (listOf(primary) + pool.filter { it != primary } + listOf("SNRT Live")).distinct()
            }

            // 2. Italian Serie A & Coppa Italia (MENA — AD Sports & STARZPLAY)
            tournamentId == "serie_a" ||
                lowerName.contains("serie a") ||
                lowerName.contains("coppa italia") -> {
                val pool = listOf("AD Sports Premium 1", "AD Sports Premium 2", "STARZPLAY")
                val primary = pool[idx % pool.size]
                (listOf(primary) + pool.filter { it != primary }).distinct()
            }

            // 3. Roshn Saudi League & King's Cup (MENA — SSC Sports / Thmanyah)
            tournamentId == "saudi_pro" ||
                lowerName.contains("saudi") ||
                lowerName.contains("roshn") -> {
                val pool = listOf("SSC 1 HD", "SSC Extra 1", "SSC Extra 2", "SSC 2 HD", "Thmanyah Sports 1")
                val primary = pool[idx % pool.size]
                (listOf(primary) + pool.filter { it != primary }).distinct()
            }

            // 4. CAF Champions League & Confederation Cup (beIN Sports 6 HD / 5 HD + terrestrial host broadcasters)
            tournamentId == "caf_cl" ||
                tournamentId == "caf_confed" ||
                lowerName.contains("caf champions") ||
                lowerName.contains("confederation cup") ||
                lowerName.contains("caf ") -> {
                val beinCafPool = listOf(
                    "beIN Sports 6 HD",
                    "beIN Sports 5 HD",
                    "beIN Sports 3 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports Xtra 1"
                )
                val primary = beinCafPool[idx % beinCafPool.size]
                val regionalExtras = buildList {
                    val combinedTeams = "${homeTeamName.lowercase(Locale.ROOT)} ${awayTeamName.lowercase(Locale.ROOT)}"
                    if (combinedTeams.contains("raja") || combinedTeams.contains("wydad") || combinedTeams.contains("far") || combinedTeams.contains("berkane")) {
                        add("Arryadia TNT")
                    }
                    if (combinedTeams.contains("ahly") || combinedTeams.contains("zamalek") || combinedTeams.contains("pyramids")) {
                        add("ON Time Sports 1")
                    }
                    if (isEmpty()) {
                        add("Arryadia TNT")
                    }
                }
                (listOf(primary) + regionalExtras + beinCafPool.filter { it != primary }).distinct()
            }

            // 5. UEFA Champions League (beIN Sports 1 HD .. 8 HD + 1 4K + 1 English + 1 French + Xtra 1)
            tournamentId == "uefa_cl" || lowerName.contains("uefa champions") -> {
                val uclPool = listOf(
                    "beIN Sports 1 HD",
                    "beIN Sports 2 HD",
                    "beIN Sports 3 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports 5 HD",
                    "beIN Sports 6 HD",
                    "beIN Sports 7 HD",
                    "beIN Sports 8 HD",
                    "beIN Sports Xtra 1"
                )
                val primary = uclPool[idx % uclPool.size]
                val next1 = uclPool[(idx + 1) % uclPool.size]
                val next2 = uclPool[(idx + 2) % uclPool.size]
                (listOf(
                    primary,
                    next1,
                    next2,
                    "beIN Sports 1 4K",
                    "beIN Sports 1 English",
                    "beIN Sports 1 French",
                    "beIN Sports Xtra 1"
                ) + uclPool.take(4)).distinct()
            }

            // 6. Spanish LaLiga EA Sports (beIN Sports 3 HD primary + 1 HD / 2 HD for Real Madrid & Barcelona + 4 HD)
            tournamentId == "laliga" || lowerName.contains("la liga") || lowerName.contains("laliga") -> {
                val laligaPool = if (isMarquee) {
                    listOf(
                        "beIN Sports 1 HD",
                        "beIN Sports 3 HD",
                        "beIN Sports 2 HD",
                        "beIN Sports 4 HD",
                        "beIN Sports 1 4K"
                    )
                } else {
                    listOf(
                        "beIN Sports 3 HD",
                        "beIN Sports 1 HD",
                        "beIN Sports 2 HD",
                        "beIN Sports 4 HD",
                        "beIN Sports 5 HD"
                    )
                }
                val primary = laligaPool[idx % laligaPool.size]
                val next1 = laligaPool[(idx + 1) % laligaPool.size]
                (listOf(primary, next1, "beIN Sports 1 HD", "beIN Sports 3 HD", "beIN Sports 1 4K", "beIN Sports 1 English")).distinct()
            }

            // 7. English Premier League (beIN Sports 1 HD & 2 HD primary + 1 English + 3 HD..6 HD for simultaneous 16:00 kickoffs)
            tournamentId == "premier_league" || lowerName.contains("premier league") -> {
                val eplPool = listOf(
                    "beIN Sports 1 HD",
                    "beIN Sports 2 HD",
                    "beIN Sports 3 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports 5 HD",
                    "beIN Sports 6 HD",
                    "beIN Sports Xtra 1"
                )
                val primary = eplPool[idx % eplPool.size]
                val next1 = eplPool[(idx + 1) % eplPool.size]
                (listOf(
                    primary,
                    next1,
                    "beIN Sports 1 English",
                    "beIN Sports 2 English",
                    "beIN Sports 1 4K",
                    "beIN Sports 1 HD",
                    "beIN Sports 2 HD"
                )).distinct()
            }

            // 8. French Ligue 1 McDonald's (beIN Sports 4 HD primary + 2 HD + 1 French + Max 4..6)
            tournamentId == "ligue_1" || lowerName.contains("ligue 1") -> {
                val ligue1Pool = listOf(
                    "beIN Sports 4 HD",
                    "beIN Sports 2 HD",
                    "beIN Sports 5 HD",
                    "beIN Sports 6 HD",
                    "beIN Sports 1 French",
                    "beIN Sports Max 4"
                )
                val primary = ligue1Pool[idx % ligue1Pool.size]
                val next1 = ligue1Pool[(idx + 1) % ligue1Pool.size]
                (listOf(primary, next1, "beIN Sports 1 French", "beIN Sports 4 HD", "beIN Sports Max 4")).distinct()
            }

            // 9. German Bundesliga (beIN Sports 5 HD primary + 6 HD + 4 HD + Xtra 1 + Max 5)
            tournamentId == "bundesliga" || lowerName.contains("bundesliga") -> {
                val bundesPool = listOf(
                    "beIN Sports 5 HD",
                    "beIN Sports 6 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports 7 HD",
                    "beIN Sports Xtra 1",
                    "beIN Sports Max 5"
                )
                val primary = bundesPool[idx % bundesPool.size]
                val next1 = bundesPool[(idx + 1) % bundesPool.size]
                (listOf(primary, next1, "beIN Sports 5 HD", "beIN Sports Xtra 1")).distinct()
            }

            // 10. UEFA Europa League & Conference League (beIN Sports 1 HD .. 8 HD + Xtra 1..2)
            tournamentId == "uefa_el" || lowerName.contains("europa") -> {
                val uelPool = listOf(
                    "beIN Sports 1 HD",
                    "beIN Sports 2 HD",
                    "beIN Sports 3 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports 5 HD",
                    "beIN Sports 6 HD",
                    "beIN Sports 7 HD",
                    "beIN Sports 8 HD",
                    "beIN Sports Xtra 1"
                )
                val primary = uelPool[idx % uelPool.size]
                val next1 = uelPool[(idx + 1) % uelPool.size]
                (listOf(primary, next1, "beIN Sports 1 English", "beIN Sports Xtra 1")).distinct()
            }

            else -> {
                val defaultPool = listOf(
                    "beIN Sports 1 HD",
                    "beIN Sports 2 HD",
                    "beIN Sports 3 HD",
                    "beIN Sports 4 HD",
                    "beIN Sports 1 4K"
                )
                val primary = defaultPool[idx % defaultPool.size]
                val next1 = defaultPool[(idx + 1) % defaultPool.size]
                listOf(primary, next1)
            }
        }
    }

    /**
     * Dedicated Background Polling Pipeline (`pollLiveScoresAndMinutes`):
     * Polls **SportAPI.ai** (`/v1/football/matches/live`, `/v1/football/livescores`, `/v1/football/matches?date={YYYY-MM-DD}`)
     * in parallel with real-time scoreboard deltas and merges live scores, match minute updates (`1H • 38'`, `HT`, `2H • 67'`, `90+3'`, `FT`),
     * half-time/full-time breakdowns, red cards, and goal scorer summaries into the active day's schedule without requiring manual user refresh.
     */
    suspend fun refreshTodayLiveScoresDeltaOnly(
        existingMatches: List<FootballMatch>
    ): List<FootballMatch> = pollLiveScoresAndMinutes(
        dayTab = MatchDayTab.TODAY,
        existingMatches = existingMatches
    )

    /**
     * Returns `true` ONLY when [matches] contains at least one live/halftime match or an upcoming
     * match within the active kickoff window (`nowMs - 3h` .. `nowMs + 15m`), allowing idle
     * schedules to skip upstream polling cleanly to protect API quotas and battery.
     */
    internal fun shouldPollLiveWindow(
        matches: List<FootballMatch>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (matches.isEmpty()) return false
        val windowStartMs = nowMs - 10_800_000L
        val windowEndMs = nowMs + 900_000L
        return matches.any { match ->
            match.status == MatchStatus.LIVE ||
                match.status == MatchStatus.HALFTIME ||
                (match.status == MatchStatus.UPCOMING &&
                    match.kickoffEpochMs in windowStartMs..windowEndMs)
        }
    }

    suspend fun pollLiveScoresAndMinutes(
        dayTab: MatchDayTab,
        existingMatches: List<FootballMatch>
    ): List<FootballMatch> = withContext(Dispatchers.IO) {
        if (existingMatches.isEmpty()) {
            return@withContext fetchMatchesForDay(dayTab = dayTab, forceLiveRefresh = true)
        }

        val nowMs = System.currentTimeMillis()
        if (!shouldPollLiveWindow(existingMatches, nowMs)) {
            return@withContext existingMatches
        }

        val zone = getSelectedCountryZone()
        val seasonMode = getSelectedSeasonTimeMode()
        val manualOffset = if (seasonMode == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else 0
        val effectiveTz = resolveEffectiveUserTimeZone(nowMs)
        val calendar = Calendar.getInstance(effectiveTz)
        calendar.add(Calendar.DAY_OF_YEAR, dayTab.dayOffset)
        val targetDate = calendar.time

        val espnDateStr = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(targetDate)

        val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = effectiveTz
        }.format(targetDate)

        // Edge-First Live Overlay: try Cloudflare Worker /v1/live before fanning out to upstream providers
        if (KickoffEdgeClient.isConfigured()) {
            val edgeLiveMatches = KickoffEdgeClient.fetchLiveDelta(
                okHttpClient = IptvRepository.syncOkHttpClient,
                zone = zone,
                manualOffsetMinutes = manualOffset
            )
            if (edgeLiveMatches != null) {
                val edgeMergedMap = LinkedHashMap<String, FootballMatch>()
                val edgeMergeIndex = MatchMergeIndex()
                for (existing in existingMatches) {
                    val key = findOrBuildMergeKey(
                        edgeMergedMap,
                        existing.homeTeamName,
                        existing.awayTeamName,
                        existing.tournamentId,
                        existing.kickoffTimeFormatted,
                        edgeMergeIndex
                    )
                    edgeMergedMap[key] = existing
                }
                for (liveMatch in edgeLiveMatches) {
                    val key = findOrBuildMergeKey(
                        edgeMergedMap,
                        liveMatch.homeTeamName,
                        liveMatch.awayTeamName,
                        liveMatch.tournamentId,
                        liveMatch.kickoffTimeFormatted,
                        edgeMergeIndex
                    )
                    val existing = edgeMergedMap[key]
                    edgeMergedMap[key] = if (existing == null) {
                        liveMatch
                    } else {
                        val preferEdge = shouldPreferCandidateLiveState(existing = existing, candidate = liveMatch)
                        if (preferEdge) {
                            mergeMatchRecords(primaryLive = liveMatch, badgeAndTvSource = existing)
                        } else {
                            mergeMatchRecords(primaryLive = existing, badgeAndTvSource = liveMatch)
                        }
                    }
                }
                val tvBroadcasts = sportsDbTvCache[isoDateStr]?.second.orEmpty()
                val syncedEdge = edgeMergedMap.values.map { match ->
                    synchronizeElapsedMatchClock(match, dayTab)
                }
                val liveStreamsSnapshot = loadActivePlaylistLiveStreamsSnapshot()
                return@withContext resolveDayMatchesTvChannelsWithMenaPriority(
                    matches = syncedEdge,
                    tvBroadcasts = tvBroadcasts,
                    zone = zone,
                    seasonTimeMode = seasonMode,
                    manualOffsetMinutes = if (seasonMode == SeasonTimeMode.AUTO) manualOffset else null,
                    playlistLiveStreamsSnapshot = liveStreamsSnapshot
                )
            }
        }

        val (sportApiLiveMatches, espnLiveMatches, extraScoreboardMatches, sportsDbDayMatches) = supervisorScope {
            val sportApiLiveDeferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.SPORT_API_AI, nowMs)) {
                    runCatching {
                        val liveFeed = if (dayTab == MatchDayTab.TODAY) {
                            fetchSportApiAiLiveMatches(isoDateStr, dayTab)
                        } else {
                            emptyList()
                        }
                        val dayFeed = fetchSportApiAiDayMatches(isoDateStr, dayTab, forceLiveRefresh = true)
                        // Prefer dedicated live feed entries first, followed by day feed
                        (liveFeed + dayFeed)
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            val espnDeferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.ESPN_SOCCER, nowMs)) {
                    runCatching {
                        ALL_TOURNAMENTS.filter { it.espnSlug.isNotBlank() }.map { tournament ->
                            async {
                                runCatching { fetchEspnLeagueScoreboard(tournament, espnDateStr, isoDateStr, dayTab) }
                                    .getOrDefault(emptyList())
                            }
                        }.awaitAll().flatten()
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            // Zero-Quota Continuous Polling: NEVER call API_FOOTBALL_KEY during routine 30s/180s live score polling;
            // use cached API-Football fixtures if already in memory, plus circuit-gated 365Scores & Football-Data.org.
            val cachedApiFootballMatches = apiFootballDayCache[isoDateStr]?.second.orEmpty()
            val scores365Deferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.SCORES_365, nowMs)) {
                    runCatching { fetch365ScoresDayMatches(dayTab, isoDateStr) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            val footballDataDeferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.FOOTBALL_DATA_ORG, nowMs)) {
                    runCatching { fetchFootballDataOrgDayMatches(isoDateStr, dayTab, forceLiveRefresh = true) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            val sportsDbDeferred = async {
                if (sourceMonitor.isProviderAllowed(KickoffProviderId.THESPORTSDB, nowMs)) {
                    runCatching { fetchTheSportsDbDayMatches(isoDateStr, dayTab, forceLiveRefresh = true) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }

            QuadrupleLiveDelta(
                sportApiMatches = sportApiLiveDeferred.await(),
                espnMatches = espnDeferred.await(),
                apiFootballMatches = cachedApiFootballMatches + scores365Deferred.await() + footballDataDeferred.await(),
                sportsDbMatches = sportsDbDeferred.await()
            )
        }

        val mergedMap = LinkedHashMap<String, FootballMatch>()
        val pollMergeIndex = MatchMergeIndex()
        for (existing in existingMatches) {
            val key = findOrBuildMergeKey(mergedMap, existing.homeTeamName, existing.awayTeamName, existing.tournamentId, existing.kickoffTimeFormatted, pollMergeIndex)
            val prev = mergedMap[key]
            if (prev == null) {
                mergedMap[key] = existing
            } else {
                val preferCandidate = shouldPreferCandidateLiveState(existing = prev, candidate = existing)
                mergedMap[key] = if (preferCandidate) {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = prev)
                } else {
                    mergeMatchRecords(primaryLive = prev, badgeAndTvSource = existing)
                }
            }
        }

        // 1. Merge TheSportsDB updates (preserving existing live status if already live)
        for (tsdbMatch in sportsDbDayMatches) {
            val key = findOrBuildMergeKey(mergedMap, tsdbMatch.homeTeamName, tsdbMatch.awayTeamName, tsdbMatch.tournamentId, tsdbMatch.kickoffTimeFormatted, pollMergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = tsdbMatch
            } else {
                val preferTsdb = shouldPreferCandidateLiveState(existing = existing, candidate = tsdbMatch)
                val primary = if (preferTsdb) tsdbMatch else existing
                mergedMap[key] = mergeMatchRecords(primaryLive = primary, badgeAndTvSource = tsdbMatch)
            }
        }

        // 2. Merge SportAPI.ai real-time live scores & match minutes (guarded via ProviderAuthorityEngine)
        for (sportApiMatch in sportApiLiveMatches) {
            val key = findOrBuildMergeKey(mergedMap, sportApiMatch.homeTeamName, sportApiMatch.awayTeamName, sportApiMatch.tournamentId, sportApiMatch.kickoffTimeFormatted, pollMergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = sportApiMatch
            } else {
                val preferSportApi = ProviderAuthorityEngine.shouldPreferCandidateLiveState(existing = existing, candidate = sportApiMatch)
                mergedMap[key] = if (preferSportApi) {
                    mergeMatchRecords(primaryLive = sportApiMatch, badgeAndTvSource = existing)
                } else {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = sportApiMatch)
                }
            }
        }

        // 3. Supplement with real-time scoreboard deltas (365Scores, Football-Data.org & ESPN)
        for (extraMatch in (extraScoreboardMatches + espnLiveMatches)) {
            val key = findOrBuildMergeKey(mergedMap, extraMatch.homeTeamName, extraMatch.awayTeamName, extraMatch.tournamentId, extraMatch.kickoffTimeFormatted, pollMergeIndex)
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = extraMatch
            } else {
                val preferExtraLive = shouldPreferCandidateLiveState(existing = existing, candidate = extraMatch)
                mergedMap[key] = if (preferExtraLive) {
                    mergeMatchRecords(primaryLive = extraMatch, badgeAndTvSource = existing)
                } else {
                    mergeMatchRecords(primaryLive = existing, badgeAndTvSource = extraMatch)
                }
            }
        }

        val tvBroadcasts = sportsDbTvCache[isoDateStr]?.second.orEmpty()
        val syncedMatches = mergedMap.values.map { match ->
            synchronizeElapsedMatchClock(match, dayTab)
        }
        val liveStreamsSnapshot = loadActivePlaylistLiveStreamsSnapshot()
        resolveDayMatchesTvChannelsWithMenaPriority(
            matches = syncedMatches,
            tvBroadcasts = tvBroadcasts,
            zone = getSelectedCountryZone(),
            seasonTimeMode = getSelectedSeasonTimeMode(),
            manualOffsetMinutes = if (getSelectedSeasonTimeMode() == SeasonTimeMode.AUTO) getManualTimeOffsetMinutes() else null,
            playlistLiveStreamsSnapshot = liveStreamsSnapshot
        )
    }

    private data class QuadrupleLiveDelta(
        val sportApiMatches: List<FootballMatch>,
        val espnMatches: List<FootballMatch>,
        val apiFootballMatches: List<FootballMatch>,
        val sportsDbMatches: List<FootballMatch>
    )

    internal fun deduplicateMatchesByCanonicalTeams(matches: List<FootballMatch>): List<FootballMatch> {
        val mergedMap = LinkedHashMap<String, FootballMatch>()
        val dedupIndex = MatchMergeIndex()
        for (match in matches) {
            val key = findOrBuildMergeKey(mergedMap, match.homeTeamName, match.awayTeamName, match.tournamentId, match.kickoffTimeFormatted, dedupIndex)
            val prev = mergedMap[key]
            if (prev == null) {
                mergedMap[key] = match
            } else {
                val preferCandidate = shouldPreferCandidateLiveState(existing = prev, candidate = match)
                mergedMap[key] = if (preferCandidate) {
                    mergeMatchRecords(primaryLive = match, badgeAndTvSource = prev)
                } else {
                    mergeMatchRecords(primaryLive = prev, badgeAndTvSource = match)
                }
            }
        }
        return mergedMap.values.toList()
    }

    /**
     * Synchronizes the match's epoch-anchored local clock in [MatchClockEngine] and ensures that if a match
     * on `TODAY` is marked `LIVE` by an upstream feed without an explicit minute integer (e.g. raw badge `"LIVE"`,
     * `"1H"`, or `"2H"`), its elapsed minute clock is anchored within the verified period while respecting
     * strict horizon guards (never fabricating `"HT"` or `"FT"` transitions locally without provider confirmation).
     */
    internal fun synchronizeElapsedMatchClock(
        match: FootballMatch,
        dayTab: MatchDayTab
    ): FootballMatch {
        if (dayTab != MatchDayTab.TODAY) {
            return match
        }
        if (match.status == MatchStatus.HALFTIME || match.status == MatchStatus.FINISHED) {
            MatchClockEngine.registerOrUpdateAnchor(match)
            return match
        }
        if (match.status != MatchStatus.LIVE) {
            return match
        }
        val badge = match.liveMinuteOrBadge.trim()
        // If the API already supplied an explicit minute (e.g., "1H • 38'", "67'", "90+3'"), register anchor & keep it
        if (badge.contains("'") && badge.any { it.isDigit() }) {
            MatchClockEngine.registerOrUpdateAnchor(match)
            return match
        }
        if (badge.equals("HT", ignoreCase = true)) {
            val htMatch = match.copy(status = MatchStatus.HALFTIME, liveMinuteOrBadge = "HT")
            MatchClockEngine.registerOrUpdateAnchor(htMatch)
            return htMatch
        }

        val refTime = match.referenceMoroccoTime.ifBlank { match.kickoffTimeFormatted }.trim()
        val parts = refTime.split(":")
        if (parts.size < 2) {
            MatchClockEngine.registerOrUpdateAnchor(match)
            return match
        }
        val koHour = parts[0].filter { it.isDigit() }.toIntOrNull() ?: return match
        val koMin = parts[1].take(2).filter { it.isDigit() }.toIntOrNull() ?: return match

        val moroccoNowTz = KickoffTimeEngine.buildFixedOffsetTimeZone(
            KickoffTimeEngine.resolveOffsetMillis("Africa/Casablanca", System.currentTimeMillis()),
            "Africa/Casablanca"
        )
        val nowCal = Calendar.getInstance(moroccoNowTz)
        val nowTotalMin = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
        val koTotalMin = koHour * 60 + koMin
        val elapsedSinceKo = nowTotalMin - koTotalMin

        if (elapsedSinceKo < 0 || elapsedSinceKo > 140) {
            MatchClockEngine.registerOrUpdateAnchor(match)
            return match
        }

        val isExplicitSecondHalf = badge.contains("2H", ignoreCase = true)
        val computedBadge = if (isExplicitSecondHalf) {
            // Provider verified 2nd Half: never fabricate FT locally; transition to 90+X' stoppage past 90'
            val estSecondHalfMin = if (elapsedSinceKo >= 60) {
                45 + (elapsedSinceKo - 60)
            } else {
                (45 + elapsedSinceKo.coerceAtLeast(1)).coerceAtMost(90)
            }
            if (estSecondHalfMin <= 90) {
                "2H • ${estSecondHalfMin.coerceIn(46, 90)}'"
            } else {
                val added = (estSecondHalfMin - 90).coerceIn(1, 12)
                "2H • 90+${added}'"
            }
        } else {
            // Provider verified 1st Half or generic LIVE: never fabricate HT locally; hold in 45+X' stoppage past 45'
            if (elapsedSinceKo <= 45) {
                "1H • ${elapsedSinceKo.coerceAtLeast(1)}'"
            } else {
                val added = (elapsedSinceKo - 45).coerceIn(1, 12)
                "1H • 45+${added}'"
            }
        }

        val updatedMatch = match.copy(
            status = MatchStatus.LIVE,
            liveMinuteOrBadge = computedBadge
        )
        MatchClockEngine.registerOrUpdateAnchor(updatedMatch)
        return updatedMatch
    }

    /**
     * Queries SportAPI.ai's dedicated real-time live/in-play endpoints:
     * - `GET https://sportapi.ai/api/v1/football/matches/live`
     * - `GET https://sportapi.ai/api/v1/football/livescores`
     * - `GET https://sportapi.ai/api/v1/football/matches?date={YYYY-MM-DD}&live=true`
     */
    private fun fetchSportApiAiLiveMatches(
        isoDate: String,
        dayTab: MatchDayTab
    ): List<FootballMatch> {
        if (!isSportApiKeyConfigured()) return emptyList()
        if (sportApiDailyCounter.get() >= SPORTAPI_MAX_REQ_PER_DAY) return emptyList()

        val liveEndpoints = listOf(
            "$SPORTAPI_BASE_URL/v1/football/matches/live",
            "$SPORTAPI_BASE_URL/v1/football/livescores",
            "$SPORTAPI_BASE_URL/v1/football/matches?date=$isoDate&live=true",
            "$SPORTAPI_BASE_URL/football/matches/live"
        )

        for (endpoint in liveEndpoints) {
            try {
                val url = endpoint.toHttpUrlOrNull() ?: continue
                val request = Request.Builder()
                    .url(url)
                    .header("X-Api-Key", resolveSportApiKey())
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .build()

                sportApiDailyCounter.incrementAndGet()
                httpClient.newCall(request).execute().use { response ->
                    val remaining = (SPORTAPI_MAX_REQ_PER_DAY - sportApiDailyCounter.get()).coerceAtLeast(0)
                    sourceMonitor.recordRuntimeResponse(
                        provider = KickoffProviderId.SPORT_API_AI,
                        httpCode = response.code,
                        remainingQuota = remaining
                    )
                    if (!response.isSuccessful) return@use
                    val body = response.body?.string() ?: return@use
                    val parsed = parseSportApiAiMatchesJson(body, dayTab, expectedIsoDate = isoDate)
                    if (parsed.isNotEmpty()) {
                        return parsed
                    }
                }
            } catch (_: Exception) {
                // Proceed to next candidate path
            }
        }
        return emptyList()
    }

    /**
     * API #1: SportAPI.ai (`https://sportapi.ai/api`)
     * - Primary for Live Scores, Real-Time Match Status (`1H`, `HT`, `2H`, `FT`) & Fixtures.
     * - Headers: `X-Api-Key: BuildConfig.SPORTAPI_AI_KEY` and `Accept: application/json`.
     * - Rate Limit Management: 2,000 requests/day. Uses a 25-second cache during active live polling and 10-minute cache for non-live tabs.
     */
    private fun fetchSportApiAiDayMatches(
        isoDate: String,
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean
    ): List<FootballMatch> {
        if (!isSportApiKeyConfigured()) return emptyList()
        if (sportApiDailyCounter.get() >= SPORTAPI_MAX_REQ_PER_DAY) {
            return sportApiDayCache[isoDate]?.second ?: emptyList()
        }

        val now = System.currentTimeMillis()
        val cached = sportApiDayCache[isoDate]
        val cacheTtlMs = when {
            forceLiveRefresh -> 25_000L
            dayTab == MatchDayTab.TODAY -> 45_000L
            else -> 10 * 60_000L
        }
        if (cached != null && (now - cached.first) < cacheTtlMs && cached.second.isNotEmpty()) {
            return cached.second
        }

        val candidatePaths = listOf(
            "$SPORTAPI_BASE_URL/v1/football/matches?date=$isoDate",
            "$SPORTAPI_BASE_URL/football/matches?date=$isoDate",
            "$SPORTAPI_BASE_URL/matches?date=$isoDate&sport=football"
        )

        for (endpoint in candidatePaths) {
            try {
                val url = endpoint.toHttpUrlOrNull() ?: continue
                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("X-Api-Key", resolveSportApiKey())
                    .header("Accept", "application/json")
                if (forceLiveRefresh) {
                    requestBuilder.header("Cache-Control", "no-cache")
                }

                sportApiDailyCounter.incrementAndGet()
                httpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val remaining = (SPORTAPI_MAX_REQ_PER_DAY - sportApiDailyCounter.get()).coerceAtLeast(0)
                    sourceMonitor.recordRuntimeResponse(
                        provider = KickoffProviderId.SPORT_API_AI,
                        httpCode = response.code,
                        remainingQuota = remaining
                    )
                    if (!response.isSuccessful) return@use
                    val body = response.body?.string() ?: return@use
                    val parsed = parseSportApiAiMatchesJson(body, dayTab, expectedIsoDate = isoDate)
                        .filter { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS }
                    if (parsed.isNotEmpty()) {
                        sportApiDayCache[isoDate] = now to parsed
                        return parsed
                    }
                }
            } catch (_: Exception) {
                // Continue to fallback path or allow TheSportsDB to populate seamlessly
            }
        }

        return cached?.second?.filter { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS } ?: emptyList()
    }

    internal fun parseSportApiAiMatchesJson(
        rawJson: String,
        dayTab: MatchDayTab,
        expectedIsoDate: String? = null
    ): List<FootballMatch> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return emptyList()

        val rootObj = if (trimmed.startsWith("{")) JSONObject(trimmed) else null
        val matchesArray: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            rootObj != null -> {
                rootObj.optJSONArray("data")
                    ?: rootObj.optJSONArray("matches")
                    ?: rootObj.optJSONArray("fixtures")
                    ?: rootObj.optJSONArray("events")
                    ?: rootObj.optJSONArray("response")
                    ?: return emptyList()
            }
            else -> return emptyList()
        }

        val results = mutableListOf<FootballMatch>()
        for (i in 0 until matchesArray.length()) {
            val item = matchesArray.optJSONObject(i) ?: continue

            val leagueObj = item.optJSONObject("league")
                ?: item.optJSONObject("tournament")
                ?: item.optJSONObject("competition")
            val leagueName = leagueObj?.optString("name", "")
                ?.ifBlank { item.optString("league_name", item.optString("tournament_name", "")) }
                ?: item.optString("league_name", "")
            val countryName = leagueObj?.optString("country", "")
                ?.ifBlank { item.optString("country", "") }
                ?: ""
            val combinedLeagueQuery = "$countryName $leagueName".trim()

            val matchedTournament = matchTournamentCatalog(combinedLeagueQuery)
                ?.takeIf { it.tournamentId in APPROVED_TIER_1_TOURNAMENT_IDS }
                ?: continue

            val homeObj = item.optJSONObject("home_team")
                ?: item.optJSONObject("homeTeam")
                ?: item.optJSONObject("teams")?.optJSONObject("home")
            val awayObj = item.optJSONObject("away_team")
                ?: item.optJSONObject("awayTeam")
                ?: item.optJSONObject("teams")?.optJSONObject("away")

            val rawHomeName = (homeObj?.optString("name", "") ?: item.optString("home_name", "")).trim()
            val rawAwayName = (awayObj?.optString("name", "") ?: item.optString("away_name", "")).trim()
            val roundOrStage = leagueObj?.optString("round", item.optString("round", "")).orEmpty()
            if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, combinedLeagueQuery, roundOrStage)) continue

            val homeName = canonicalizeDisplayTeamName(rawHomeName)
            val awayName = canonicalizeDisplayTeamName(rawAwayName)
            if (homeName.isBlank() || awayName.isBlank()) continue
            if (!isValidFixtureForTournament(matchedTournament, homeName, awayName, countryName, combinedLeagueQuery, roundOrStage)) continue
            if (!passesInternationalQualificationFilter(matchedTournament, homeName, awayName)) continue

            val homeBadge = resolveFallbackClubCrestPngUrl(
                homeName,
                homeObj?.optString("logo", homeObj.optString("badge", "")) ?: ""
            )
            val awayBadge = resolveFallbackClubCrestPngUrl(
                awayName,
                awayObj?.optString("logo", awayObj.optString("badge", "")) ?: ""
            )

            val statusObj = item.optJSONObject("status")
            val rawStatusCode = (
                statusObj?.optString("short", statusObj.optString("code", statusObj.optString("type", "")))
                    ?: item.optString("status_short", item.optString("status", "NS"))
                ).trim()

            val minuteVal = statusObj?.optInt("elapsed", statusObj.optInt("minute", 0))
                ?.takeIf { it > 0 }
                ?: item.optInt("minute", item.optInt("elapsed", 0))

            val extraMinuteVal = statusObj?.optInt("extra", statusObj.optInt("extra_minute", statusObj.optInt("added_time", 0)))
                ?.takeIf { it > 0 }
                ?: item.optInt("extra_minute", item.optInt("added_time", 0))

            val startIso = item.optString("start_time", item.optString("date", item.optString("kickoff", "")))
            if (!doesEventMatchExpectedIsoDate(startIso, expectedIsoDate)) continue
            val kickoffTime = formatIsoToMoroccoTime(startIso)
            val kickoffEpochMs = parseIsoToEpochMs(startIso, dayTab, kickoffTime)

            val (matchStatus, liveBadge) = parseLiveStatusAndMinuteBadge(
                rawStatus = rawStatusCode,
                minute = minuteVal,
                extraMinute = extraMinuteVal,
                kickoffTime = kickoffTime
            )

            val scoresObj = item.optJSONObject("scores")
                ?: item.optJSONObject("score")
                ?: item.optJSONObject("goals")
            val homeScore = if (matchStatus == MatchStatus.UPCOMING) {
                null
            } else {
                scoresObj?.optInt("home", -1)?.takeIf { it >= 0 }
                    ?: homeObj?.optInt("score", -1)?.takeIf { it >= 0 }
                    ?: item.optString("home_score", "").toIntOrNull()
            }
            val awayScore = if (matchStatus == MatchStatus.UPCOMING) {
                null
            } else {
                scoresObj?.optInt("away", -1)?.takeIf { it >= 0 }
                    ?: awayObj?.optInt("score", -1)?.takeIf { it >= 0 }
                    ?: item.optString("away_score", "").toIntOrNull()
            }

            // Extract real Half-Time score if present in SportAPI.ai payload
            val htObj = scoresObj?.optJSONObject("halftime") ?: scoresObj?.optJSONObject("ht")
            val htScoreStr = when {
                htObj != null -> {
                    val hHt = htObj.optInt("home", -1)
                    val aHt = htObj.optInt("away", -1)
                    if (hHt >= 0 && aHt >= 0) "$hHt - $aHt" else null
                }
                scoresObj?.optString("ht", "")?.contains("-") == true ->
                    scoresObj.optString("ht").replace("-", " - ").replace(Regex("\\s+"), " ").trim()
                item.optString("ht_score", "").contains("-") ->
                    item.optString("ht_score").replace("-", " - ").replace(Regex("\\s+"), " ").trim()
                else -> null
            }

            val homeRedCards = homeObj?.optInt("red_cards", 0)
                ?: item.optJSONObject("cards")?.optJSONObject("home")?.optInt("red", 0)
                ?: 0
            val awayRedCards = awayObj?.optInt("red_cards", 0)
                ?: item.optJSONObject("cards")?.optJSONObject("away")?.optInt("red", 0)
                ?: 0

            val goalScorersList = mutableListOf<String>()
            val eventsArr = item.optJSONArray("events") ?: item.optJSONArray("goals_list")
            if (eventsArr != null) {
                for (eIdx in 0 until eventsArr.length()) {
                    val ev = eventsArr.optJSONObject(eIdx) ?: continue
                    val type = ev.optString("type", "").lowercase(Locale.ROOT)
                    if (type.contains("goal")) {
                        val player = ev.optString("player", ev.optJSONObject("player")?.optString("name", "").orEmpty()).trim()
                        val min = ev.optString("minute", ev.optString("time", "")).trim()
                        if (player.isNotBlank()) {
                            goalScorersList.add(if (min.isNotBlank()) "$player ${min.trimEnd('\'')}'" else player)
                        }
                    }
                }
            }

            val isMarquee = isMarqueeMenaMatch(homeName, awayName)
            val smartFallbacks = getSmartMenaFallbackChannels(
                tournamentId = matchedTournament.tournamentId,
                tournamentName = matchedTournament.name,
                slotIndex = i,
                isMarquee = isMarquee,
                homeTeamName = homeName,
                awayTeamName = awayName
            )
            val rawTvChannelList = buildList {
                add(item.optString("tv_channel", ""))
                add(item.optString("broadcast", ""))
                add(item.optString("tv_channels", ""))
                val channelsArr = item.optJSONArray("channels") ?: item.optJSONArray("broadcasters") ?: item.optJSONArray("tv_stations")
                if (channelsArr != null) {
                    for (cIdx in 0 until channelsArr.length()) {
                        val cObj = channelsArr.optJSONObject(cIdx)
                        if (cObj != null) {
                            add(cObj.optString("name", cObj.optString("channel", cObj.optString("tv_name", ""))))
                        } else {
                            add(channelsArr.optString(cIdx, ""))
                        }
                    }
                }
            }
            val upstreamMenaChannels = rawTvChannelList
                .flatMap { it.split(",", ";", "/", "|") }
                .map { it.trim() }
                .filter { it.isNotBlank() && isMenaBroadcasterChannel(it) && !isGenericPlaceholderMenaChannel(it) }
                .map {
                    formatCanonicalMenaChannelName(
                        rawChannel = it,
                        defaultChannelNum = (i % 9) + 1,
                        defaultBeinTier = "HD"
                    )
                }

            val combinedMenaChannels = deduplicateMenaChannelOptions(upstreamMenaChannels + smartFallbacks)
            val primaryChannel = combinedMenaChannels.firstOrNull() ?: matchedTournament.defaultBeinPool.first()

            results.add(
                FootballMatch(
                    matchId = "sportapi_${item.optString("id", "$i")}",
                    tournamentId = matchedTournament.tournamentId,
                    tournamentName = matchedTournament.name,
                    tournamentRegion = matchedTournament.countryOrRegion,
                    dayTab = dayTab,
                    kickoffTimeFormatted = kickoffTime,
                    kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                    status = matchStatus,
                    liveMinuteOrBadge = liveBadge,
                    homeTeamId = "sportapi_${homeObj?.optString("id", homeName) ?: homeName}",
                    homeTeamName = homeName,
                    homeTeamBadge = homeBadge,
                    homeScore = homeScore,
                    awayTeamId = "sportapi_${awayObj?.optString("id", awayName) ?: awayName}",
                    awayTeamName = awayName,
                    awayTeamBadge = awayBadge,
                    awayScore = awayScore,
                    stadiumName = item.optJSONObject("venue")?.optString("name", "Main Stadium")
                        ?: item.optString("venue", "Main Stadium").ifBlank { "Main Stadium" },
                    cityName = item.optJSONObject("venue")?.optString("city", matchedTournament.countryOrRegion)
                        ?: matchedTournament.countryOrRegion,
                    beinChannel = primaryChannel,
                    beinChannelNumberHint = extractBeinHint(primaryChannel),
                    menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                    fallbackMenaChannels = combinedMenaChannels.drop(1),
                    sourceTvChannels = upstreamMenaChannels,
                    stageOrRound = "${matchedTournament.name} • SportAPI.ai Live",
                    halfTimeScore = htScoreStr,
                    fullTimeScore = if (matchStatus == MatchStatus.FINISHED && homeScore != null && awayScore != null) {
                        "$homeScore - $awayScore"
                    } else null,
                    homeRedCards = homeRedCards,
                    awayRedCards = awayRedCards,
                    goalScorersSummary = goalScorersList.take(4).joinToString(", ").ifBlank { null },
                    kickoffEpochMs = kickoffEpochMs
                )
            )
        }
        return results
    }

    /**
     * Parses SportAPI.ai / TheSportsDB status codes into `MatchStatus` and formatted badge (`1H`, `HT`, `2H`, `FT`, or minute clock).
     */
    internal fun parseLiveStatusAndMinuteBadge(
        rawStatus: String,
        minute: Int,
        kickoffTime: String,
        extraMinute: Int = 0
    ): Pair<MatchStatus, String> {
        val upper = rawStatus.uppercase(Locale.ROOT).trim()
        val minuteStr = when {
            minute > 0 && extraMinute > 0 -> "${minute}+${extraMinute}'"
            minute > 0 -> "${minute}'"
            else -> ""
        }
        return when {
            upper == "HT" || upper.contains("HALF TIME") || upper == "HALFTIME" ->
                MatchStatus.HALFTIME to "HT"

            upper == "1H" || upper.contains("1ST") || upper == "FIRST_HALF" ->
                MatchStatus.LIVE to (if (minuteStr.isNotBlank()) "1H • $minuteStr" else "1H")

            upper == "2H" || upper.contains("2ND") || upper == "SECOND_HALF" ->
                MatchStatus.LIVE to (if (minuteStr.isNotBlank()) "2H • $minuteStr" else "2H")

            upper == "LIVE" || upper == "INPLAY" || upper == "IN_PLAY" || upper == "ET" || upper == "PEN" -> {
                val periodPrefix = when {
                    upper == "ET" -> "ET • "
                    upper == "PEN" -> "PEN • "
                    minute in 1..45 -> "1H • "
                    minute > 45 -> "2H • "
                    else -> ""
                }
                MatchStatus.LIVE to (if (minuteStr.isNotBlank()) "$periodPrefix$minuteStr" else upper)
            }

            upper == "FT" || upper == "AET" || upper == "AP" || upper.contains("FINISH") || upper.contains("ENDED") ->
                MatchStatus.FINISHED to "FT"

            upper == "PST" || upper.contains("POSTPON") ->
                MatchStatus.POSTPONED to "PST"

            upper == "SUSP" || upper == "INT" || upper == "ABD" || upper.contains("SUSPEND") || upper.contains("INTERRUPT") ->
                MatchStatus.SUSPENDED to "SUSP"

            upper == "CANC" || upper.contains("CANCEL") || upper.contains("ABANDON") ->
                MatchStatus.CANCELLED to "CANC"

            else -> MatchStatus.UPCOMING to kickoffTime
        }
    }

    /**
     * API #2: TheSportsDB Free v1 API (`https://www.thesportsdb.com/api/v1/json/123`)
     * Endpoint 1: Daily Soccer Events (`GET /eventsday.php?d={YYYY-MM-DD}&s=Soccer`)
     */
    private fun fetchTheSportsDbDayMatches(
        isoDate: String,
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> {
        val now = System.currentTimeMillis()
        val cached = sportsDbEventsCache[isoDate]
        val ttl = if (forceLiveRefresh) 55_000L else 5 * 60_000L
        if (cached != null && (now - cached.first) < ttl && cached.second.isNotEmpty()) {
            return cached.second
        }
        if (!canAcquireSportsDbPermit()) {
            return cached?.second ?: emptyList()
        }

        return try {
            val url = "$THESPORTSDB_BASE_URL/eventsday.php".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("d", isoDate)
                ?.addQueryParameter("s", "Soccer")
                ?.build() ?: return emptyList()

            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                sourceMonitor.recordRuntimeResponse(
                    provider = KickoffProviderId.THESPORTSDB,
                    httpCode = response.code
                )
                if (!response.isSuccessful) return cached?.second ?: emptyList()
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val parsed = parseTheSportsDbEventsJson(body, dayTab, expectedIsoDate = isoDate)
                if (parsed.isNotEmpty()) {
                    sportsDbEventsCache[isoDate] = now to parsed
                }
                parsed
            }
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    /**
     * API #2: TheSportsDB Free v1 API (`https://www.thesportsdb.com/api/v1/json/123`)
     * Endpoint 2: Specific League Events (e.g., Moroccan Botola Pro `4520`)
     * `GET /eventsday.php?d={YYYY-MM-DD}&l={idLeague}`
     */
    private fun fetchTheSportsDbLeagueEvents(
        isoDate: String,
        idLeague: String,
        dayTab: MatchDayTab
    ): List<FootballMatch> {
        val cacheKey = "${isoDate}_L_${idLeague}"
        val now = System.currentTimeMillis()
        val cached = sportsDbEventsCache[cacheKey]
        if (cached != null && (now - cached.first) < 5 * 60_000L) {
            return cached.second
        }
        if (!canAcquireSportsDbPermit()) {
            return cached?.second ?: emptyList()
        }

        return try {
            val url = "$THESPORTSDB_BASE_URL/eventsday.php".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("d", isoDate)
                ?.addQueryParameter("l", idLeague)
                ?.build() ?: return emptyList()

            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return cached?.second ?: emptyList()
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val parsed = parseTheSportsDbEventsJson(
                    body = body,
                    dayTab = dayTab,
                    forcedLeagueId = idLeague,
                    expectedIsoDate = isoDate
                )
                sportsDbEventsCache[cacheKey] = now to parsed
                parsed
            }
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    internal fun parseTheSportsDbEventsJson(
        body: String,
        dayTab: MatchDayTab,
        forcedLeagueId: String? = null,
        expectedIsoDate: String? = null
    ): List<FootballMatch> {
        val root = JSONObject(body)
        val events = root.optJSONArray("events") ?: return emptyList()
        val list = mutableListOf<FootballMatch>()

        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val idEvent = ev.optString("idEvent", "")
            val rawEventLeagueId = ev.optString("idLeague", "").takeIf { it != "null" }.orEmpty().trim()
            val leagueName = ev.optString("strLeague", "").takeIf { it != "null" }.orEmpty().trim()
            val strCountry = ev.optString("strCountry", "").takeIf { it != "null" }.orEmpty().trim()
            val roundNum = ev.optString("intRound", "").takeIf { it != "null" }.orEmpty().trim()
            val combinedLeagueQuery = "$strCountry $leagueName".trim()

            if (forcedLeagueId != null) {
                if (rawEventLeagueId.isNotBlank() && rawEventLeagueId != forcedLeagueId) {
                    continue
                }
                if (rawEventLeagueId.isBlank() &&
                    combinedLeagueQuery.isNotBlank() &&
                    matchTournamentCatalog(combinedLeagueQuery)?.sportsDbLeagueId != forcedLeagueId
                ) {
                    continue
                }
            }
            val idLeague = rawEventLeagueId.ifBlank { forcedLeagueId.orEmpty() }

            val rawHomeName = ev.optString("strHomeTeam", "").trim()
            val rawAwayName = ev.optString("strAwayTeam", "").trim()
            if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, combinedLeagueQuery, roundNum)) continue

            val matchedTournament = matchTournamentBySportsDbIdOrName(idLeague, combinedLeagueQuery) ?: continue

            val homeName = canonicalizeDisplayTeamName(rawHomeName)
            val awayName = canonicalizeDisplayTeamName(rawAwayName)
            if (homeName.isBlank() || awayName.isBlank()) continue
            if (!isValidFixtureForTournament(matchedTournament, homeName, awayName, strCountry, combinedLeagueQuery, roundNum)) continue
            if (!passesInternationalQualificationFilter(matchedTournament, homeName, awayName)) continue

            val timestampRaw = ev.optString("strTimestamp", "").trim()
            val dateEventRaw = ev.optString("dateEvent", "").trim()
            val strTimeRaw = ev.optString("strTime", "20:00:00").trim()
            val rawIsoForEpoch = when {
                timestampRaw.isNotBlank() && timestampRaw != "null" -> timestampRaw
                dateEventRaw.isNotBlank() && dateEventRaw != "null" && strTimeRaw.isNotBlank() && strTimeRaw != "null" ->
                    "${dateEventRaw}T${strTimeRaw.take(8)}Z"
                else -> ""
            }
            if (!doesEventMatchExpectedIsoDate(rawIsoForEpoch, expectedIsoDate, dateEventRaw)) continue
            val timeRaw = when {
                rawIsoForEpoch.isNotBlank() -> formatIsoToMoroccoTime(rawIsoForEpoch)
                else -> strTimeRaw.take(5).ifBlank { "20:00" }
            }
            val kickoffEpochMs = parseIsoToEpochMs(rawIsoForEpoch, dayTab, timeRaw)
            val venue = ev.optString("strVenue", "").takeIf { it.isNotBlank() && it != "null" } ?: "Main Stadium"
            val city = ev.optString("strCity", matchedTournament.countryOrRegion)
                .takeIf { it.isNotBlank() && it != "null" } ?: matchedTournament.countryOrRegion

            // Append `/tiny` to strHomeTeamBadge and strAwayTeamBadge for fast mobile rendering
            val homeBadge = resolveFallbackClubCrestPngUrl(
                homeName,
                toTinySportsDbBadgeUrl(ev.optString("strHomeTeamBadge", ev.optString("strBadge", "")))
            )
            val awayBadge = resolveFallbackClubCrestPngUrl(
                awayName,
                toTinySportsDbBadgeUrl(ev.optString("strAwayTeamBadge", ""))
            )

            val rawHomeScore = ev.optString("intHomeScore", "").takeIf { it != "null" }?.toIntOrNull()
            val rawAwayScore = ev.optString("intAwayScore", "").takeIf { it != "null" }?.toIntOrNull()
            val statusRaw = ev.optString("strStatus", "").takeIf { it != "null" }.orEmpty().trim()

            val isNotStarted = statusRaw.equals("NS", ignoreCase = true) ||
                statusRaw.contains("Not Started", ignoreCase = true) ||
                statusRaw.contains("Postponed", ignoreCase = true) ||
                statusRaw.contains("Suspended", ignoreCase = true) ||
                statusRaw.contains("Cancelled", ignoreCase = true) ||
                statusRaw.contains("Abandoned", ignoreCase = true)

            val (status, badgeText) = when {
                statusRaw.contains("Postpon", true) || statusRaw.contains("Suspend", true) || statusRaw.equals("PST", true) || statusRaw.equals("SUSP", true) ->
                    MatchStatus.POSTPONED to "PST"
                statusRaw.contains("Cancel", true) || statusRaw.contains("Abandon", true) || statusRaw.equals("CANC", true) || statusRaw.equals("ABD", true) ->
                    MatchStatus.CANCELLED to "CANC"
                statusRaw.contains("FT", true) || statusRaw.contains("Finished", true) || statusRaw.contains("AET", true) || statusRaw.contains("Pen", true) ->
                    MatchStatus.FINISHED to "FT"
                statusRaw.contains("HT", true) || statusRaw.contains("Halftime", true) ->
                    MatchStatus.HALFTIME to "HT"
                statusRaw.contains("1H", true) ->
                    MatchStatus.LIVE to "1H"
                statusRaw.contains("2H", true) ->
                    MatchStatus.LIVE to "2H"
                statusRaw.contains("Live", true) || statusRaw.contains("In Play", true) ->
                    MatchStatus.LIVE to "LIVE"
                !isNotStarted && rawHomeScore != null && rawAwayScore != null && (dayTab == MatchDayTab.YESTERDAY || dayTab == MatchDayTab.TODAY) ->
                    MatchStatus.FINISHED to "FT"
                else ->
                    MatchStatus.UPCOMING to timeRaw
            }

            val homeScore = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else rawHomeScore
            val awayScore = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else rawAwayScore

            val isMarquee = isMarqueeMenaMatch(homeName, awayName)
            val smartFallbacks = getSmartMenaFallbackChannels(
                tournamentId = matchedTournament.tournamentId,
                tournamentName = matchedTournament.name,
                slotIndex = i,
                isMarquee = isMarquee,
                homeTeamName = homeName,
                awayTeamName = awayName
            )
            val strTvStation = ev.optString("strTVStation", "").takeIf { it != "null" }.orEmpty()
            val eventLevelMenaChannels = strTvStation
                .split(",", ";", "/")
                .map { it.trim() }
                .filter { it.isNotBlank() && isMenaBroadcasterChannel(it) }
                .map {
                    formatCanonicalMenaChannelName(
                        rawChannel = it,
                        defaultChannelNum = (i % 9) + 1,
                        defaultBeinTier = if (isMarquee && i == 0) "4K" else "Max"
                    )
                }

            val combinedMenaChannels = deduplicateMenaChannelOptions(eventLevelMenaChannels + smartFallbacks)
            val primaryChannel = combinedMenaChannels.firstOrNull()
                ?: matchedTournament.defaultBeinPool[i % matchedTournament.defaultBeinPool.size]

            list.add(
                FootballMatch(
                    matchId = "tsdb_${idEvent.ifBlank { "$i" }}",
                    tournamentId = matchedTournament.tournamentId,
                    tournamentName = matchedTournament.name,
                    tournamentRegion = matchedTournament.countryOrRegion,
                    dayTab = dayTab,
                    kickoffTimeFormatted = timeRaw,
                    kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                    status = status,
                    liveMinuteOrBadge = badgeText,
                    homeTeamId = "tsdb_${ev.optString("idHomeTeam", homeName)}",
                    homeTeamName = homeName,
                    homeTeamBadge = homeBadge,
                    homeScore = homeScore,
                    awayTeamId = "tsdb_${ev.optString("idAwayTeam", awayName)}",
                    awayTeamName = awayName,
                    awayTeamBadge = awayBadge,
                    awayScore = awayScore,
                    stadiumName = venue,
                    cityName = city,
                    beinChannel = primaryChannel,
                    beinChannelNumberHint = extractBeinHint(primaryChannel),
                    menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                    fallbackMenaChannels = combinedMenaChannels.drop(1),
                    sourceTvChannels = eventLevelMenaChannels,
                    stageOrRound = if (roundNum.isNotBlank()) "Matchday $roundNum" else matchedTournament.name,
                    sportsDbEventId = idEvent,
                    fullTimeScore = if (status == MatchStatus.FINISHED && homeScore != null && awayScore != null) "$homeScore - $awayScore" else null,
                    kickoffEpochMs = kickoffEpochMs
                )
            )
        }
        return list
    }

    /**
     * API #2: TheSportsDB Free v1 API (`https://www.thesportsdb.com/api/v1/json/123`)
     * Endpoint 3: Daily TV Broadcast Channels (`GET /eventstv.php?d={YYYY-MM-DD}&s=Soccer`)
     */
    private fun fetchTheSportsDbTvListings(isoDate: String): List<SportsDbTvBroadcastEntry> {
        val now = System.currentTimeMillis()
        val cached = sportsDbTvCache[isoDate]
        if (cached != null && (now - cached.first) < 10 * 60_000L) {
            return cached.second
        }
        if (!canAcquireSportsDbPermit()) {
            return cached?.second ?: emptyList()
        }

        return try {
            val url = "$THESPORTSDB_BASE_URL/eventstv.php".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("d", isoDate)
                ?.addQueryParameter("s", "Soccer")
                ?.build() ?: return emptyList()

            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return cached?.second ?: emptyList()
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val root = JSONObject(body)
                val tvevents = root.optJSONArray("tvevents")
                    ?: root.optJSONArray("events")
                    ?: return emptyList()
                val entries = mutableListOf<SportsDbTvBroadcastEntry>()

                for (i in 0 until tvevents.length()) {
                    val tvObj = tvevents.optJSONObject(i) ?: continue
                    val idEvent = tvObj.optString("idEvent", "").trim()
                    val strChannel = tvObj.optString("strChannel", "").trim()
                    if (strChannel.isBlank()) continue
                    val strEvent = tvObj.optString("strEvent", "")
                    val strCountry = tvObj.optString("strCountry", "")
                    entries.add(
                        SportsDbTvBroadcastEntry(
                            eventId = idEvent,
                            eventTitleNormalized = normalizeTeamNameForMerge(strEvent),
                            channelName = strChannel,
                            country = strCountry,
                            eventTitleRaw = strEvent
                        )
                    )
                }
                sportsDbTvCache[isoDate] = now to entries
                entries
            }
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    /**
     * Retired (T-035): Sofascore runtime HTTP calls are permanently disabled per provider terms
     * (no public API). Preserved as an immediate empty no-op for signature backward compatibility.
     */
    internal fun fetchSofascoreDayTvListings(
        isoDate: String,
        zone: UserCountryZone = getSelectedCountryZone()
    ): List<SportsDbTvBroadcastEntry> {
        return emptyList()
    }

    /**
     * Retired (T-035): Sofascore runtime HTTP calls are permanently disabled per provider terms.
     */
    internal fun fetchSofascoreEventTvChannels(
        sofascoreEventId: Long,
        zone: UserCountryZone = getSelectedCountryZone()
    ): List<String> {
        return emptyList()
    }

    private fun resolveSofascoreTvChannelName(stationId: Long): String {
        if (stationId <= 0L) return ""
        return SOFASCORE_KNOWN_TV_CHANNELS[stationId]
            ?: sofascoreChannelNameCache[stationId]
            ?: ""
    }

    internal fun fetchSofascoreJsonWithBrowserHeaders(urlStr: String): JSONObject? {
        return null
    }

    private fun fetchEspnLeagueScoreboard(
        tournament: TournamentCatalogItem,
        espnDate: String,
        expectedMoroccoIsoDate: String,
        dayTab: MatchDayTab
    ): List<FootballMatch> {
        return try {
            val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/${tournament.espnSlug}/scoreboard"
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("dates", espnDate)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SOFASCORE_BROWSER_USER_AGENT)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                // Ignore HTTP 400/404 from unsupported ESPN league slugs so they never degrade ESPN health
                if (response.code in 200..299 || response.code == 429 || response.code >= 500) {
                    sourceMonitor.recordRuntimeResponse(
                        provider = KickoffProviderId.ESPN_SOCCER,
                        httpCode = response.code
                    )
                }
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val events = root.optJSONArray("events") ?: return emptyList()
                val list = mutableListOf<FootballMatch>()

                for (i in 0 until events.length()) {
                    val ev = events.optJSONObject(i) ?: continue
                    val eventId = ev.optString("id", "${tournament.tournamentId}_$i")
                    val dateIso = ev.optString("date", "")
                    if (!doesEventMatchExpectedIsoDate(dateIso, expectedMoroccoIsoDate)) {
                        continue
                    }

                    val competitions = ev.optJSONArray("competitions") ?: continue
                    val comp = competitions.optJSONObject(0) ?: continue

                    val venueObj = comp.optJSONObject("venue")
                    val stadiumName = venueObj?.optString("fullName", "")?.ifBlank { "Main Stadium" } ?: "Main Stadium"
                    val cityName = venueObj?.optJSONObject("address")?.optString("city", "") ?: tournament.countryOrRegion

                    val statusObj = comp.optJSONObject("status") ?: ev.optJSONObject("status")
                    val statusType = statusObj?.optJSONObject("type")
                    val stateStr = statusType?.optString("state", "pre") ?: "pre"
                    val shortDetail = statusType?.optString("shortDetail", "") ?: ""
                    val displayClock = statusObj?.optString("displayClock", "") ?: ""
                    val periodNum = statusObj?.optInt("period", 0) ?: 0

                    val competitors = comp.optJSONArray("competitors") ?: continue
                    if (competitors.length() < 2) continue

                    var homeComp = competitors.optJSONObject(0)
                    var awayComp = competitors.optJSONObject(1)
                    for (cIdx in 0 until competitors.length()) {
                        val c = competitors.optJSONObject(cIdx) ?: continue
                        if (c.optString("homeAway") == "home") homeComp = c
                        if (c.optString("homeAway") == "away") awayComp = c
                    }

                    val homeTeamObj = homeComp?.optJSONObject("team") ?: continue
                    val awayTeamObj = awayComp?.optJSONObject("team") ?: continue

                    val homeTeamIdRaw = homeTeamObj.optString("id", "")
                    val awayTeamIdRaw = awayTeamObj.optString("id", "")
                    val rawHomeName = homeTeamObj.optString("displayName", homeTeamObj.optString("name", "")).trim()
                    val rawAwayName = awayTeamObj.optString("displayName", awayTeamObj.optString("name", "")).trim()
                    if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, tournament.name, tournament.name)) continue

                    val homeName = canonicalizeDisplayTeamName(rawHomeName)
                    val awayName = canonicalizeDisplayTeamName(rawAwayName)
                    if (homeName.isBlank() || awayName.isBlank()) continue
                    if (!isValidFixtureForTournament(tournament, homeName, awayName, tournament.countryOrRegion, tournament.name, tournament.name)) continue
                    if (!passesInternationalQualificationFilter(tournament, homeName, awayName)) continue

                    val homeLogo = resolveFallbackClubCrestPngUrl(homeName, homeTeamObj.optString("logo", ""))
                    val awayLogo = resolveFallbackClubCrestPngUrl(awayName, awayTeamObj.optString("logo", ""))

                    val kickoffTime = formatIsoToMoroccoTime(dateIso)
                    val kickoffEpochMs = parseIsoToEpochMs(dateIso, dayTab, kickoffTime)

                    val statusName = statusType?.optString("name", "") ?: ""
                    val statusDesc = statusType?.optString("description", "") ?: ""
                    val combinedEspnStatus = "$shortDetail $statusName $statusDesc"

                    val (matchStatus, badgeText) = when {
                        combinedEspnStatus.contains("Postponed", ignoreCase = true) ||
                            shortDetail.equals("PST", ignoreCase = true) ->
                            MatchStatus.POSTPONED to "PST"
                        combinedEspnStatus.contains("Suspended", ignoreCase = true) ||
                            combinedEspnStatus.contains("Interrupted", ignoreCase = true) ||
                            shortDetail.equals("SUSP", ignoreCase = true) ||
                            shortDetail.equals("INT", ignoreCase = true) ->
                            MatchStatus.SUSPENDED to "SUSP"
                        combinedEspnStatus.contains("Canceled", ignoreCase = true) ||
                            combinedEspnStatus.contains("Cancelled", ignoreCase = true) ||
                            combinedEspnStatus.contains("Abandoned", ignoreCase = true) ||
                            shortDetail.equals("CANC", ignoreCase = true) ||
                            shortDetail.equals("ABD", ignoreCase = true) ->
                            MatchStatus.CANCELLED to "CANC"
                        stateStr.equals("in", ignoreCase = true) -> {
                            when {
                                shortDetail.contains("HT", ignoreCase = true) || shortDetail.contains("Half", ignoreCase = true) ->
                                    MatchStatus.HALFTIME to "HT"
                                shortDetail.contains("1st", ignoreCase = true) || periodNum == 1 ->
                                    MatchStatus.LIVE to (if (displayClock.isNotBlank()) "1H • $displayClock" else "1H")
                                shortDetail.contains("2nd", ignoreCase = true) || periodNum >= 2 ->
                                    MatchStatus.LIVE to (if (displayClock.isNotBlank()) "2H • $displayClock" else "2H")
                                else -> MatchStatus.LIVE to (displayClock.ifBlank { "LIVE" })
                            }
                        }
                        stateStr.equals("post", ignoreCase = true) -> MatchStatus.FINISHED to "FT"
                        else -> MatchStatus.UPCOMING to kickoffTime
                    }

                    val homeScore = if (matchStatus in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else homeComp?.optString("score")?.toIntOrNull()
                    val awayScore = if (matchStatus in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else awayComp?.optString("score")?.toIntOrNull()

                    // Parse real 1st-half linescore when match has reached/passed Half-Time
                    val isHalftimeOrLater = matchStatus == MatchStatus.HALFTIME ||
                        matchStatus == MatchStatus.FINISHED ||
                        (matchStatus == MatchStatus.LIVE && (periodNum >= 2 || shortDetail.contains("2nd", ignoreCase = true)))

                    val homeLinescores = homeComp?.optJSONArray("linescores")
                    val awayLinescores = awayComp?.optJSONArray("linescores")
                    var htScoreStr: String? = null
                    if (isHalftimeOrLater && homeLinescores != null && awayLinescores != null &&
                        homeLinescores.length() >= 1 && awayLinescores.length() >= 1
                    ) {
                        val h1 = homeLinescores.optJSONObject(0)?.optInt("value", -1) ?: -1
                        val a1 = awayLinescores.optJSONObject(0)?.optInt("value", -1) ?: -1
                        if (h1 >= 0 && a1 >= 0) {
                            htScoreStr = "$h1 - $a1"
                        }
                    }

                    // Parse real goal scorers, red cards, and 1st-half goals from `comp.details` if available
                    val detailsArr = comp.optJSONArray("details")
                    var homeRedCount = 0
                    var awayRedCount = 0
                    var detailsHtHome = 0
                    var detailsHtAway = 0
                    val scorerParts = mutableListOf<String>()

                    if (detailsArr != null && detailsArr.length() > 0) {
                        for (dIdx in 0 until detailsArr.length()) {
                            val dObj = detailsArr.optJSONObject(dIdx) ?: continue
                            val teamId = dObj.optJSONObject("team")?.optString("id", "") ?: ""
                            val isHomeEvent = teamId.isNotBlank() && teamId == homeTeamIdRaw
                            val isScoring = dObj.optBoolean("scoringPlay", false)
                            val isRed = dObj.optBoolean("redCard", false)
                            val clockDisplay = dObj.optJSONObject("clock")?.optString("displayValue", "")?.trim().orEmpty()
                            val clockSeconds = dObj.optJSONObject("clock")?.optInt("value", 0) ?: 0
                            val athletes = dObj.optJSONArray("athletesInvolved")
                            val playerName = athletes?.optJSONObject(0)?.let {
                                it.optString("shortName", it.optString("displayName", "")).trim()
                            }.orEmpty()

                            if (isScoring) {
                                if (clockSeconds in 1..2700 || clockDisplay.startsWith("45+")) {
                                    if (isHomeEvent) detailsHtHome++ else detailsHtAway++
                                }
                                if (playerName.isNotBlank()) {
                                    scorerParts.add(if (clockDisplay.isNotBlank()) "$playerName $clockDisplay" else playerName)
                                }
                            }
                            if (isRed) {
                                if (isHomeEvent) homeRedCount++ else awayRedCount++
                            }
                        }
                        if (htScoreStr == null && isHalftimeOrLater && homeScore != null && awayScore != null) {
                            htScoreStr = "$detailsHtHome - $detailsHtAway"
                        }
                    }

                    // Extract any MENA/beIN broadcast channels present in ESPN's `broadcasts` or `geoBroadcasts` arrays
                    val espnBroadcastChannels = mutableListOf<String>()
                    val broadcastsArr = comp.optJSONArray("broadcasts")
                    if (broadcastsArr != null) {
                        for (bIdx in 0 until broadcastsArr.length()) {
                            val bObj = broadcastsArr.optJSONObject(bIdx) ?: continue
                            val namesArr = bObj.optJSONArray("names")
                            if (namesArr != null) {
                                for (nIdx in 0 until namesArr.length()) {
                                    val chName = namesArr.optString(nIdx, "").trim()
                                    if (chName.isNotBlank() && isMenaBroadcasterChannel(chName) && !isGenericPlaceholderMenaChannel(chName)) {
                                        espnBroadcastChannels.add(chName)
                                    }
                                }
                            }
                        }
                    }
                    val geoBroadcastsArr = comp.optJSONArray("geoBroadcasts")
                    if (geoBroadcastsArr != null) {
                        for (gIdx in 0 until geoBroadcastsArr.length()) {
                            val gObj = geoBroadcastsArr.optJSONObject(gIdx) ?: continue
                            val mediaName = gObj.optJSONObject("media")?.optString("shortName", "")?.trim().orEmpty()
                            if (mediaName.isNotBlank() && isMenaBroadcasterChannel(mediaName) && !isGenericPlaceholderMenaChannel(mediaName)) {
                                espnBroadcastChannels.add(mediaName)
                            }
                        }
                    }

                    val isMarquee = isMarqueeMenaMatch(homeName, awayName)
                    val smartFallbacks = getSmartMenaFallbackChannels(
                        tournamentId = tournament.tournamentId,
                        tournamentName = tournament.name,
                        slotIndex = i,
                        isMarquee = isMarquee,
                        homeTeamName = homeName,
                        awayTeamName = awayName
                    )
                    val combinedChannels = deduplicateMenaChannelOptions(espnBroadcastChannels + smartFallbacks)
                    val primaryChannel = combinedChannels.firstOrNull() ?: tournament.defaultBeinPool[i % tournament.defaultBeinPool.size]
                    val channelHint = extractBeinHint(primaryChannel)

                    list.add(
                        FootballMatch(
                            matchId = "espn_$eventId",
                            tournamentId = tournament.tournamentId,
                            tournamentName = tournament.name,
                            tournamentRegion = tournament.countryOrRegion,
                            dayTab = dayTab,
                            kickoffTimeFormatted = kickoffTime,
                            kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                            status = matchStatus,
                            liveMinuteOrBadge = badgeText,
                            homeTeamId = "espn_${homeTeamIdRaw.ifBlank { homeName }}",
                            homeTeamName = homeName,
                            homeTeamBadge = homeLogo,
                            homeScore = homeScore,
                            awayTeamId = "espn_${awayTeamIdRaw.ifBlank { awayName }}",
                            awayTeamName = awayName,
                            awayTeamBadge = awayLogo,
                            awayScore = awayScore,
                            stadiumName = stadiumName,
                            cityName = cityName,
                            beinChannel = primaryChannel,
                            beinChannelNumberHint = channelHint,
                            menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                            fallbackMenaChannels = combinedChannels.drop(1),
                            sourceTvChannels = espnBroadcastChannels.distinct(),
                            stageOrRound = tournament.name,
                            sportsDbEventId = "",
                            espnEventId = eventId,
                            halfTimeScore = htScoreStr,
                            fullTimeScore = if (matchStatus == MatchStatus.FINISHED && homeScore != null && awayScore != null) "$homeScore - $awayScore" else null,
                            homeRedCards = homeRedCount,
                            awayRedCards = awayRedCount,
                            goalScorersSummary = scorerParts.take(4).joinToString(", ").ifBlank { null },
                            kickoffEpochMs = kickoffEpochMs
                        )
                    )
                }
                list
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Zero-Key 365Scores Public Web API (`https://webws.365scores.com/web/games/allscores/`):
     * Provides 100% zero-quota schedule, live scores, red cards, and broadcast channel names across
     * Moroccan Botola Pro, Roshn Saudi League, CAF Champions League, and European leagues.
     */
    internal fun fetch365ScoresDayMatches(
        dayTab: MatchDayTab,
        isoDate: String
    ): List<FootballMatch> {
        val now = System.currentTimeMillis()
        val cached = scores365DayCache[isoDate]
        val ttlMs = if (dayTab == MatchDayTab.TODAY) 90_000L else 30 * 60_000L
        if (cached != null && (now - cached.first) < ttlMs && cached.second.isNotEmpty()) {
            return cached.second
        }

        val ddMmYyyy = runCatching {
            val parts = isoDate.trim().split("-")
            if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else isoDate
        }.getOrDefault(isoDate)

        return runCatching {
            val url = "https://webws.365scores.com/web/games/allscores/".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("appTypeId", "5")
                ?.addQueryParameter("langId", "1")
                ?.addQueryParameter("timezoneName", getSelectedCountryZone().timeZoneId)
                ?.addQueryParameter("sports", "1")
                ?.addQueryParameter("startDate", ddMmYyyy)
                ?.addQueryParameter("endDate", ddMmYyyy)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SOFASCORE_BROWSER_USER_AGENT)
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                sourceMonitor.recordRuntimeResponse(
                    provider = KickoffProviderId.SCORES_365,
                    httpCode = response.code
                )
                if (!response.isSuccessful) return cached?.second ?: emptyList()
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val parsed = parse365ScoresAllScoresJson(body, dayTab, expectedIsoDate = isoDate)
                if (parsed.isNotEmpty()) {
                    scores365DayCache[isoDate] = now to parsed
                }
                parsed
            }
        }.getOrElse { err ->
            sourceMonitor.recordRuntimeResponse(
                provider = KickoffProviderId.SCORES_365,
                httpCode = 0,
                errorNote = err.localizedMessage
            )
            cached?.second ?: emptyList()
        }
    }

    internal fun parse365ScoresAllScoresJson(
        rawJson: String,
        dayTab: MatchDayTab,
        expectedIsoDate: String? = null
    ): List<FootballMatch> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return emptyList()
        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
        val gamesArr = root.optJSONArray("games") ?: return emptyList()

        // Optional top-level countries/competitions/tvNetworks lookup maps when 365Scores includes dictionary arrays
        val countryNameById = mutableMapOf<Int, String>()
        root.optJSONArray("countries")?.let { countriesArr ->
            for (i in 0 until countriesArr.length()) {
                val c = countriesArr.optJSONObject(i) ?: continue
                val id = c.optInt("id", -1)
                val name = c.optString("name", "").trim()
                if (id > 0 && name.isNotBlank()) countryNameById[id] = name
            }
        }
        val compNameById = mutableMapOf<Int, String>()
        val compCountryIdByCompId = mutableMapOf<Int, Int>()
        root.optJSONArray("competitions")?.let { comps ->
            for (i in 0 until comps.length()) {
                val c = comps.optJSONObject(i) ?: continue
                val id = c.optInt("id", -1)
                val name = c.optString("name", "").trim()
                val countryId = c.optInt("countryId", -1)
                if (id > 0 && name.isNotBlank()) compNameById[id] = name
                if (id > 0 && countryId > 0) compCountryIdByCompId[id] = countryId
            }
        }
        val tvNetNameById = mutableMapOf<Int, String>()
        root.optJSONArray("tvNetworks")?.let { nets ->
            for (i in 0 until nets.length()) {
                val n = nets.optJSONObject(i) ?: continue
                val id = n.optInt("id", -1)
                val name = n.optString("name", "").trim()
                if (id > 0 && name.isNotBlank()) tvNetNameById[id] = name
            }
        }

        val results = mutableListOf<FootballMatch>()
        for (i in 0 until gamesArr.length()) {
            val game = gamesArr.optJSONObject(i) ?: continue
            val gameId = game.optLong("id", 0L)
            val compId = game.optInt("competitionId", -1)
            val compDisplayName = game.optString("competitionDisplayName", "")
                .ifBlank { compNameById[compId].orEmpty() }
                .ifBlank { game.optJSONObject("competition")?.optString("name", "").orEmpty() }
                .trim()
            val countryId = game.optInt("countryId", compCountryIdByCompId[compId] ?: -1)
            val compCountryName = countryNameById[countryId].orEmpty()
                .ifBlank { game.optString("countryName", "") }
                .ifBlank { game.optJSONObject("competition")?.optString("countryName", "").orEmpty() }
                .trim()
            val stageName = game.optString("stageName", "").trim()
            val combinedCompLabel = "$compCountryName $compDisplayName".trim()

            val matchedTournament = match365ScoresCompetition(compId, compDisplayName, compCountryName) ?: continue

            val homeComp = game.optJSONObject("homeCompetitor") ?: continue
            val awayComp = game.optJSONObject("awayCompetitor") ?: continue

            val homeId = homeComp.optLong("id", 0L)
            val awayId = awayComp.optLong("id", 0L)
            val rawHomeName = homeComp.optString("name", homeComp.optString("symbolicName", "")).trim()
            val rawAwayName = awayComp.optString("name", awayComp.optString("symbolicName", "")).trim()
            if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, combinedCompLabel, stageName)) continue

            val homeName = canonicalizeDisplayTeamName(rawHomeName)
            val awayName = canonicalizeDisplayTeamName(rawAwayName)
            if (homeName.isBlank() || awayName.isBlank()) continue
            if (!isValidFixtureForTournament(matchedTournament, homeName, awayName, compCountryName, combinedCompLabel, stageName)) continue
            if (!passesInternationalQualificationFilter(matchedTournament, homeName, awayName)) continue

            val rawHomeBadge = homeComp.optString("imageUrl", "").takeIf { it.startsWith("http") }
                ?: if (homeId > 0L) "https://imagecache.365scores.com/image/upload/f_png,w_80,h_80,c_limit,q_auto:eco/v1/Competitors/$homeId" else ""
            val rawAwayBadge = awayComp.optString("imageUrl", "").takeIf { it.startsWith("http") }
                ?: if (awayId > 0L) "https://imagecache.365scores.com/image/upload/f_png,w_80,h_80,c_limit,q_auto:eco/v1/Competitors/$awayId" else ""
            val homeBadge = resolveFallbackClubCrestPngUrl(homeName, rawHomeBadge)
            val awayBadge = resolveFallbackClubCrestPngUrl(awayName, rawAwayBadge)

            val startIso = game.optString("startTime", "")
            if (!doesEventMatchExpectedIsoDate(startIso, expectedIsoDate)) continue
            val kickoffTime = formatIsoToMoroccoTime(startIso)
            val kickoffEpochMs = parseIsoToEpochMs(startIso, dayTab, kickoffTime)

            val statusText = game.optString("statusText", game.optString("shortStatusText", "")).trim()
            val gameTimeInt = game.optInt("gameTime", -1).takeIf { it > 0 }
                ?: game.optString("gameTimeDisplay", "").filter { it.isDigit() }.toIntOrNull()
                ?: 0

            val (matchStatus, liveBadge) = when {
                statusText.equals("PST", ignoreCase = true) ||
                    statusText.contains("Postponed", ignoreCase = true) ||
                    statusText.contains("Suspended", ignoreCase = true) -> MatchStatus.POSTPONED to "PST"
                statusText.equals("CANC", ignoreCase = true) ||
                    statusText.equals("ABD", ignoreCase = true) ||
                    statusText.contains("Cancelled", ignoreCase = true) ||
                    statusText.contains("Canceled", ignoreCase = true) ||
                    statusText.contains("Abandoned", ignoreCase = true) -> MatchStatus.CANCELLED to "CANC"
                statusText.contains("Final", ignoreCase = true) ||
                    statusText.contains("Ended", ignoreCase = true) ||
                    statusText.equals("FT", ignoreCase = true) ||
                    statusText.contains("After", ignoreCase = true) ||
                    statusText.contains("AET", ignoreCase = true) ||
                    statusText.contains("Pen", ignoreCase = true) -> MatchStatus.FINISHED to "FT"
                statusText.contains("Halftime", ignoreCase = true) ||
                    statusText.contains("Half Time", ignoreCase = true) ||
                    statusText.contains("Half-Time", ignoreCase = true) ||
                    statusText.equals("HT", ignoreCase = true) ||
                    statusText.contains("Break", ignoreCase = true) -> MatchStatus.HALFTIME to "HT"
                statusText.contains("1st", ignoreCase = true) ||
                    statusText.contains("1H", ignoreCase = true) ||
                    statusText.contains("2nd", ignoreCase = true) ||
                    statusText.contains("2H", ignoreCase = true) ||
                    statusText.contains("Live", ignoreCase = true) ||
                    statusText.contains("Active", ignoreCase = true) ||
                    statusText.contains("In Progress", ignoreCase = true) ||
                    (gameTimeInt > 0 && !statusText.contains("Sched", ignoreCase = true) && !statusText.contains("Not", ignoreCase = true)) -> {
                    val badge = when {
                        statusText.contains("2nd", ignoreCase = true) || statusText.contains("2H", ignoreCase = true) || gameTimeInt > 45 ->
                            if (gameTimeInt > 0) "2H • ${gameTimeInt}'" else "2H"
                        gameTimeInt > 0 -> "1H • ${gameTimeInt}'"
                        else -> "LIVE"
                    }
                    MatchStatus.LIVE to badge
                }
                else -> MatchStatus.UPCOMING to kickoffTime
            }

            val homeScore = if (matchStatus in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) {
                null
            } else {
                homeComp.optDouble("score", -1.0).toInt().takeIf { it >= 0 }
            }
            val awayScore = if (matchStatus in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) {
                null
            } else {
                awayComp.optDouble("score", -1.0).toInt().takeIf { it >= 0 }
            }

            val homeRedCards = homeComp.optInt("redCards", 0).coerceAtLeast(0)
            val awayRedCards = awayComp.optInt("redCards", 0).coerceAtLeast(0)

            val tvBroadcastList = mutableListOf<String>()
            val tvArr = game.optJSONArray("tvNetworks")
            if (tvArr != null) {
                for (tIdx in 0 until tvArr.length()) {
                    val tvObj = tvArr.optJSONObject(tIdx)
                    val netName = when {
                        tvObj != null -> {
                            tvObj.optString("name", tvObj.optString("tvNetworkName", "")).trim().ifBlank {
                                val netId = tvObj.optInt("tvNetworkId", tvObj.optInt("id", -1))
                                tvNetNameById[netId].orEmpty()
                            }
                        }
                        else -> {
                            val netId = tvArr.optInt(tIdx, -1)
                            tvNetNameById[netId].orEmpty()
                        }
                    }
                    if (netName.isNotBlank() && !isGenericPlaceholderMenaChannel(netName)) {
                        tvBroadcastList.add(netName)
                    }
                }
            }

            val isMarquee = isMarqueeMenaMatch(homeName, awayName)
            val smartFallbacks = getSmartMenaFallbackChannels(
                tournamentId = matchedTournament.tournamentId,
                tournamentName = matchedTournament.name,
                slotIndex = results.size,
                isMarquee = isMarquee,
                homeTeamName = homeName,
                awayTeamName = awayName
            )
            val combinedChannels = deduplicateMenaChannelOptions(tvBroadcastList + smartFallbacks)
            val primaryChannel = combinedChannels.firstOrNull()
                ?: matchedTournament.defaultBeinPool[results.size % matchedTournament.defaultBeinPool.size]
            val stadiumName = game.optJSONObject("venue")?.optString("name", "")?.ifBlank { "Main Stadium" } ?: "Main Stadium"

            results.add(
                FootballMatch(
                    matchId = "365_${if (gameId > 0L) gameId.toString() else i.toString()}",
                    tournamentId = matchedTournament.tournamentId,
                    tournamentName = matchedTournament.name,
                    tournamentRegion = matchedTournament.countryOrRegion,
                    dayTab = dayTab,
                    kickoffTimeFormatted = kickoffTime,
                    kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                    status = matchStatus,
                    liveMinuteOrBadge = liveBadge,
                    homeTeamId = "365_${if (homeId > 0L) homeId.toString() else homeName}",
                    homeTeamName = homeName,
                    homeTeamBadge = homeBadge,
                    homeScore = homeScore,
                    awayTeamId = "365_${if (awayId > 0L) awayId.toString() else awayName}",
                    awayTeamName = awayName,
                    awayTeamBadge = awayBadge,
                    awayScore = awayScore,
                    stadiumName = stadiumName,
                    cityName = matchedTournament.countryOrRegion,
                    beinChannel = primaryChannel,
                    beinChannelNumberHint = extractBeinHint(primaryChannel),
                    menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                    fallbackMenaChannels = combinedChannels.drop(1),
                    sourceTvChannels = tvBroadcastList.distinct(),
                    stageOrRound = game.optString("stageName", matchedTournament.name).ifBlank { matchedTournament.name },
                    fullTimeScore = if (matchStatus == MatchStatus.FINISHED && homeScore != null && awayScore != null) "$homeScore - $awayScore" else null,
                    homeRedCards = homeRedCards,
                    awayRedCards = awayRedCards,
                    kickoffEpochMs = kickoffEpochMs
                )
            )
        }
        return results
    }

    private fun match365ScoresCompetition(
        compId: Int,
        compDisplayName: String,
        compCountryName: String = ""
    ): TournamentCatalogItem? {
        // Note: 365Scores IDs 552 and 553 are Egyptian competitions, NOT Moroccan Botola Pro!
        if (compId == 552 || compId == 553) {
            // Only allow if display name explicitly says Botola / Morocco (e.g. unit test fixtures)
            val lowerDisplay = compDisplayName.lowercase(Locale.ROOT)
            if (lowerDisplay.contains("botola") || lowerDisplay.contains("morocc")) {
                return ALL_TOURNAMENTS.firstOrNull { it.tournamentId == "botola_pro" }
            }
            return null
        }
        val byId = when (compId) {
            7 -> "premier_league"
            11 -> "laliga"
            17 -> "serie_a"
            25 -> "bundesliga"
            35 -> "ligue_1"
            572 -> "uefa_cl"
            573 -> "uefa_el"
            649 -> "saudi_pro"
            586 -> "caf_cl"
            587 -> "caf_confed"
            else -> null
        }
        if (byId != null) {
            return ALL_TOURNAMENTS.firstOrNull { it.tournamentId == byId }
        }
        val combinedName = "$compCountryName $compDisplayName".trim()
        return matchTournamentCatalog(combinedName)
    }

    internal fun fetchDayFixturesFromApiFootball(
        isoDate: String,
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> = fetchApiFootballDayMatches(isoDate, dayTab, forceLiveRefresh)

    private fun fetchApiFootballDayMatches(
        isoDate: String,
        dayTab: MatchDayTab,
        @Suppress("UNUSED_PARAMETER") forceLiveRefresh: Boolean = false
    ): List<FootballMatch> {
        if (!isApiFootballKeyConfigured()) return emptyList()
        if (dayTab !in setOf(MatchDayTab.YESTERDAY, MatchDayTab.TODAY, MatchDayTab.TOMORROW)) return emptyList()

        val now = System.currentTimeMillis()
        val cached = apiFootballDayCache[isoDate]
        if (cached != null && cached.second.isNotEmpty()) {
            // 6-hour cache TTL for daily schedule lookups to preserve 95%+ of API_FOOTBALL_KEY quota for Match Center Dossiers
            if ((now - cached.first) < API_FOOTBALL_DAY_CACHE_TTL_MS) {
                return cached.second
            }
        }

        // Smart Quota Guard (100 req/day): cap background schedule calls at MAX_BACKGROUND_SCHEDULE_CALLS_PER_DAY (4/day),
        // reserving 96 calls/day exclusively for on-demand 1-call Match Center Dossiers.
        if (apiFootballRemainingQuota.get() <= API_FOOTBALL_RESERVED_FOR_DOSSIERS ||
            !Companion.tryAcquireSharedApiFootballPermit(isMatchCenterDossier = false)
        ) {
            return cached?.second ?: emptyList()
        }

        return try {
            val url = "https://v3.football.api-sports.io/fixtures".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("date", isoDate)
                ?.addQueryParameter("timezone", getSelectedCountryZone().timeZoneId)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("x-apisports-key", resolveApiFootballKey())
                .build()

            httpClient.newCall(request).execute().use { response ->
                val remainingStr = response.header("x-ratelimit-requests-remaining")
                updateApiFootballRemainingQuota(remainingStr)
                val remainingInt = remainingStr?.trim()?.toIntOrNull()
                if (!response.isSuccessful) {
                    sourceMonitor.recordRuntimeResponse(
                        provider = KickoffProviderId.API_FOOTBALL,
                        httpCode = response.code,
                        remainingQuota = remainingInt
                    )
                    return cached?.second ?: emptyList()
                }
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val root = JSONObject(body)
                val errorsObj = root.optJSONObject("errors")
                if (errorsObj != null && errorsObj.length() > 0) {
                    val errText = errorsObj.keys().asSequence().firstOrNull()?.let { k -> errorsObj.optString(k, "") }.orEmpty()
                    val isSuspendedDefaultNotice = (errText.contains("suspended", ignoreCase = true) ||
                        errText.contains("dashboard.api-football.com", ignoreCase = true)) &&
                        !sourceMonitor.isUsingCustomKey(KickoffProviderId.API_FOOTBALL)
                    val isPlanWindowNotice = errText.contains("Free plans", ignoreCase = true) ||
                        errText.contains("do not have access to this date", ignoreCase = true) ||
                        errText.contains("plan", ignoreCase = true) ||
                        isSuspendedDefaultNotice
                    if (isPlanWindowNotice) {
                        sourceMonitor.recordRuntimeResponse(
                            provider = KickoffProviderId.API_FOOTBALL,
                            httpCode = 200,
                            remainingQuota = remainingInt,
                            errorNote = if (isSuspendedDefaultNotice) {
                                errText
                            } else {
                                "Active • Free tier covers Today & Tomorrow"
                            }
                        )
                        return cached?.second ?: emptyList()
                    }
                    val isQuotaErr = errText.contains("limit", ignoreCase = true) || errText.contains("quota", ignoreCase = true)
                    sourceMonitor.recordRuntimeResponse(
                        provider = KickoffProviderId.API_FOOTBALL,
                        httpCode = if (isQuotaErr) 429 else 401,
                        remainingQuota = if (isQuotaErr) 0 else remainingInt,
                        errorNote = errText
                    )
                    return cached?.second ?: emptyList()
                }
                sourceMonitor.recordRuntimeResponse(
                    provider = KickoffProviderId.API_FOOTBALL,
                    httpCode = response.code,
                    remainingQuota = remainingInt
                )
                val arr = root.optJSONArray("response") ?: return emptyList()
                val list = mutableListOf<FootballMatch>()

                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val leagueObj = item.optJSONObject("league") ?: continue
                    val leagueId = leagueObj.optInt("id", -1)
                    val leagueName = leagueObj.optString("name", "")
                    val country = leagueObj.optString("country", "")
                    val roundStr = leagueObj.optString("round", "Regular Season")
                    val matchedTournament = matchApiFootballLeague(leagueId, country, leagueName) ?: continue

                    val fixtureObj = item.optJSONObject("fixture") ?: continue
                    val fixtureIdInt = fixtureObj.optInt("id", 0)
                    val fixtureIdStr = if (fixtureIdInt > 0) fixtureIdInt.toString() else ""
                    val venueObj = fixtureObj.optJSONObject("venue")
                    val stadiumName = venueObj?.optString("name", "")?.ifBlank { "Main Stadium" } ?: "Main Stadium"
                    val cityName = venueObj?.optString("city", "")?.ifBlank { matchedTournament.countryOrRegion }
                        ?: matchedTournament.countryOrRegion

                    val statusObj = fixtureObj.optJSONObject("status")
                    val shortStatus = statusObj?.optString("short", "NS") ?: "NS"
                    val elapsed = statusObj?.optInt("elapsed", 0) ?: 0
                    val extraElapsed = statusObj?.optInt("extra", 0)?.coerceAtLeast(0) ?: 0

                    val teamsObj = item.optJSONObject("teams") ?: continue
                    val homeObj = teamsObj.optJSONObject("home") ?: continue
                    val awayObj = teamsObj.optJSONObject("away") ?: continue
                    val goalsObj = item.optJSONObject("goals")
                    val scoreObj = item.optJSONObject("score")
                    val htObj = scoreObj?.optJSONObject("halftime")
                    val htHome = htObj?.optInt("home", -1)?.takeIf { it >= 0 }
                    val htAway = htObj?.optInt("away", -1)?.takeIf { it >= 0 }
                    val htScoreStr = if (htHome != null && htAway != null && shortStatus != "NS" && shortStatus != "TBD") {
                        "$htHome - $htAway"
                    } else null

                    val fixtureDateIso = fixtureObj.optString("date", "")
                    if (!doesEventMatchExpectedIsoDate(fixtureDateIso, isoDate)) continue
                    val kickoffTime = formatIsoToMoroccoTime(fixtureDateIso)
                    val fixtureTimestampSec = fixtureObj.optLong("timestamp", 0L)
                    val kickoffEpochMs = if (fixtureTimestampSec > 100_000_000L) {
                        fixtureTimestampSec * 1000L
                    } else {
                        parseIsoToEpochMs(fixtureDateIso, dayTab, kickoffTime)
                    }
                    val (status, badge) = parseLiveStatusAndMinuteBadge(shortStatus, elapsed, kickoffTime, extraElapsed)

                    val rawHomeName = homeObj.optString("name", "").trim()
                    val rawAwayName = awayObj.optString("name", "").trim()
                    if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, "$country $leagueName", roundStr)) continue

                    val homeName = canonicalizeDisplayTeamName(rawHomeName)
                    val awayName = canonicalizeDisplayTeamName(rawAwayName)
                    if (homeName.isBlank() || awayName.isBlank()) continue
                    if (!isValidFixtureForTournament(matchedTournament, homeName, awayName, country, "$country $leagueName", roundStr)) continue
                    if (!passesInternationalQualificationFilter(matchedTournament, homeName, awayName)) continue
                    val smartFallbacks = getSmartMenaFallbackChannels(
                        tournamentId = matchedTournament.tournamentId,
                        tournamentName = matchedTournament.name,
                        slotIndex = list.size,
                        isMarquee = isMarqueeMenaMatch(homeName, awayName),
                        homeTeamName = homeName,
                        awayTeamName = awayName
                    )
                    val primaryChannel = smartFallbacks.firstOrNull()
                        ?: matchedTournament.defaultBeinPool[list.size % matchedTournament.defaultBeinPool.size]

                    val homeGoalsVal = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else goalsObj?.optInt("home")
                    val awayGoalsVal = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else goalsObj?.optInt("away")

                    list.add(
                        FootballMatch(
                            matchId = "apif_${fixtureIdStr.ifBlank { i.toString() }}",
                            tournamentId = matchedTournament.tournamentId,
                            tournamentName = matchedTournament.name,
                            tournamentRegion = matchedTournament.countryOrRegion,
                            dayTab = dayTab,
                            kickoffTimeFormatted = kickoffTime,
                            kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                            status = status,
                            liveMinuteOrBadge = badge,
                            homeTeamId = "apif_${homeObj.optInt("id", 0)}",
                            homeTeamName = homeName,
                            homeTeamBadge = resolveFallbackClubCrestPngUrl(homeName, homeObj.optString("logo", "")),
                            homeScore = homeGoalsVal,
                            awayTeamId = "apif_${awayObj.optInt("id", 0)}",
                            awayTeamName = awayName,
                            awayTeamBadge = resolveFallbackClubCrestPngUrl(awayName, awayObj.optString("logo", "")),
                            awayScore = awayGoalsVal,
                            stadiumName = stadiumName,
                            cityName = cityName,
                            beinChannel = primaryChannel,
                            beinChannelNumberHint = extractBeinHint(primaryChannel),
                            menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                            fallbackMenaChannels = smartFallbacks.drop(1),
                            stageOrRound = roundStr,
                            apiFootballFixtureId = fixtureIdStr,
                            halfTimeScore = htScoreStr,
                            fullTimeScore = if (status == MatchStatus.FINISHED && homeGoalsVal != null && awayGoalsVal != null) "$homeGoalsVal - $awayGoalsVal" else null,
                            kickoffEpochMs = kickoffEpochMs
                        )
                    )
                }
                if (list.isNotEmpty()) {
                    apiFootballDayCache[isoDate] = now to list
                }
                list
            }
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    /**
     * Football-Data.org v4 Integration (`https://api.football-data.org/v4/matches`):
     * Fetches European flagship competitions (`CL`, `PL`, `PD`, `SA`, `BL1`, `FL1`) with header `X-Auth-Token: BuildConfig.FOOTBALL_DATA_KEY`,
     * rate-limited to 10 requests/minute on the free tier.
     */
    internal fun fetchDayFixturesFromFootballDataOrg(
        dayTab: MatchDayTab,
        isoDate: String,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> = fetchFootballDataOrgDayMatches(isoDate, dayTab, forceLiveRefresh)

    private fun fetchFootballDataOrgDayMatches(
        isoDate: String,
        dayTab: MatchDayTab,
        forceLiveRefresh: Boolean = false
    ): List<FootballMatch> {
        if (!isFootballDataKeyConfigured()) return emptyList()

        val now = System.currentTimeMillis()
        val cached = footballDataDayCache[isoDate]
        if (cached != null && cached.second.isNotEmpty() && !forceLiveRefresh) {
            val ttlMs = 30 * 60 * 1000L // 30-min cache TTL
            if ((now - cached.first) < ttlMs) {
                return cached.second
            }
        }

        if (!Companion.tryAcquireSharedFootballDataPermit()) {
            return cached?.second ?: emptyList()
        }

        return try {
            val url = "$FOOTBALL_DATA_BASE_URL/matches".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("dateFrom", isoDate)
                ?.addQueryParameter("dateTo", isoDate)
                ?.build() ?: return emptyList()

            val request = Request.Builder()
                .url(url)
                .header("X-Auth-Token", resolveFootballDataKey())
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val remainingMin = response.header("X-Requests-Available-Minute")?.trim()?.toIntOrNull()
                sourceMonitor.recordRuntimeResponse(
                    provider = KickoffProviderId.FOOTBALL_DATA_ORG,
                    httpCode = response.code,
                    remainingQuota = remainingMin
                )
                if (!response.isSuccessful) return cached?.second ?: emptyList()
                val body = response.body?.string() ?: return cached?.second ?: emptyList()
                val parsed = parseFootballDataOrgMatchesJson(body, dayTab, expectedIsoDate = isoDate)
                if (parsed.isNotEmpty()) {
                    footballDataDayCache[isoDate] = now to parsed
                }
                parsed
            }
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    internal fun parseFootballDataOrgMatchesJson(
        rawJson: String,
        dayTab: MatchDayTab = MatchDayTab.TODAY,
        expectedIsoDate: String? = null
    ): List<FootballMatch> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val matchesArr = root.optJSONArray("matches") ?: return emptyList()
        val list = mutableListOf<FootballMatch>()

        for (i in 0 until matchesArr.length()) {
            val item = matchesArr.optJSONObject(i) ?: continue
            val compObj = item.optJSONObject("competition") ?: continue
            val compCode = compObj.optString("code", "").trim().uppercase(Locale.ROOT)
            val compName = compObj.optString("name", "").trim()
            val areaName = item.optJSONObject("area")?.optString("name", "").orEmpty()
            val stageStr = item.optString("stage", "").replace("_", " ").trim()
            val matchedTournament = matchFootballDataCompetition(compCode, compName) ?: continue

            val homeObj = item.optJSONObject("homeTeam") ?: continue
            val awayObj = item.optJSONObject("awayTeam") ?: continue
            val rawHomeName = homeObj.optString("name", homeObj.optString("shortName", "")).trim()
            val rawAwayName = awayObj.optString("name", awayObj.optString("shortName", "")).trim()
            if (!isSeniorFirstTeamFixture(rawHomeName, rawAwayName, "$areaName $compName", stageStr)) continue

            val homeName = canonicalizeDisplayTeamName(rawHomeName)
            val awayName = canonicalizeDisplayTeamName(rawAwayName)
            if (homeName.isBlank() || awayName.isBlank()) continue
            if (!isValidFixtureForTournament(matchedTournament, homeName, awayName, areaName, "$areaName $compName", stageStr)) continue
            if (!passesInternationalQualificationFilter(matchedTournament, homeName, awayName)) continue

            val utcDate = item.optString("utcDate", "")
            if (!doesEventMatchExpectedIsoDate(utcDate, expectedIsoDate)) continue
            val kickoffTime = formatIsoToMoroccoTime(utcDate)
            val kickoffEpochMs = parseIsoToEpochMs(utcDate, dayTab, kickoffTime)
            val rawStatus = item.optString("status", "TIMED").uppercase(Locale.ROOT)
            val minuteVal = item.optInt("minute", 0)
            val injuryTimeVal = item.optInt("injuryTime", 0).coerceAtLeast(0)

            val mappedShortStatus = when (rawStatus) {
                "IN_PLAY" -> if (minuteVal > 45) "2H" else "1H"
                "PAUSED" -> "HT"
                "FINISHED", "AWARDED" -> "FT"
                "POSTPONED", "PST" -> "PST"
                "SUSPENDED", "SUSP", "INT", "ABD" -> "SUSP"
                "CANCELLED", "CANCELED", "ABANDONED", "CANC" -> "CANC"
                else -> "NS"
            }
            val (status, badge) = parseLiveStatusAndMinuteBadge(mappedShortStatus, minuteVal, kickoffTime, injuryTimeVal)

            val scoreObj = item.optJSONObject("score")
            val fullTimeObj = scoreObj?.optJSONObject("fullTime")
            val halfTimeObj = scoreObj?.optJSONObject("halfTime")

            val hGoals = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else fullTimeObj?.optInt("home", -1)?.takeIf { it >= 0 }
            val aGoals = if (status in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) null else fullTimeObj?.optInt("away", -1)?.takeIf { it >= 0 }

            val htH = halfTimeObj?.optInt("home", -1)?.takeIf { it >= 0 }
            val htA = halfTimeObj?.optInt("away", -1)?.takeIf { it >= 0 }
            val htStr = if (htH != null && htA != null && status !in setOf(MatchStatus.UPCOMING, MatchStatus.POSTPONED, MatchStatus.CANCELLED)) "$htH - $htA" else null

            val matchdayInt = item.optInt("matchday", 0)
            val roundLabel = when {
                matchdayInt > 0 -> "Matchday $matchdayInt"
                stageStr.isNotBlank() -> stageStr
                else -> matchedTournament.name
            }

            val smartFallbacks = getSmartMenaFallbackChannels(
                tournamentId = matchedTournament.tournamentId,
                tournamentName = matchedTournament.name,
                slotIndex = list.size,
                isMarquee = isMarqueeMenaMatch(homeName, awayName),
                homeTeamName = homeName,
                awayTeamName = awayName
            )
            val primaryChannel = smartFallbacks.firstOrNull()
                ?: matchedTournament.defaultBeinPool[list.size % matchedTournament.defaultBeinPool.size]

            list.add(
                FootballMatch(
                    matchId = "fdo_${item.optLong("id", i.toLong())}",
                    tournamentId = matchedTournament.tournamentId,
                    tournamentName = matchedTournament.name,
                    tournamentRegion = matchedTournament.countryOrRegion,
                    dayTab = dayTab,
                    kickoffTimeFormatted = kickoffTime,
                    kickoffDateFormatted = "${dayTab.getDynamicTitle()} • GMT+1",
                    status = status,
                    liveMinuteOrBadge = badge,
                    homeTeamId = "fdo_${homeObj.optLong("id", 0L)}",
                    homeTeamName = homeName,
                    homeTeamBadge = resolveFallbackClubCrestPngUrl(homeName, homeObj.optString("crest", "")),
                    homeScore = hGoals,
                    awayTeamId = "fdo_${awayObj.optLong("id", 0L)}",
                    awayTeamName = awayName,
                    awayTeamBadge = resolveFallbackClubCrestPngUrl(awayName, awayObj.optString("crest", "")),
                    awayScore = aGoals,
                    stadiumName = item.optString("venue", "").ifBlank { "Main Stadium" },
                    cityName = matchedTournament.countryOrRegion,
                    beinChannel = primaryChannel,
                    beinChannelNumberHint = extractBeinHint(primaryChannel),
                    menaProviderName = detectMenaProviderFromLabel(primaryChannel),
                    fallbackMenaChannels = smartFallbacks.drop(1),
                    stageOrRound = roundLabel,
                    halfTimeScore = htStr,
                    fullTimeScore = if (status == MatchStatus.FINISHED && hGoals != null && aGoals != null) "$hGoals - $aGoals" else null,
                    kickoffEpochMs = kickoffEpochMs
                )
            )
        }
        return list
    }

    private fun matchFootballDataCompetition(code: String, name: String): TournamentCatalogItem? {
        return when (code) {
            "CL" -> ALL_TOURNAMENTS.first { it.tournamentId == "uefa_cl" }
            "PL" -> ALL_TOURNAMENTS.first { it.tournamentId == "premier_league" }
            "PD" -> ALL_TOURNAMENTS.first { it.tournamentId == "laliga" }
            "SA" -> ALL_TOURNAMENTS.first { it.tournamentId == "serie_a" }
            "BL1" -> ALL_TOURNAMENTS.first { it.tournamentId == "bundesliga" }
            "FL1" -> ALL_TOURNAMENTS.first { it.tournamentId == "ligue_1" }
            "WC", "EC", "CLI" -> ALL_TOURNAMENTS.first { it.tournamentId == "intl_official" }
            else -> matchTournamentCatalog(name)
        }
    }

    internal fun matchApiFootballLeague(
        leagueId: Int,
        country: String,
        leagueName: String
    ): TournamentCatalogItem? {
        // Strictly reject European domestic cup IDs and 2nd divisions
        if (leagueId in setOf(40, 41, 42, 45, 48, 62, 66, 79, 81, 136, 137, 141, 143, 848)) {
            return null
        }
        return when (leagueId) {
            // A. European First Divisions & Elite UEFA Only
            2 -> ALL_TOURNAMENTS.first { it.tournamentId == "uefa_cl" }
            3 -> ALL_TOURNAMENTS.first { it.tournamentId == "uefa_el" }
            39 -> ALL_TOURNAMENTS.first { it.tournamentId == "premier_league" }
            140 -> ALL_TOURNAMENTS.first { it.tournamentId == "laliga" }
            135 -> ALL_TOURNAMENTS.first { it.tournamentId == "serie_a" }
            78 -> ALL_TOURNAMENTS.first { it.tournamentId == "bundesliga" }
            61 -> ALL_TOURNAMENTS.first { it.tournamentId == "ligue_1" }
            // B. African & Arab Competitions
            12 -> ALL_TOURNAMENTS.first { it.tournamentId == "caf_cl" }
            20 -> ALL_TOURNAMENTS.first { it.tournamentId == "caf_confed" }
            200 -> ALL_TOURNAMENTS.first { it.tournamentId == "botola_pro" }
            307 -> ALL_TOURNAMENTS.first { it.tournamentId == "saudi_pro" }
            // C. International Official & Friendly Fixtures
            1, 4, 5, 6, 7, 9, 15, 29, 30, 31, 32, 34, 36 -> ALL_TOURNAMENTS.first { it.tournamentId == "intl_official" }
            10 -> ALL_TOURNAMENTS.first { it.tournamentId == "intl_friendly" }
            else -> matchTournamentCatalog("$country $leagueName")
        }
    }


    /**
     * Checks whether two channel names represent the exact same broadcaster & channel
     * across naming variations (e.g., `'beIN Sports max 5'`, `'beIN Sports max 05'`,
     * `'beIN Sports 5 max'`, `'beIN Sports 05 max'`, or `'AR| BEIN SPORTS 02 HD'` vs `'beIN Sports 2 HD'`).
     */
    fun areEquivalentMenaChannels(channelA: String, channelB: String): Boolean {
        if (channelA.equals(channelB, ignoreCase = true)) return true
        val profileA = normalizeChannelNameForFavoritesMatch(channelA)
        val profileB = normalizeChannelNameForFavoritesMatch(channelB)
        if (profileA.canonicalProvider.isBlank() || profileB.canonicalProvider.isBlank()) return false
        return profileA.canonicalKey == profileB.canonicalKey
    }

    /**
     * Deduplicates a list of channel options by canonical channel equivalence while preserving
     * the first (source-authoritative) label for each unique channel.
     */
    fun deduplicateMenaChannelOptions(channels: List<String>): List<String> {
        val result = mutableListOf<String>()
        for (raw in channels) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            if (result.none { existing -> areEquivalentMenaChannels(existing, trimmed) }) {
                result.add(trimmed)
            }
        }
        return result
    }

    /**
     * Strict Favorites-Only MENA Broadcaster Channel Matcher.
     *
     * Searches EXCLUSIVELY within the user's saved **Favorites** channels list (`isFavorite = true`).
     * Does NOT search the full Xtream catalog.
     *
     * Features:
     * 1. Recognizes naming, word-order, prefix, codec, and zero-padded number variations
     *    (such as `'AR| BEIN SPORTS 02 HD'`, `'[01] VIP | beIN Sports 2 FHD'`, `'beIN Sports Premium 2 HD'`,
     *    `'beIN Sports max 5'`, `'beIN Sports max 05'`, `'beIN Sports 5 max'`, and `'beIN Sports 05 max'`)
     *    as the exact same channel.
     * 2. Computes `optionsAvailableInFavorites`: the subset of `availableMenaChannelOptions` that currently
     *    have at least one matching stream in the user's Favorites, so the UI can highlight available options with a `★` badge.
     */
    suspend fun findMenaChannelsWithFavoritesPriority(
        playlistId: Long,
        match: FootballMatch,
        overrideChannelLabel: String? = null
    ): MenaChannelMatchResult = withContext(Dispatchers.IO) {
        val targetChannel = (overrideChannelLabel ?: match.beinChannel).trim()
        val baseOptions = deduplicateMenaChannelOptions(
            match.sourceTvChannels + listOf(match.beinChannel) + match.fallbackMenaChannels
        )

        // Update the corresponding option in availableMenaChannelOptions if targetChannel is a recognized variation
        // (e.g., 'beIN Sports 05 max' vs 'beIN Sports max 5') so the active option chip stays in sync.
        val updatedOptions = if (targetChannel.isBlank()) {
            baseOptions
        } else {
            var replacedEquivalent = false
            val mapped = baseOptions.map { option ->
                if (areEquivalentMenaChannels(option, targetChannel)) {
                    replacedEquivalent = true
                    targetChannel
                } else {
                    option
                }
            }
            if (replacedEquivalent) mapped else (listOf(targetChannel) + baseOptions).distinct()
        }

        // Tier 1: Search within the user's saved Favorites channels list first
        val allFavoriteStreams = streamDao.getFavoriteLiveStreamsOnce(playlistId)
        val favoriteMatches = matchFavoriteChannelsStrictly(allFavoriteStreams, targetChannel)

        // Tier 2: When not yet in Favorites, search the active playlist's Live TV catalog by provider keyword
        // and filter/rank through matchFavoriteChannelsStrictly so the user can 1-tap "Watch & Pin to Favorites"
        val liveCatalogCandidates = if (favoriteMatches.isEmpty() && playlistId > 0L && targetChannel.isNotBlank()) {
            val providerKeywords = extractProviderSearchKeywords(targetChannel)
            val rawCatalogStreams = providerKeywords
                .flatMap { keyword -> streamDao.searchLiveStreamsByKeyword(playlistId, keyword) }
                .distinctBy { it.id }
            matchFavoriteChannelsStrictly(rawCatalogStreams, targetChannel)
        } else {
            emptyList()
        }

        val optionsInFavorites = if (allFavoriteStreams.isEmpty()) {
            emptySet()
        } else {
            updatedOptions.filter { optionLabel ->
                matchFavoriteChannelsStrictly(allFavoriteStreams, optionLabel).isNotEmpty()
            }.toSet()
        }

        val resolvedProvider = detectMenaProviderFromLabel(targetChannel)

        MenaChannelMatchResult(
            favoriteMatches = favoriteMatches,
            livePlaylistCandidates = liveCatalogCandidates,
            resolvedChannelLabel = targetChannel,
            resolvedProviderName = resolvedProvider,
            usedMenaFallbackProvider = overrideChannelLabel != null &&
                !areEquivalentMenaChannels(targetChannel, match.beinChannel),
            availableMenaChannelOptions = updatedOptions,
            optionsAvailableInFavorites = optionsInFavorites
        )
    }

    /**
     * Extracts SQLite LIKE search keywords for the broadcaster in `channelLabel` so Tier 2 catalog lookup
     * only scans matching provider streams (`"bein"`, `"arryadia"`, `"ssc"`, `"ad sport"`, `"alkass"`, etc.).
     */
    internal fun extractProviderSearchKeywords(channelLabel: String): List<String> {
        val profile = normalizeChannelNameForFavoritesMatch(channelLabel)
        return when (profile.canonicalProvider) {
            "bein" -> listOf("bein", "be in")
            "arryadia" -> listOf("arryadia", "riyadia", "arriyadia")
            "tamazight" -> listOf("tamazight")
            "maghribia" -> listOf("maghribia")
            "ssc" -> listOf("ssc")
            "thmanyah" -> listOf("thmanyah")
            "adsport" -> listOf("ad sport", "abu dhabi")
            "starzplay" -> listOf("starz")
            "alkass" -> listOf("alkass", "al kass")
            "ontime" -> listOf("on time", "ontime")
            "dubaisport" -> listOf("dubai sport")
            "canalplus" -> listOf("canal")
            "tntsports" -> listOf("tnt sport", "bt sport")
            "skysports" -> listOf("sky sport")
            "movistar" -> listOf("movistar")
            "dazn" -> listOf("dazn")
            "premiersports" -> listOf("premier sport")
            "sporttv" -> listOf("sport tv")
            "ziggosport" -> listOf("ziggo")
            "ssport" -> listOf("s sport")
            "tabii" -> listOf("tabii", "trt")
            "cbssports" -> listOf("cbs", "paramount")
            "usanetwork" -> listOf("usa network", "peacock")
            "espn" -> listOf("espn")
            "tudn" -> listOf("tudn", "univision")
            else -> listOfNotNull(profile.canonicalProvider.takeIf { it.length >= 2 })
        }
    }

    /**
     * Normalizes both a Kickoff channel name and a Favorite channel's name before comparing:
     * 1. Converts to lowercase and strips diacritics.
     * 2. Isolates the substring starting at the MENA broadcaster keyword (`bein`, `arryadia`, `ssc`, `adsport`, etc.)
     *    so IPTV playlist numbers or category prefixes before the channel name (e.g. `"[01] AR | beIN Sports 02 HD"`,
     *    `"14 - VIP ┃ beIN Sports 1 FHD"`) never corrupt `channelNumbers`, while preserving any language prefix (`EN|`, `FR|`).
     * 3. Strips all IPTV codecs, resolutions, frame rates, audio tags, and server suffixes (`MP4A-LATM`, `H.264`, `HEVC`,
     *    `2160p`, `1080p`, `720p`, `50fps`, `Backup 1`, `Server 2`) BEFORE splitting letter-digit boundaries.
     * 4. Splits attached letter-digit tokens (e.g. `max05` -> `max 05`, `05max` -> `05 max`, `hd02` -> `hd 02`, `bein2` -> `bein 2`).
     * 5. Canonicalizes zero-padded channel numbers (`02` -> `2`, `05` -> `5`, `01` -> `1`) and extracts sub-brand
     *    (`max`, `extra`, `afc`, `premium`) and language (`en`, `fr`, `es`) tokens.
     */
    internal fun normalizeChannelNameForFavoritesMatch(rawName: String): NormalizedChannelProfile {
        val lowerFull = Normalizer.normalize(rawName, Normalizer.Form.NFD)
            .replace(REGEX_COMBINING_DIACRITICS, "")
            .lowercase(Locale.ROOT)

        // Detect if rawName has an explicit language tag in the prefix or body before stripping
        val hasExplicitEnglish = REGEX_EXPLICIT_ENGLISH.containsMatchIn(lowerFull)
        val hasExplicitFrench = REGEX_EXPLICIT_FRENCH.containsMatchIn(lowerFull)
        val hasExplicitSpanish = REGEX_EXPLICIT_SPANISH.containsMatchIn(lowerFull)
        val is4kFeed = REGEX_IS_4K_FEED.containsMatchIn(lowerFull)

        // Locate the start of the MENA broadcaster name so leading playlist numbers ("[01] VIP | ") are discarded
        val providerStartMatch = BROADCASTER_START_REGEX.find(lowerFull)
        val rawRelevantSubstring = if (providerStartMatch != null) {
            lowerFull.substring(providerStartMatch.range.first)
        } else {
            lowerFull
        }

        // Strip trailing fixture match titles (e.g. ": Real Madrid vs Milan" or "- Mainz 05 vs Bayern")
        // so numbers in club names never pollute channelNumbers
        val relevantSubstring = rawRelevantSubstring.replace(REGEX_TRAILING_FIXTURE_TITLE, " ")

        // 1. Strip codecs, audio formats, server/backup suffixes, and resolution tags BEFORE splitting letter-digit tokens
        val step1 = relevantSubstring
            .replace("mp4a-latm", " ")
            .replace(REGEX_AUDIO_VIDEO_CODECS, " ")
            .replace(REGEX_H26X_CHANNELS, " ")
            .replace(REGEX_RESOLUTION_FPS, " ")
            .replace(REGEX_SERVER_BACKUP_SUFFIX, " ")
            .replace(REGEX_COUNTRY_PREFIX_DELIM, " ")
            .replace(REGEX_CHANNEL_PUNCTUATION, " ")
            .replace(REGEX_NOISE_TAGS_PASS1, " ")

        // 2. Separate attached letter-digit boundaries (e.g., "max05" -> "max 05", "05max" -> "05 max", "hd02" -> "hd 02", "bein2" -> "bein 2")
        val step2 = step1
            .replace(REGEX_LETTER_TO_DIGIT, "$1 $2")
            .replace(REGEX_DIGIT_TO_LETTER, "$1 $2")
            .replace(REGEX_NOISE_TAGS_PASS2, " ")

        // 3. Common MENA & Global provider alias & sub-brand synonym normalization + zero-padded number canonicalization
        val cleaned = step2
            .replace(REGEX_ALIAS_BE_IN_SPORTS, "bein")
            .replace(REGEX_ALIAS_BEIN_SPORTS, "bein")
            .replace(REGEX_ALIAS_BE_IN, "bein")
            .replace(REGEX_ALIAS_ARRYADIA, "arryadia")
            .replace(REGEX_ALIAS_SSC_SPORTS, "ssc")
            .replace(REGEX_ALIAS_AD_SPORTS, "adsport")
            .replace(REGEX_ALIAS_ALKASS, "alkass")
            .replace(REGEX_ALIAS_ONTIME, "ontime")
            .replace(REGEX_ALIAS_STARZPLAY, "starzplay")
            .replace(REGEX_ALIAS_THMANYAH, "thmanyah")
            .replace(REGEX_ALIAS_DUBAI_SPORTS, "dubaisport")
            .replace(REGEX_ALIAS_CANAL_PLUS, "canalplus")
            .replace(REGEX_ALIAS_CANAL, "canalplus")
            .replace(REGEX_ALIAS_TNT_SPORTS, "tntsports")
            .replace(REGEX_ALIAS_SKY_SPORTS, "skysports")
            .replace(REGEX_ALIAS_MOVISTAR, "movistar")
            .replace(REGEX_ALIAS_DAZN, "dazn")
            .replace(REGEX_ALIAS_PREMIER_SPORTS, "premiersports")
            .replace(REGEX_ALIAS_SPORT_TV, "sporttv")
            .replace(REGEX_ALIAS_ZIGGO, "ziggosport")
            .replace(REGEX_ALIAS_S_SPORT, "ssport")
            .replace(REGEX_ALIAS_TABII, "tabii")
            .replace(REGEX_ALIAS_CBS_SPORTS, "cbssports")
            .replace(REGEX_ALIAS_USA_NETWORK, "usanetwork")
            .replace(REGEX_ALIAS_ESPN, "espn")
            .replace(REGEX_ALIAS_TUDN, "tudn")
            // Sub-brand synonym normalization
            .replace(REGEX_SUBBRAND_EXTRA, "extra")
            .replace(REGEX_SUBBRAND_MAX, "max")
            .replace(REGEX_SUBBRAND_PREMIUM, "premium")
            .replace(REGEX_SUBBRAND_AFC, "afc")
            // Number word normalization
            .replace(REGEX_NUM_ONE, "1")
            .replace(REGEX_NUM_TWO, "2")
            .replace(REGEX_NUM_THREE, "3")
            .replace(REGEX_NUM_FOUR, "4")
            .replace(REGEX_NUM_FIVE, "5")
            .replace(REGEX_NUM_SIX, "6")
            .replace(REGEX_NUM_SEVEN, "7")
            .replace(REGEX_NUM_EIGHT, "8")
            .replace(REGEX_NUM_NINE, "9")
            .replace(REGEX_NUM_TEN, "10")
            // Strip leading zeros on channel numbers ("05" -> "5", "02" -> "2", "01" -> "1", while "10" stays "10")
            .replace(REGEX_LEADING_ZEROS, "$1")
            .replace(REGEX_WHITESPACE, " ")
            .trim()

        val canonicalProvider = CANONICAL_PROVIDER_REGEXES.firstOrNull { (_, regex) ->
            regex.containsMatchIn(cleaned)
        }?.first ?: cleaned.split(" ").firstOrNull().orEmpty()

        val numbers = REGEX_WORD_DIGITS
            .findAll(cleaned)
            .map { matchResult ->
                val rawDigits = matchResult.groupValues[1]
                rawDigits.trimStart('0').ifEmpty { "0" }
            }
            .filter { numStr ->
                val n = numStr.toIntOrNull() ?: 0
                n in 1..99
            }
            .distinct()
            .toList()

        val subBrands = SUB_BRAND_TOKEN_REGEXES
            .filter { (_, regex) -> regex.containsMatchIn(cleaned) }
            .map { (token, _) -> token }
            .toSet()

        val languageTokens = buildSet {
            if (hasExplicitEnglish) add("en")
            if (hasExplicitFrench) add("fr")
            if (hasExplicitSpanish) add("es")
        }

        // Note: For beIN Sports MENA, "Premium 1..3" are the legacy names for flagship "beIN Sports 1..3 HD",
        // whereas "max", "extra", "afc" are distinct overflow/tournament sub-brands.
        val distinctSubBrandsForKey = subBrands - "premium"
        val canonicalKey = buildString {
            append(canonicalProvider)
            append("|nums=").append(numbers.sorted().joinToString(","))
            append("|brands=").append(distinctSubBrandsForKey.sorted().joinToString(","))
            append("|lang=").append(languageTokens.sorted().joinToString(","))
            if (is4kFeed && numbers.isEmpty()) {
                append("|4k=true")
            }
        }

        return NormalizedChannelProfile(
            normalizedText = cleaned,
            canonicalProvider = canonicalProvider,
            channelNumbers = numbers,
            subBrandTokens = subBrands,
            languageTokens = languageTokens,
            is4kFeed = is4kFeed,
            canonicalKey = canonicalKey
        )
    }

    /**
     * Multi-Tier Strict Favorites Channel Matcher (`matchFavoriteChannelsStrictly`):
     *
     * Matches the Kickoff `channelLabel` exclusively against the user's saved `favoriteStreams`:
     * - **Strict Provider & Number Isolation**:
     *   `"beIN Sports 1 HD"` / `"beIN Sports 1 4K"` ONLY matches channel `1` (`1` or `01`), and NEVER matches
     *   `"beIN Sports 10"`, `"beIN Sports 11"`, `"beIN Sports 12"`, or `"beIN Sports 4"`.
     * - **Prefix & Codec Immunity**:
     *   `"AR| BEIN SPORTS 02 HD"` (even with `MP4A-LATM` or `[01]` prefix) normalizes to `bein` + `["2"]`
     *   and matches `"beIN Sports 2 HD"` with top priority.
     * - **Sub-Brand Separation (`STANDARD`/`PREMIUM` vs `MAX` vs `EXTRA` vs `AFC`)**:
     *   - Non-sport beIN channels (`beIN Sports News`, `beIN Sports Global`, `beIN Sports NBA`) are excluded.
     *   - When the target channel is a standard flagship channel (`"beIN Sports 2 HD"`, `"beIN Sports 1 4K"`),
     *     Favorites that belong to overflow sub-brands (`Max`, `Extra`/`Xtra`, `AFC`) are strictly rejected so
     *     `Max 2` or `Xtra 2` never hijacks `beIN Sports 2 HD`.
     *   - `beIN Sports Premium 1..3` in Favorites is recognized as equivalent to flagship `beIN Sports 1..3 HD`.
     *   - When the target specifies an overflow sub-brand (e.g., `"beIN Sports max 5"` or `"beIN Sports 4 Max"`):
     *     - **Tier 1**: Exact sub-brand match (`Max 5`, `max 05`, `5 max`, `05 max`). If any Tier 1 match exists in Favorites,
     *       returns ONLY Tier 1 matches.
     *     - **Tier 2**: If the user has no `Max` channel for that number in Favorites, falls back to standard `"beIN Sports N HD"`
     *       with the exact same channel number (`4`).
     */
    internal fun matchFavoriteChannelsStrictly(
        favoriteStreams: List<StreamEntity>,
        channelLabel: String
    ): List<StreamEntity> {
        if (favoriteStreams.isEmpty()) return emptyList()
        val targetProfile = normalizeChannelNameForFavoritesMatch(channelLabel)
        if (targetProfile.canonicalProvider.isBlank()) return emptyList()

        val targetHardSubBrands = targetProfile.subBrandTokens intersect HARD_SUB_BRANDS

        data class RankedFavoriteMatch(
            val stream: StreamEntity,
            val tier: Int, // Tier 1 = Exact sub-brand & language, Tier 2 = Same sub-brand / alternate language, Tier 3 = Standard number fallback
            val score: Int
        )

        val matchedWithRank = favoriteStreams.mapNotNull { favStream ->
            val favProfile = normalizeChannelNameForFavoritesMatch(favStream.name)

            // 1. Canonical provider must match (after MENA alias normalization)
            if (favProfile.canonicalProvider != targetProfile.canonicalProvider) {
                return@mapNotNull null
            }

            // Exclude non-football beIN channels (News, Global, NBA) unless explicitly requested
            if (favProfile.subBrandTokens.any { it in NON_FOOTBALL_SUB_BRANDS } &&
                targetProfile.subBrandTokens.none { it in NON_FOOTBALL_SUB_BRANDS }
            ) {
                return@mapNotNull null
            }

            val favHardSubBrands = favProfile.subBrandTokens intersect HARD_SUB_BRANDS

            // 2. Strict Channel Number Check using word-boundary regex on zero-normalized numbers (\b1\b, \b2\b, \b5\b)
            if (targetProfile.channelNumbers.isNotEmpty()) {
                val isUnnumbered4kMatch = targetProfile.canonicalProvider == "bein" &&
                    targetProfile.is4kFeed &&
                    targetProfile.channelNumbers == listOf("1") &&
                    favProfile.is4kFeed &&
                    favProfile.channelNumbers.isEmpty() &&
                    favHardSubBrands.isEmpty()

                if (!isUnnumbered4kMatch) {
                    val allNumbersMatchWordBoundary = targetProfile.channelNumbers.all { num ->
                        Regex("""\b${Regex.escape(num)}\b""").containsMatchIn(favProfile.normalizedText)
                    }
                    if (!allNumbersMatchWordBoundary || favProfile.channelNumbers != targetProfile.channelNumbers) {
                        return@mapNotNull null
                    }
                }
            } else if (targetProfile.is4kFeed && targetProfile.canonicalProvider == "bein") {
                // Target is "beIN 4K" / "beIN Sports 4K": match either un-numbered 4K or channel 1
                val valid4kOrCh1 = (favProfile.is4kFeed && favProfile.channelNumbers.isEmpty()) ||
                    favProfile.channelNumbers == listOf("1")
                if (!valid4kOrCh1) return@mapNotNull null
            }

            // 3. Sub-brand & Language Tier Evaluation
            var matchTier = 1
            if (targetHardSubBrands.isEmpty()) {
                // Target is a STANDARD / PREMIUM / 4K / Language channel (e.g. "beIN Sports 2 HD", "beIN Sports 1 4K", "SSC 1 HD").
                // NEVER allow overflow sub-brands ("max", "extra", "afc") to match a standard channel!
                if (favHardSubBrands.isNotEmpty() && targetProfile.channelNumbers.isNotEmpty()) {
                    return@mapNotNull null
                }
            } else {
                // Target explicitly requests a hard sub-brand ("max", "extra", or "afc")
                when {
                    favHardSubBrands == targetHardSubBrands -> {
                        // Exact sub-brand match (e.g., 'beIN Sports max 5' -> 'beIN Sports max 05', '5 max', '05 max')
                        matchTier = 1
                    }
                    favHardSubBrands.isEmpty() && targetProfile.canonicalProvider == "bein" -> {
                        // Fallback to standard flagship channel with the exact same number ONLY if no exact sub-brand exists in Favorites
                        matchTier = 3
                    }
                    else -> {
                        // Conflicting sub-brand (e.g., target is 'Max' but Favorite is 'Extra' or 'AFC') -> reject
                        return@mapNotNull null
                    }
                }
            }

            // 4. Language Feed Check (English / French / Arabic default)
            val languageBonus: Int
            if (targetProfile.languageTokens.isNotEmpty()) {
                if (favProfile.languageTokens == targetProfile.languageTokens) {
                    languageBonus = 35
                } else if (favProfile.languageTokens.isEmpty()) {
                    if (matchTier == 1) matchTier = 2
                    languageBonus = 0
                } else {
                    // Target is English but Favorite is French (or vice versa) -> reject if standard number
                    return@mapNotNull null
                }
            } else {
                // Target is default/Arabic feed (e.g. "beIN Sports 2 HD"): prefer default/Arabic Favorites over EN/FR feeds
                if (favProfile.languageTokens.isEmpty()) {
                    languageBonus = 25
                } else {
                    if (matchTier == 1) matchTier = 2
                    languageBonus = -15
                }
            }

            // 5. Rank within tier by sub-brand exactness + video quality: 4K/UHD -> FHD/1080 -> HD -> SD
            val lowerRaw = favStream.name.lowercase(Locale.ROOT)
            var qualityScore = 100 + languageBonus
            if (targetHardSubBrands.isNotEmpty() && favHardSubBrands == targetHardSubBrands) {
                qualityScore += 50
            }
            if (targetProfile.is4kFeed && favProfile.is4kFeed) {
                qualityScore += 45
            }
            if (lowerRaw.contains("4k") || lowerRaw.contains("uhd") || lowerRaw.contains("2160")) qualityScore += 30
            else if (lowerRaw.contains("fhd") || lowerRaw.contains("1080")) qualityScore += 20
            else if (lowerRaw.contains("hd") || lowerRaw.contains("720")) qualityScore += 10

            RankedFavoriteMatch(
                stream = favStream,
                tier = matchTier,
                score = qualityScore
            )
        }

        if (matchedWithRank.isEmpty()) return emptyList()

        // Always return the highest priority tier available in Favorites:
        // If Tier 1 matches exist (exact sub-brand & language), never mix in Tier 2 or Tier 3 fallback streams!
        val bestTier = matchedWithRank.minOf { it.tier }
        val filteredMatches = matchedWithRank.filter { it.tier == bestTier }

        return filteredMatches
            .sortedWith(compareByDescending<RankedFavoriteMatch> { it.score }.thenBy { it.stream.name })
            .map { it.stream }
    }

    fun detectMenaProviderFromLabel(channelLabel: String): String {
        val lower = channelLabel.lowercase(Locale.ROOT)
        return when {
            lower.contains("arryadia") || lower.contains("riyadia") || lower.contains("snrt") || lower.contains("al aoula") || lower.contains("tamazight") || lower.contains("maghribia") ->
                "Arryadia / SNRT (Morocco)"
            lower.contains("ssc") || lower.contains("thmanyah") || lower.contains("shahid") ->
                "SSC Sports (MENA)"
            lower.contains("ad sport") || lower.contains("abu dhabi") || lower.contains("starz") ->
                "AD Sports / STARZPLAY"
            lower.contains("kass") || lower.contains("alkass") ->
                "Alkass Sports (MENA)"
            lower.contains("on time") || lower.contains("ontime") ->
                "ON Time Sports (MENA)"
            lower.contains("dubai sport") ->
                "Dubai Sports (MENA)"
            else ->
                "beIN Sports MENA"
        }
    }

    private fun normalizeIsoInput(isoString: String): String {
        var cleaned = isoString.trim()
        // Normalize fractional seconds (.000Z -> Z) and +00:00 -> Z for reliable SimpleDateFormat parsing
        cleaned = cleaned.replace(Regex("""\.\d+(Z|[+-]\d{2}:?\d{2})"""), "$1")
        if (cleaned.endsWith("+00:00") || cleaned.endsWith("-00:00")) {
            cleaned = cleaned.dropLast(6) + "Z"
        } else if (Regex(""".*[+-]\d{2}:\d{2}$""").matches(cleaned)) {
            val tzPart = cleaned.takeLast(6).replace(":", "")
            cleaned = cleaned.dropLast(6) + tzPart
        }
        return cleaned
    }

    private fun formatIsoToMoroccoTime(isoString: String): String {
        if (isoString.isBlank()) return "20:00"
        val normalized = normalizeIsoInput(isoString)
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mmZ",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm"
        )
        for (pattern in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed: Date = parser.parse(normalized) ?: continue
                return KickoffTimeEngine.formatLocalKickoffTime(parsed.time, "Africa/Casablanca")
            } catch (_: Exception) {
            }
        }
        return "20:00"
    }

    private fun extractBeinHint(beinLabel: String): String {
        return beinLabel
            .lowercase(Locale.ROOT)
            .replace("bein sports", "")
            .replace("bein", "")
            .replace("mena", "")
            .replace("arryadia", "")
            .replace("snrt", "")
            .replace("tamazight", "")
            .replace("ssc", "")
            .replace("ad sports", "")
            .replace("alkass", "")
            .replace("al kass", "")
            .replace("hd", "")
            .replace("live", "")
            .replace("tnt", "")
            .trim()
            .ifBlank { "1" }
    }

    internal fun parseIsoToEpochMs(
        isoString: String,
        dayTab: MatchDayTab = MatchDayTab.TODAY,
        fallbackMoroccoTime: String = "20:00"
    ): Long {
        if (isoString.isNotBlank()) {
            val normalized = normalizeIsoInput(isoString)
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mmZ",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm"
            )
            for (pattern in patterns) {
                try {
                    val parser = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val parsed: Date = parser.parse(normalized) ?: continue
                    return parsed.time
                } catch (_: Exception) {
                }
            }
        }
        return deriveDefaultKickoffEpochMs(dayTab, fallbackMoroccoTime)
    }

    private fun matchTournamentBySportsDbIdOrName(
        sportsDbLeagueId: String,
        rawLeagueName: String
    ): TournamentCatalogItem? {
        if (sportsDbLeagueId.isNotBlank()) {
            val byId = ALL_TOURNAMENTS.firstOrNull { it.sportsDbLeagueId == sportsDbLeagueId }
            if (byId != null) return byId
        }
        return matchTournamentCatalog(rawLeagueName, sportsDbLeagueId = sportsDbLeagueId)
    }

    internal fun matchTournamentCatalog(
        rawLeague: String,
        espnSlug: String = "",
        sportsDbLeagueId: String = ""
    ): TournamentCatalogItem? = Companion.matchTournamentCatalog(rawLeague, espnSlug, sportsDbLeagueId)

    private fun formatIsoToMoroccoDate(isoString: String): String =
        Companion.formatIsoToMoroccoDate(isoString)

    companion object {
        private const val KEY_ONBOARDING_COMPLETED = "has_completed_teams_onboarding_v1"
        private const val KEY_COUNTRY_ONBOARDING_COMPLETED = "has_completed_country_zone_onboarding_v1"
        private const val KEY_SELECTED_COUNTRY_CODE = "user_selected_country_code_v1"
        private const val KEY_SELECTED_SEASON_TIME_MODE = "user_selected_season_time_mode_v1"
        private const val KEY_MANUAL_TIME_OFFSET_MINUTES = "user_manual_time_offset_minutes_v1"
        internal const val KEY_MA_2026C_OFFSET_MIGRATED = "kickoff_ma_2026c_offset_migrated_v1"
        private const val LIVE_STREAMS_SNAPSHOT_CACHE_TTL_MS = 60_000L

        internal fun isMatchStaleLive(
            match: FootballMatch,
            nowMs: Long,
            staleLiveMaxAgeMs: Long = 210L * 60_000L
        ): Boolean {
            return (match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME) &&
                match.kickoffEpochMs > 0L &&
                (nowMs - match.kickoffEpochMs) > staleLiveMaxAgeMs &&
                !match.liveMinuteOrBadge.contains("ET", ignoreCase = true) &&
                !match.liveMinuteOrBadge.contains("PEN", ignoreCase = true)
        }

        internal fun findTournamentsNeedingReconciliation(
            matches: List<FootballMatch>,
            nowMs: Long,
            pastKickoffGraceMs: Long = 15L * 60_000L,
            staleLiveMaxAgeMs: Long = 210L * 60_000L
        ): Set<String> {
            val tournaments = LinkedHashSet<String>()
            for (match in matches) {
                val isPastKickoffUpcoming =
                    match.status == MatchStatus.UPCOMING &&
                        match.kickoffEpochMs > 0L &&
                        nowMs > match.kickoffEpochMs + pastKickoffGraceMs
                val isStaleLive = isMatchStaleLive(
                    match = match,
                    nowMs = nowMs,
                    staleLiveMaxAgeMs = staleLiveMaxAgeMs
                )
                if ((isPastKickoffUpcoming || isStaleLive) && match.tournamentId.isNotBlank()) {
                    tournaments.add(match.tournamentId)
                }
            }
            return tournaments
        }

        // API #1: SportAPI.ai Base URL & 2,000 req/day ceiling
        const val SPORTAPI_BASE_URL = "https://sportapi.ai/api"
        private const val SPORTAPI_MAX_REQ_PER_DAY = 2000

        // API #2: TheSportsDB Free v1 API with shared public key 123 & 30 req/min ceiling
        const val THESPORTSDB_API_KEY = "123"
        const val THESPORTSDB_BASE_URL = "https://www.thesportsdb.com/api/v1/json/$THESPORTSDB_API_KEY"
        const val BOTOLA_PRO_SPORTSDB_LEAGUE_ID = "4520"
        internal const val THESPORTSDB_MAX_REQ_PER_MINUTE = 30

        // API #3: API-Football v3 (100 req/day free tier: cap background schedule calls at 4/day, reserving 96/day for Match Center 1-call dossiers)
        const val API_FOOTBALL_BASE_URL = "https://v3.football.api-sports.io"
        internal const val API_FOOTBALL_DAY_CACHE_TTL_MS = 6 * 60 * 60 * 1000L
        internal const val MAX_BACKGROUND_SCHEDULE_CALLS_PER_DAY = 4
        internal const val API_FOOTBALL_RESERVED_FOR_DOSSIERS = 96
        internal const val API_FOOTBALL_MAX_DAILY_TOTAL = 100
        internal const val API_FOOTBALL_MAX_DAILY_BACKGROUND = MAX_BACKGROUND_SCHEDULE_CALLS_PER_DAY
        private val sharedApiFootballDailyCounter = AtomicInteger(0)
        private val sharedApiFootballBackgroundCounter = AtomicInteger(0)
        internal val sharedApiFootballRemainingQuota = AtomicInteger(100)

        // API #4: Football-Data.org v4 (10 req/min free tier)
        const val FOOTBALL_DATA_BASE_URL = "https://api.football-data.org/v4"
        internal const val FOOTBALL_DATA_MAX_REQ_PER_MINUTE = 10
        private val sharedFootballDataRequestTimestamps = ConcurrentLinkedDeque<Long>()

        const val SOFASCORE_BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        const val SOFASCORE_REFERER = "https://www.sofascore.com/"

        private val sharedSportsDbRequestTimestamps = ConcurrentLinkedDeque<Long>()

        internal fun resolveApiFootballKey(): String {
            return KickoffSourceMonitor.resolveCompanionActiveKey(KickoffProviderId.API_FOOTBALL)
        }

        internal fun resolveFootballDataKey(): String {
            return KickoffSourceMonitor.resolveCompanionActiveKey(KickoffProviderId.FOOTBALL_DATA_ORG)
        }

        internal fun resolveSportApiKey(): String {
            return KickoffSourceMonitor.resolveCompanionActiveKey(KickoffProviderId.SPORT_API_AI)
        }

        internal fun isApiFootballKeyConfigured(): Boolean = resolveApiFootballKey().isNotEmpty()

        internal fun updateApiFootballRemainingQuota(remainingHeader: String?) {
            val parsed = remainingHeader?.trim()?.toIntOrNull()
            if (parsed != null && parsed >= 0) {
                sharedApiFootballRemainingQuota.set(parsed)
            }
        }

        @Synchronized
        internal fun tryAcquireSharedApiFootballPermit(isMatchCenterDossier: Boolean = false): Boolean {
            val remaining = sharedApiFootballRemainingQuota.get()
            if (!isMatchCenterDossier) {
                if (remaining <= API_FOOTBALL_RESERVED_FOR_DOSSIERS) return false
                if (sharedApiFootballBackgroundCounter.get() >= MAX_BACKGROUND_SCHEDULE_CALLS_PER_DAY) return false
            } else {
                if (remaining <= 0) return false
            }
            val currentTotal = sharedApiFootballDailyCounter.get()
            val limit = if (isMatchCenterDossier) API_FOOTBALL_MAX_DAILY_TOTAL else MAX_BACKGROUND_SCHEDULE_CALLS_PER_DAY
            if (currentTotal >= limit) return false
            if (!isMatchCenterDossier) {
                sharedApiFootballBackgroundCounter.incrementAndGet()
            }
            sharedApiFootballDailyCounter.incrementAndGet()
            sharedApiFootballRemainingQuota.updateAndGet { (it - 1).coerceAtLeast(0) }
            return true
        }

        @Synchronized
        internal fun tryAcquireSharedFootballDataPermit(): Boolean {
            val now = System.currentTimeMillis()
            while (true) {
                val oldest = sharedFootballDataRequestTimestamps.peekFirst() ?: break
                if (now - oldest > 60_000L) {
                    sharedFootballDataRequestTimestamps.pollFirst()
                } else {
                    break
                }
            }
            if (sharedFootballDataRequestTimestamps.size >= FOOTBALL_DATA_MAX_REQ_PER_MINUTE) {
                return false
            }
            sharedFootballDataRequestTimestamps.addLast(now)
            return true
        }

        @Synchronized
        internal fun tryAcquireSharedSportsDbPermit(): Boolean {
            val now = System.currentTimeMillis()
            while (true) {
                val oldest = sharedSportsDbRequestTimestamps.peekFirst() ?: break
                if (now - oldest > 60_000L) {
                    sharedSportsDbRequestTimestamps.pollFirst()
                } else {
                    break
                }
            }
            if (sharedSportsDbRequestTimestamps.size >= THESPORTSDB_MAX_REQ_PER_MINUTE) {
                return false
            }
            sharedSportsDbRequestTimestamps.addLast(now)
            return true
        }

        @Synchronized
        internal fun resetSharedSportsDbRateLimiterForTests() {
            sharedSportsDbRequestTimestamps.clear()
            sharedFootballDataRequestTimestamps.clear()
            sharedApiFootballDailyCounter.set(0)
            sharedApiFootballBackgroundCounter.set(0)
            sharedApiFootballRemainingQuota.set(100)
        }

        internal val SOFASCORE_KNOWN_TV_CHANNELS = mapOf(
            1320L to "beIN Sports 1 HD",
            1321L to "beIN Sports 2 HD",
            1322L to "beIN Sports 3 HD",
            1323L to "beIN Sports 4 HD",
            1324L to "beIN Sports 5 HD",
            1325L to "beIN Sports 6 HD",
            1326L to "beIN Sports 7 HD",
            1327L to "beIN Sports 8 HD",
            1328L to "beIN Sports 9 HD",
            1329L to "beIN Sports 1 English",
            1330L to "beIN Sports 1 French",
            2801L to "Arryadia HD",
            2802L to "Arryadia TNT",
            3101L to "SSC 1 HD",
            3102L to "SSC Extra 1",
            3201L to "AD Sports Premium 1",
            3202L to "AD Sports Premium 2"
        )

        internal fun parseSofascoreCountryChannelsJson(
            rawJson: String,
            zone: UserCountryZone,
            stationNameResolver: (Long) -> String = { SOFASCORE_KNOWN_TV_CHANNELS[it].orEmpty() }
        ): List<String> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            return parseSofascoreCountryChannelsJson(root, zone, stationNameResolver)
        }

        internal fun parseSofascoreCountryChannelsJson(
            root: JSONObject?,
            zone: UserCountryZone,
            stationNameResolver: (Long) -> String = { SOFASCORE_KNOWN_TV_CHANNELS[it].orEmpty() }
        ): List<String> {
            if (root == null) return emptyList()
            val countryChannelsObj = root.optJSONObject("countryChannels")
                ?: root.optJSONObject("channels")
                ?: return emptyList()

            val candidateCodes = buildList {
                add(zone.countryCode.uppercase(Locale.ROOT))
                if (zone.countryCode.equals("GB", ignoreCase = true)) {
                    add("UK")
                    add("EN")
                }
                if (zone.macroRegion == BroadcastMacroRegion.MENA) {
                    addAll(listOf("MA", "QA", "SA", "AE", "EG", "DZ", "TN", "KW"))
                }
            }.distinct()

            val resolvedChannels = mutableListOf<String>()
            for (code in candidateCodes) {
                val arr = countryChannelsObj.optJSONArray(code)
                    ?: countryChannelsObj.optJSONArray(code.lowercase(Locale.ROOT))
                    ?: continue
                for (i in 0 until arr.length()) {
                    val objItem = arr.optJSONObject(i)
                    if (objItem != null) {
                        val name = objItem.optString(
                            "name",
                            objItem.optString(
                                "channelName",
                                objItem.optString(
                                    "strChannel",
                                    objItem.optJSONObject("channel")?.optString("name", "").orEmpty()
                                )
                            )
                        ).trim()
                        if (name.isNotBlank()) {
                            resolvedChannels.add(name)
                            continue
                        }
                        val id = objItem.optLong("id", objItem.optLong("channelId", 0L))
                        if (id > 0L) {
                            val stationName = stationNameResolver(id).trim()
                            if (stationName.isNotBlank()) {
                                resolvedChannels.add(stationName)
                            }
                        }
                        continue
                    }

                    val rawStr = arr.optString(i, "").trim()
                    if (rawStr.isBlank()) continue
                    val asId = rawStr.toLongOrNull()
                    if (asId != null) {
                        val stationName = stationNameResolver(asId).trim()
                        if (stationName.isNotBlank()) {
                            resolvedChannels.add(stationName)
                        }
                    } else {
                        resolvedChannels.add(rawStr)
                    }
                }
                // If non-MENA zone found explicit channels for its exact country, stop early
                if (zone.macroRegion != BroadcastMacroRegion.MENA && resolvedChannels.isNotEmpty()) {
                    break
                }
            }
            return resolvedChannels.distinct()
        }

        private val IGNORED_TEAM_TOKENS = setOf(
            "fc", "ac", "ca", "club", "cf", "sc", "as", "rs", "de", "al", "el",
            "fk", "sk", "gnk", "bsc", "sv", "vfb", "vfl", "tsg", "ud", "cd", "rcd", "rc",
            "ogc", "losc", "osc", "sl", "cp", "bc", "acf", "ss", "ssc", "afc", "cfc", "sfc",
            "kv", "krc", "rotterdam", "eindhoven", "amsterdam", "lisbon", "lissabon",
            "1", "05", "04"
        )

        private val MENA_BROADCASTER_KEYWORDS = listOf(
            "bein",
            "be in",
            "arryadia",
            "riyadia",
            "snrt",
            "al aoula",
            "tamazight",
            "maghribia",
            "ssc",
            "thmanyah",
            "shahid",
            "ad sport",
            "abu dhabi",
            "starz",
            "alkass",
            "al kass",
            "on time",
            "ontime",
            "dubai sport",
            "sharjah sport",
            "kuwait sport",
            "oman sport",
            "bahrain sport",
            "iraqia",
            "watania"
        )

        private val HARD_SUB_BRANDS = setOf("max", "extra", "afc")
        private val NON_FOOTBALL_SUB_BRANDS = setOf("news", "global", "nba")

        private val BROADCASTER_START_REGEX = Regex(
            """\b(be\s*in|bein|arryadia|arriyadia|riyadia|al\s*riyadia|snrt|al\s*aoula|tamazight|maghribia|ssc|thmanyah|shahid|ad\s*sport|abu\s*dhabi|starz|alkass|al\s*kass|on\s*time|ontime|dubai\s*sport|sharjah\s*sport|kuwait\s*sport|oman\s*sport|bahrain\s*sport|iraqia|watania|canal\+|canal\s*plus|canal|tnt\s*sport|bt\s*sport|sky\s*sport|movistar|dazn|premier\s*sport|sport\s*tv|ziggo|s\s*sport|tabii|trt|cbs\s*sport|paramount|usa\s*network|peacock|espn|tudn|univision)\b"""
        )

        // Pre-compiled hot-loop regexes for team & IPTV channel normalization (zero per-call Regex allocations)
        private val REGEX_COMBINING_DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val REGEX_ARABIC_TASHKEEL = Regex("[\\u064B-\\u065F\\u0670]")
        private val REGEX_NATIONAL_TEAM_WORDS = Regex("\\b(national\\s+team|mens?\\s+national\\s+team)\\b")
        private val REGEX_NON_ALPHANUM_SPACE = Regex("[^a-z0-9\\u0600-\\u06FF\\s]")
        private val REGEX_WHITESPACE = Regex("""\s+""")

        private val REGEX_EXPLICIT_ENGLISH = Regex("""\b(english|eng|en)\b""")
        private val REGEX_EXPLICIT_FRENCH = Regex("""\b(french|fra|fr)\b""")
        private val REGEX_EXPLICIT_SPANISH = Regex("""\b(spanish|espanol|esp|es)\b""")
        private val REGEX_IS_4K_FEED = Regex("""\b(4k|uhd|2160p|2160)\b""")
        private val REGEX_TRAILING_FIXTURE_TITLE = Regex("""[:|┃\-]\s*[^:|┃]+\b(?:vs\.?|v\.?)\b.*$""")
        private val REGEX_AUDIO_VIDEO_CODECS = Regex("""\b(mp4a|mpeg4|mpeg2|hevc|avc|vp9|av1|aac|ac3|eac3|latm|dd\+?|dolby)\b""")
        private val REGEX_H26X_CHANNELS = Regex("""\b([hx]\.?26[45]|5\.1|2\.0)\b""")
        private val REGEX_RESOLUTION_FPS = Regex("""\b(2160p|2160|1080p|1080i|1080|720p|720|576p|576|480p|480|50fps|60fps|25fps|30fps|fps)\b""")
        private val REGEX_SERVER_BACKUP_SUFFIX = Regex("""\b(server|srv|backup|bkp|source|src|feed|stream|ch)\s*#?\s*\d+\b""")
        private val REGEX_COUNTRY_PREFIX_DELIM = Regex("""\b(ar|ma|mar|dz|tn|eg|ksa|ae|qa|fr|en|uk|us)\s*[:|┃\-]""")
        private val REGEX_CHANNEL_PUNCTUATION = Regex("""[|┃\[\]()/\\:_\-+.,]+""")
        private val REGEX_NOISE_TAGS_PASS1 = Regex("""\b(hevc|4k|fhd|uhd|hd|sd|h265|h264|x265|x264|tnt|vip|raw|live|mena|arabia|connect|ar|ara|arabic|ma|mar|low|med|high)\b""")
        private val REGEX_LETTER_TO_DIGIT = Regex("""([a-z])(\d)""")
        private val REGEX_DIGIT_TO_LETTER = Regex("""(\d)([a-z])""")
        private val REGEX_NOISE_TAGS_PASS2 = Regex("""\b(hevc|4k|fhd|uhd|hd|sd|tnt|vip|raw|live|mena|arabia|connect|english|eng|en|french|fra|fr|spanish|espanol|esp|es|ar|ara|arabic|ma|mar)\b""")

        private val REGEX_ALIAS_BE_IN_SPORTS = Regex("""\bbe\s*in\s*sports?\b""")
        private val REGEX_ALIAS_BEIN_SPORTS = Regex("""\bbein\s*sports?\b""")
        private val REGEX_ALIAS_BE_IN = Regex("""\bbe\s*in\b""")
        private val REGEX_ALIAS_ARRYADIA = Regex("""\b(al\s*riyadia|arriyadia|riyadia|snrt|al\s*aoula)\b""")
        private val REGEX_ALIAS_SSC_SPORTS = Regex("""\bssc\s*sports?\b""")
        private val REGEX_ALIAS_AD_SPORTS = Regex("""\b(abu\s*dhabi\s*sports?|ad\s*sports?)\b""")
        private val REGEX_ALIAS_ALKASS = Regex("""\bal\s*kass(\s*sports?)?\b""")
        private val REGEX_ALIAS_ONTIME = Regex("""\bon\s*time(\s*sports?)?\b""")
        private val REGEX_ALIAS_STARZPLAY = Regex("""\bstarz\s*play(\s*sports?)?\b""")
        private val REGEX_ALIAS_THMANYAH = Regex("""\bthmanyah(\s*sports?)?\b""")
        private val REGEX_ALIAS_DUBAI_SPORTS = Regex("""\bdubai\s*sports?\b""")
        private val REGEX_ALIAS_CANAL_PLUS = Regex("""\bcanal\s*plus\b""")
        private val REGEX_ALIAS_CANAL = Regex("""\bcanal\b""")
        private val REGEX_ALIAS_TNT_SPORTS = Regex("""\b(tnt\s*sports?|bt\s*sports?)\b""")
        private val REGEX_ALIAS_SKY_SPORTS = Regex("""\bsky\s*sports?\b""")
        private val REGEX_ALIAS_MOVISTAR = Regex("""\bmovistar(\s*plus)?\b""")
        private val REGEX_ALIAS_DAZN = Regex("""\bdazn\b""")
        private val REGEX_ALIAS_PREMIER_SPORTS = Regex("""\bpremier\s*sports?\b""")
        private val REGEX_ALIAS_SPORT_TV = Regex("""\bsport\s*tv\b""")
        private val REGEX_ALIAS_ZIGGO = Regex("""\bziggo(\s*sport)?\b""")
        private val REGEX_ALIAS_S_SPORT = Regex("""\bs\s*sport\b""")
        private val REGEX_ALIAS_TABII = Regex("""\b(tabii(\s*spor)?|trt(\s*spor)?)\b""")
        private val REGEX_ALIAS_CBS_SPORTS = Regex("""\b(cbs\s*sports?|paramount)\b""")
        private val REGEX_ALIAS_USA_NETWORK = Regex("""\b(usa\s*network|peacock)\b""")
        private val REGEX_ALIAS_ESPN = Regex("""\bespn\b""")
        private val REGEX_ALIAS_TUDN = Regex("""\b(tudn|univision)\b""")

        private val REGEX_SUBBRAND_EXTRA = Regex("""\b(xtra|extra)\b""")
        private val REGEX_SUBBRAND_MAX = Regex("""\b(maxx|max)\b""")
        private val REGEX_SUBBRAND_PREMIUM = Regex("""\b(prem|premium)\b""")
        private val REGEX_SUBBRAND_AFC = Regex("""\b(asia|asian)\b""")

        private val REGEX_NUM_ONE = Regex("""\bone\b""")
        private val REGEX_NUM_TWO = Regex("""\btwo\b""")
        private val REGEX_NUM_THREE = Regex("""\bthree\b""")
        private val REGEX_NUM_FOUR = Regex("""\bfour\b""")
        private val REGEX_NUM_FIVE = Regex("""\bfive\b""")
        private val REGEX_NUM_SIX = Regex("""\bsix\b""")
        private val REGEX_NUM_SEVEN = Regex("""\bseven\b""")
        private val REGEX_NUM_EIGHT = Regex("""\beight\b""")
        private val REGEX_NUM_NINE = Regex("""\bnine\b""")
        private val REGEX_NUM_TEN = Regex("""\bten\b""")
        private val REGEX_LEADING_ZEROS = Regex("""\b0+([1-9]\d*)\b""")
        private val REGEX_WORD_DIGITS = Regex("""\b(\d+)\b""")

        private val CANONICAL_PROVIDER_REGEXES: List<Pair<String, Regex>> = listOf(
            "bein" to Regex("""\bbein\b"""),
            "arryadia" to Regex("""\barryadia\b"""),
            "tamazight" to Regex("""\btamazight\b"""),
            "maghribia" to Regex("""\bmaghribia\b"""),
            "ssc" to Regex("""\bssc\b"""),
            "thmanyah" to Regex("""\bthmanyah\b"""),
            "adsport" to Regex("""\badsport\b"""),
            "starzplay" to Regex("""\bstarzplay\b"""),
            "alkass" to Regex("""\balkass\b"""),
            "ontime" to Regex("""\bontime\b"""),
            "dubaisport" to Regex("""\bdubaisport\b"""),
            "canalplus" to Regex("""\bcanalplus\b"""),
            "tntsports" to Regex("""\btntsports\b"""),
            "skysports" to Regex("""\bskysports\b"""),
            "movistar" to Regex("""\bmovistar\b"""),
            "dazn" to Regex("""\bdazn\b"""),
            "premiersports" to Regex("""\bpremiersports\b"""),
            "sporttv" to Regex("""\bsporttv\b"""),
            "ziggosport" to Regex("""\bziggosport\b"""),
            "ssport" to Regex("""\bssport\b"""),
            "tabii" to Regex("""\btabii\b"""),
            "cbssports" to Regex("""\bcbssports\b"""),
            "usanetwork" to Regex("""\busanetwork\b"""),
            "espn" to Regex("""\bespn\b"""),
            "tudn" to Regex("""\btudn\b""")
        )

        private val SUB_BRAND_TOKEN_REGEXES: List<Pair<String, Regex>> = listOf(
            "premium" to Regex("""\bpremium\b"""),
            "extra" to Regex("""\bextra\b"""),
            "max" to Regex("""\bmax\b"""),
            "afc" to Regex("""\bafc\b"""),
            "news" to Regex("""\bnews\b"""),
            "global" to Regex("""\bglobal\b"""),
            "nba" to Regex("""\bnba\b""")
        )

        private val DEFAULT_GENERATED_POOL_CHANNELS = setOf(
            "beIN Sports 1 HD",
            "beIN Sports 2 HD",
            "beIN Sports 3 HD",
            "beIN Sports 4 HD",
            "beIN Sports 5 HD",
            "beIN Sports 6 HD",
            "beIN Sports 7 HD",
            "beIN Sports 8 HD",
            "beIN Sports 9 HD",
            "beIN Sports 1 4K",
            "beIN Sports 1 Max",
            "beIN Sports 2 Max",
            "beIN Sports 3 Max",
            "beIN Sports 4 Max",
            "beIN Sports 5 Max",
            "beIN Sports 6 Max",
            "beIN Sports Max 4",
            "beIN Sports Max 5",
            "beIN Sports 1 Extra",
            "beIN Sports 2 Extra",
            "beIN Sports 3 Extra",
            "beIN Sports 4 Extra",
            "beIN Sports 5 Extra",
            "beIN Sports Xtra 1",
            "beIN Sports Xtra 2",
            "beIN Sports 1 English",
            "beIN Sports 2 English",
            "beIN Sports 1 French",
            "Arryadia HD",
            "Arryadia TNT",
            "Al Aoula HD",
            "Tamazight HD",
            "SNRT Live",
            "AD Sports Premium 1",
            "AD Sports Premium 2",
            "STARZPLAY",
            "SSC 1 HD",
            "SSC 2 HD",
            "SSC Extra 1",
            "SSC Extra 2",
            "Thmanyah Sports 1",
            "ON Time Sports 1"
        )

        val APPROVED_TIER_1_TOURNAMENT_IDS = setOf(
            "uefa_cl",
            "uefa_el",
            "premier_league",
            "laliga",
            "serie_a",
            "bundesliga",
            "ligue_1",
            "caf_cl",
            "caf_confed",
            "botola_pro",
            "saudi_pro",
            "intl_official",
            "intl_friendly"
        )

        fun deriveDefaultKickoffEpochMs(dayTab: MatchDayTab, moroccoTimeHHmm: String): Long {
            val cleaned = moroccoTimeHHmm.trim()
            val parts = cleaned.split(":")
            val hour = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: 20
            val minute = parts.getOrNull(1)?.take(2)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
            val nowMs = System.currentTimeMillis()
            val offsetMs = KickoffTimeEngine.resolveOffsetMillis("Africa/Casablanca", nowMs, 0)
            val refTz = TimeZone.getTimeZone("UTC").apply { rawOffset = offsetMs }
            val cal = Calendar.getInstance(refTz).apply {
                add(Calendar.DAY_OF_YEAR, dayTab.dayOffset)
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }

        fun formatDynamicKickoffTime(kickoffEpochMs: Long, zone: UserCountryZone, isSummer: Boolean): String =
            com.example.data.repository.formatDynamicKickoffTime(kickoffEpochMs, zone, isSummer)

        fun formatDynamicKickoffTime(
            kickoffEpochMs: Long,
            zone: UserCountryZone,
            seasonTimeMode: SeasonTimeMode
        ): String = com.example.data.repository.formatDynamicKickoffTime(kickoffEpochMs, zone, seasonTimeMode)

        private val YOUTH_OR_RESERVE_TOKEN_REGEX = Regex(
            """\b(u17|u18|u19|u20|u21|u22|u23|u-17|u-18|u-19|u-20|u-21|u-22|u-23|under\s*\d+|youth|academy|reserves?|eds|pl2|premier\s+league\s+2|premier\s+league\s+cup|development|efl\s+trophy|women'?s?|feminine|féminine|femenina|femminile|frauen|ladies|girls)\b""",
            RegexOption.IGNORE_CASE
        )

        private val TEAM_RESERVE_SUFFIX_REGEX = Regex(
            """(?:\s+(?:b|ii|iii|u\d{2}|reserves?|youth|women|w|ladies)|\s*\((?:w|women|reserves?|u\d{2})\))$""",
            RegexOption.IGNORE_CASE
        )

        fun isSeniorFirstTeamFixture(
            homeTeamName: String,
            awayTeamName: String,
            rawLeagueName: String = "",
            stageOrRound: String = ""
        ): Boolean {
            val h = homeTeamName.trim()
            val a = awayTeamName.trim()
            if (h.isBlank() || a.isBlank()) return false
            if (YOUTH_OR_RESERVE_TOKEN_REGEX.containsMatchIn(h) ||
                YOUTH_OR_RESERVE_TOKEN_REGEX.containsMatchIn(a) ||
                YOUTH_OR_RESERVE_TOKEN_REGEX.containsMatchIn(rawLeagueName) ||
                YOUTH_OR_RESERVE_TOKEN_REGEX.containsMatchIn(stageOrRound)
            ) {
                return false
            }
            if (TEAM_RESERVE_SUFFIX_REGEX.containsMatchIn(h) ||
                TEAM_RESERVE_SUFFIX_REGEX.containsMatchIn(a)
            ) {
                return false
            }
            return true
        }

        internal fun formatIsoToMoroccoDate(isoString: String): String {
            val trimmed = isoString.trim()
            if (trimmed.isBlank()) return ""
            if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) {
                return trimmed
            }
            var cleaned = trimmed.replace(Regex("""\.\d+(Z|[+-]\d{2}:?\d{2})"""), "$1")
            if (cleaned.endsWith("+00:00") || cleaned.endsWith("-00:00")) {
                cleaned = cleaned.dropLast(6) + "Z"
            } else if (Regex(""".*[+-]\d{2}:\d{2}$""").matches(cleaned)) {
                val tzPart = cleaned.takeLast(6).replace(":", "")
                cleaned = cleaned.dropLast(6) + tzPart
            }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mmZ",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                try {
                    val parser = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val parsed: Date = parser.parse(cleaned) ?: continue
                    return KickoffTimeEngine.formatLocalIsoDate(parsed.time, "Africa/Casablanca")
                } catch (_: Exception) {
                }
            }
            return ""
        }

        internal fun parseRawIsoToUtcEpochMs(rawIso: String): Long? {
            val trimmed = rawIso.trim()
            if (trimmed.isBlank() || Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) {
                return null
            }
            var cleaned = trimmed.replace(Regex("""\.\d+(Z|[+-]\d{2}:?\d{2})"""), "$1")
            if (cleaned.endsWith("+00:00") || cleaned.endsWith("-00:00")) {
                cleaned = cleaned.dropLast(6) + "Z"
            } else if (Regex(""".*[+-]\d{2}:\d{2}$""").matches(cleaned)) {
                val tzPart = cleaned.takeLast(6).replace(":", "")
                cleaned = cleaned.dropLast(6) + tzPart
            }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mmZ",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm"
            )
            for (pattern in patterns) {
                try {
                    val parser = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val parsed: Date = parser.parse(cleaned) ?: continue
                    return parsed.time
                } catch (_: Exception) {
                }
            }
            return null
        }

        fun doesEventMatchExpectedIsoDate(
            rawIsoOrDate: String,
            expectedIsoDate: String?,
            rawFallbackDate: String = "",
            timeZoneId: String = java.time.ZoneId.systemDefault().id,
            manualOffsetMinutes: Int = 0
        ): Boolean {
            val expected = expectedIsoDate?.trim().orEmpty()
            if (expected.isBlank()) return true
            val parsedEpochMs = parseRawIsoToUtcEpochMs(rawIsoOrDate)
            if (parsedEpochMs != null && parsedEpochMs > 0L) {
                return KickoffTimeEngine.isEpochInLocalDay(
                    kickoffEpochMs = parsedEpochMs,
                    localIsoDate = expected,
                    timeZoneId = timeZoneId,
                    manualOffsetMinutes = manualOffsetMinutes
                )
            }
            val trimmed = rawIsoOrDate.trim()
            if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) {
                return trimmed == expected
            }
            val fallbackDate = rawFallbackDate.trim().take(10)
            if (fallbackDate.isNotBlank()) {
                return fallbackDate == expected
            }
            return false
        }

        /**
         * Strict Tier-1 Tournament Catalog Matcher:
         * - Eliminates youth/reserve/women competitions BEFORE checking slug/leagueId metadata
         * - Eliminates 2nd-division leagues (`Ligue 2`, `LaLiga Hypermotion`, `Segunda`, `Primera Federación`, `Championship`, `League One`, `League Two`, `Serie B`, `2. Bundesliga`)
         * - Eliminates wrong regional/country leagues (`Côte d'Ivoire`, `Ivory Coast`, `Algeria`, `Congo`, `Andorra`, `Brazil Serie A`, `Scottish Premier`, `Austrian Bundesliga`, etc.)
         */
        fun matchTournamentCatalog(
            rawLeague: String,
            espnSlug: String = "",
            sportsDbLeagueId: String = ""
        ): TournamentCatalogItem? {
            val lower = rawLeague.trim().lowercase(Locale.ROOT)
                .replace(Regex("\\s+"), " ")

            // Reject youth, women, reserve, futsal, or development tiers globally BEFORE slug/id matching
            if (lower.isNotBlank() && YOUTH_OR_RESERVE_TOKEN_REGEX.containsMatchIn(lower)) {
                return null
            }

            val slug = espnSlug.trim().lowercase(Locale.ROOT)
            val sdbId = sportsDbLeagueId.trim()
            if (slug.isNotEmpty() || sdbId.isNotEmpty()) {
                val exactByMeta = ALL_TOURNAMENTS.firstOrNull {
                    (slug.isNotEmpty() && it.espnSlug.equals(slug, ignoreCase = true)) ||
                        (sdbId.isNotEmpty() && it.sportsDbLeagueId == sdbId)
                }
                if (exactByMeta != null) return exactByMeta
            }

            if (lower.isBlank()) return null

            // 1. French Ligue 1 (`espnSlug == "fra.1"`, `sportsDbLeagueId == "4334"`)
            val isRejectedLigue1 = lower.contains("côte d'ivoire") ||
                lower.contains("cote d'ivoire") ||
                lower.contains("cote divoire") ||
                lower.contains("ivory coast") ||
                lower.contains("ivoirienne") ||
                lower.contains("algeria") ||
                lower.contains("algérie") ||
                lower.contains("algerie") ||
                lower.contains("congo") ||
                lower.contains("ligue 2") ||
                lower.contains("tunisia") ||
                lower.contains("tunisie") ||
                lower.contains("senegal") ||
                lower.contains("sénégal") ||
                lower.contains("mali") ||
                lower.contains("guinea") ||
                lower.contains("guinée") ||
                lower.contains("cameroon") ||
                lower.contains("cameroun") ||
                lower.contains("burkina") ||
                lower.contains("niger") ||
                lower.contains("benin") ||
                lower.contains("togo") ||
                lower.contains("gabon") ||
                lower.contains("mauritania") ||
                lower.contains("haiti") ||
                lower.contains("romania") ||
                lower.contains("indonesia")
            if (!isRejectedLigue1 && (
                    slug == "fra.1" ||
                        sdbId == "4334" ||
                        lower.contains("french ligue 1") ||
                        lower.contains("france ligue 1") ||
                        (lower.contains("france") && lower.contains("ligue 1")) ||
                        lower.contains("ligue 1 mcdonald") ||
                        lower.contains("ligue 1 uber")
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "ligue_1" }
            }

            // 2. Spanish LaLiga Primera (`espnSlug == "esp.1"`, `sportsDbLeagueId == "4335"`)
            val isRejectedLaLiga = lower.contains("hypermotion") ||
                lower.contains("segunda") ||
                lower.contains("federacion") ||
                lower.contains("federación") ||
                lower.contains("rfef") ||
                lower.contains("andorra") ||
                lower.contains("laliga 2") ||
                lower.contains("la liga 2") ||
                lower.contains("smartbank") ||
                lower.contains("adelante") ||
                lower.contains("tercera") ||
                lower.contains("costa rica") ||
                lower.contains("argentina") ||
                lower.contains("colombia") ||
                lower.contains("mexico") ||
                lower.contains("venezuela") ||
                lower.contains("ecuador") ||
                lower.contains("chile") ||
                lower.contains("peru") ||
                lower.contains("uruguay") ||
                lower.contains("paraguay") ||
                lower.contains("bolivia")
            if (!isRejectedLaLiga && (
                    slug == "esp.1" ||
                        sdbId == "4335" ||
                        lower == "laliga" ||
                        lower == "la liga" ||
                        lower.contains("laliga ea sports") ||
                        lower.contains("la liga ea sports") ||
                        lower.contains("spanish la liga") ||
                        lower.contains("spanish laliga") ||
                        lower.contains("spain la liga") ||
                        lower.contains("spain laliga") ||
                        lower.contains("spanish primera") ||
                        lower.contains("spain primera")
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "laliga" }
            }

            // 3. English Premier League (`espnSlug == "eng.1"`, `sportsDbLeagueId == "4328"`)
            val isRejectedPremierLeague = lower.contains("championship") ||
                lower.contains("league one") ||
                lower.contains("league two") ||
                lower.contains("national league") ||
                lower.contains("premier league 2") ||
                lower.contains("pl2") ||
                lower.contains("scotland") ||
                lower.contains("scottish") ||
                lower.contains("egypt") ||
                lower.contains("russia") ||
                lower.contains("ukraine") ||
                lower.contains("israel") ||
                lower.contains("wales") ||
                lower.contains("welsh") ||
                lower.contains("ireland") ||
                lower.contains("canada") ||
                lower.contains("canadian") ||
                lower.contains("south africa") ||
                lower.contains("ghana") ||
                lower.contains("nigeria") ||
                lower.contains("kenya") ||
                lower.contains("uganda") ||
                lower.contains("zambia") ||
                lower.contains("ethiopia") ||
                lower.contains("tanzania") ||
                lower.contains("jamaica") ||
                lower.contains("trinidad") ||
                lower.contains("barbados") ||
                lower.contains("belize") ||
                lower.contains("bermuda") ||
                lower.contains("antigua") ||
                lower.contains("guyana") ||
                lower.contains("suriname") ||
                lower.contains("singapore") ||
                lower.contains("hong kong") ||
                lower.contains("thai") ||
                lower.contains("malaysia") ||
                lower.contains("india") ||
                lower.contains("bangladesh") ||
                lower.contains("kazakhstan") ||
                lower.contains("armenia") ||
                lower.contains("azerbaijan") ||
                lower.contains("belarus") ||
                lower.contains("georgia") ||
                lower.contains("iceland") ||
                lower.contains("faroe") ||
                lower.contains("malta") ||
                lower.contains("bosnia") ||
                lower.contains("kuwait") ||
                lower.contains("bahrain") ||
                lower.contains("jordan") ||
                lower.contains("lebanon") ||
                lower.contains("syria") ||
                lower.contains("iraq") ||
                lower.contains("oman") ||
                lower.contains("libya") ||
                lower.contains("sudan") ||
                lower.contains("zimbabwe") ||
                lower.contains("botswana") ||
                lower.contains("namibia") ||
                lower.contains("rwanda") ||
                lower.contains("burundi")
            if (!isRejectedPremierLeague && (
                    slug == "eng.1" ||
                        sdbId == "4328" ||
                        lower.contains("english premier league") ||
                        lower.contains("england premier league") ||
                        (lower.contains("england") && lower.contains("premier league")) ||
                        lower.contains("barclays premier league")
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "premier_league" }
            }

            // 4. Italian Serie A (`espnSlug == "ita.1"`, `sportsDbLeagueId == "4332"`)
            val isRejectedSerieA = lower.contains("serie b") ||
                lower.contains("serie c") ||
                lower.contains("serie d") ||
                lower.contains("brazil") ||
                lower.contains("brasil") ||
                lower.contains("brasileiro") ||
                lower.contains("brasileirao") ||
                lower.contains("ecuador")
            if (!isRejectedSerieA && (
                    slug == "ita.1" ||
                        sdbId == "4332" ||
                        lower.contains("italian serie a") ||
                        lower.contains("italy serie a") ||
                        (lower.contains("italy") && lower.contains("serie a")) ||
                        lower.contains("serie a enilive") ||
                        lower.contains("serie a tim")
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "serie_a" }
            }

            // 5. German Bundesliga (`espnSlug == "ger.1"`, `sportsDbLeagueId == "4331"`)
            val isRejectedBundesliga = lower.contains("2. bundesliga") ||
                lower.contains("2 bundesliga") ||
                lower.contains("bundesliga 2") ||
                lower.contains("3. liga") ||
                lower.contains("austria") ||
                lower.contains("austrian") ||
                lower.contains("oesterreich") ||
                lower.contains("österreich") ||
                lower.contains("admiral")
            if (!isRejectedBundesliga && (
                    slug == "ger.1" ||
                        sdbId == "4331" ||
                        lower == "1. bundesliga" ||
                        lower.contains("german bundesliga") ||
                        lower.contains("germany bundesliga") ||
                        (lower.contains("germany") && lower.contains("bundesliga")) ||
                        lower.contains("germany 1. bundesliga")
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "bundesliga" }
            }

            // 6. Moroccan Botola Pro (`espnSlug == "mar.1"`, `sportsDbLeagueId == "4520"`)
            val isRejectedBotola = lower.contains("botola 2") ||
                lower.contains("division 2") ||
                lower.contains("amateur")
            if (!isRejectedBotola && (
                    slug == "mar.1" ||
                        sdbId == "4520" ||
                        lower.contains("botola") ||
                        lower.contains("moroccan") ||
                        (lower.contains("morocco") && lower.contains("pro"))
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "botola_pro" }
            }

            // 7a. CAF Confederation Cup (`espnSlug == "caf.confed"`, `sportsDbLeagueId == "4487"`)
            if (slug == "caf.confed" ||
                sdbId == "4487" ||
                lower.contains("caf confederation") ||
                lower.contains("confederation cup") ||
                lower.contains("confederations cup")
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "caf_confed" }
            }

            // 7b. CAF Champions League (`espnSlug == "caf.champions"`, `sportsDbLeagueId == "4486"`)
            if (slug == "caf.champions" ||
                sdbId == "4486" ||
                lower.contains("caf champions")
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "caf_cl" }
            }

            // 8. UEFA Champions League (`espnSlug == "uefa.champions"`, `sportsDbLeagueId == "4480"`)
            val isRejectedUcl = lower.contains("afc") ||
                lower.contains("concacaf") ||
                lower.contains("ofc") ||
                lower.contains("caf")
            if (!isRejectedUcl && (
                    slug == "uefa.champions" ||
                        sdbId == "4480" ||
                        lower.contains("uefa champions") ||
                        lower == "champions league" ||
                        (lower.contains("europe") && lower.contains("champions league"))
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "uefa_cl" }
            }

            // 9. Roshn Saudi League (`espnSlug == "ksa.1"`, `sportsDbLeagueId == "4668"`)
            val isRejectedSaudi = lower.contains("division 1") ||
                lower.contains("first division") ||
                lower.contains("yelo")
            if (!isRejectedSaudi && (
                    slug == "ksa.1" ||
                        sdbId == "4668" ||
                        lower.contains("saudi pro") ||
                        lower.contains("roshn") ||
                        (lower.contains("saudi") && lower.contains("professional league"))
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "saudi_pro" }
            }

            // 10. UEFA Europa League (`espnSlug == "uefa.europa"`, `sportsDbLeagueId == "4481"`)
            if (slug == "uefa.europa" ||
                sdbId == "4481" ||
                lower.contains("uefa europa") ||
                lower == "europa league" ||
                (lower.contains("europa league") && !lower.contains("conference"))
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "uefa_el" }
            }

            // 11. International Friendlies (`espnSlug == "fifa.friendly"`, `sportsDbLeagueId == "4569"`)
            if (!lower.contains("club") && (
                    slug == "fifa.friendly" ||
                        sdbId == "4569" ||
                        lower.contains("international friendl") ||
                        lower == "friendlies" ||
                        lower == "friendly" ||
                        (lower.contains("world") && lower.contains("friendl"))
                )
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "intl_friendly" }
            }

            // 12. International Official Fixtures (World Cup, Qualifiers, AFCON, Euro, Nations League, Copa America, Asian Cup)
            if (slug.startsWith("fifa.") ||
                sdbId == "4429" ||
                lower.contains("world cup") ||
                lower.contains("wc qual") ||
                lower.contains("africa cup of nations") ||
                lower.contains("afcon") ||
                lower.contains("nations league") ||
                lower.contains("uefa euro") ||
                lower.contains("euro qual") ||
                lower.contains("euro ") ||
                lower.contains("european championship") ||
                lower.contains("copa america") ||
                lower.contains("copa américa") ||
                lower.contains("asian cup")
            ) {
                return ALL_TOURNAMENTS.first { it.tournamentId == "intl_official" }
            }

            return null
        }

        private val FOREIGN_NON_MOROCCAN_CLUB_KEYWORDS = listOf(
            "mokawloon", "egypt telecom", "we sc", "al ahly", "zamalek", "pyramids",
            "al masry", "ismaily", "ceramica", "cleopatra", "enppi", "smouha",
            "ghazl el mahalla", "pharco", "el gouna", "modern sport", "future fc",
            "zed fc", "petrojet", "haras el hodood", "tala'ea", "talaea el gaish",
            "bank el ahly", "national bank of egypt", "wadi degla", "el dakhleya",
            "arab contractors", "ittihad alexandria", "al ittihad", "al hilal", "al nassr"
        )

        private val FOREIGN_NON_ENGLISH_PL_CLUB_KEYWORDS = listOf(
            "arnett gardens", "waterhouse", "mount pleasant", "portmore", "cavalier",
            "harbour view", "tivoli gardens", "humble lions", "dunbeholden", "vere united",
            "molynes", "montego bay", "chapelton", "racing united", "treasure beach",
            "lime hall", "mokawloon", "egypt telecom", "al ahly", "zamalek", "pyramids"
        )

        private val SECOND_TIER_SANDBOX_CLUB_KEYWORDS = listOf(
            "hull city", "coventry", "sunderland", "leeds united", "middlesbrough", "burnley",
            "sheffield wednesday", "west brom", "blackburn", "norwich", "watford", "plymouth",
            "portsmouth", "derby county", "oxford united", "luton", "stoke city", "swansea",
            "cardiff", "preston", "qpr", "millwall", "bristol city", "troyes", "racing santander",
            "malaga", "deportivo la coruna", "deportivo a coruna", "deportivo a coruña",
            "deportivo coruna", "real zaragoza", "sporting gijon", "levante", "elche",
            "eibar", "almeria", "granada", "cadiz", "tenerife", "albirex"
        )

        private val FIRST_DIVISION_FILTERED_LEAGUES = setOf(
            "premier_league", "laliga", "ligue_1", "serie_a", "bundesliga"
        )

        fun isValidFixtureForTournament(
            tournament: TournamentCatalogItem,
            homeTeamName: String,
            awayTeamName: String,
            rawCountry: String = "",
            rawLeagueName: String = "",
            stageOrRound: String = ""
        ): Boolean {
            if (!isSeniorFirstTeamFixture(homeTeamName, awayTeamName, rawLeagueName, stageOrRound)) {
                return false
            }
            val countryLower = rawCountry.trim().lowercase(Locale.ROOT)
            val combinedTeams = Normalizer.normalize(
                "${homeTeamName.lowercase(Locale.ROOT)} ${awayTeamName.lowercase(Locale.ROOT)}",
                Normalizer.Form.NFD
            ).replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

            if (tournament.tournamentId in FIRST_DIVISION_FILTERED_LEAGUES &&
                SECOND_TIER_SANDBOX_CLUB_KEYWORDS.any { combinedTeams.contains(it) }
            ) {
                return false
            }

            return when (tournament.tournamentId) {
                "botola_pro" -> {
                    if (countryLower.isNotBlank() &&
                        !countryLower.contains("morocco") &&
                        !countryLower.contains("maroc")
                    ) {
                        return false
                    }
                    FOREIGN_NON_MOROCCAN_CLUB_KEYWORDS.none { combinedTeams.contains(it) }
                }
                "premier_league" -> {
                    if (countryLower.isNotBlank() &&
                        !countryLower.contains("england") &&
                        !countryLower.contains("united kingdom") &&
                        !countryLower.contains("great britain") &&
                        countryLower != "uk"
                    ) {
                        return false
                    }
                    FOREIGN_NON_ENGLISH_PL_CLUB_KEYWORDS.none { combinedTeams.contains(it) }
                }
                "laliga" -> {
                    countryLower.isBlank() || countryLower.contains("spain") || countryLower.contains("espana") || countryLower.contains("españa")
                }
                "serie_a" -> {
                    countryLower.isBlank() || countryLower.contains("italy") || countryLower.contains("italia")
                }
                "bundesliga" -> {
                    countryLower.isBlank() || countryLower.contains("germany") || countryLower.contains("deutschland")
                }
                "ligue_1" -> {
                    countryLower.isBlank() || countryLower.contains("france")
                }
                "saudi_pro" -> {
                    countryLower.isBlank() || countryLower.contains("saudi")
                }
                else -> true
            }
        }

        val ALL_TOURNAMENTS = listOf(
            // A. European Competitions (First Divisions & Elite UEFA Only)
            TournamentCatalogItem(
                tournamentId = "uefa_cl",
                name = "UEFA Champions League",
                countryOrRegion = "Europe",
                espnSlug = "uefa.champions",
                sportsDbLeagueId = "4480",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Sports 3 HD", "beIN Sports 4 HD", "beIN Sports 5 HD", "beIN Sports 6 HD", "beIN Sports 1 4K"),
                fallbackMenaPool = listOf("beIN Sports 2 HD", "beIN Sports 3 HD", "beIN Sports 1 English", "beIN Sports 1 4K"),
                defaultSortOrder = 1,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "uefa_el",
                name = "UEFA Europa League",
                countryOrRegion = "Europe",
                espnSlug = "uefa.europa",
                sportsDbLeagueId = "4481",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Sports 3 HD", "beIN Sports 4 HD", "beIN Sports 5 HD", "beIN Sports 6 HD"),
                fallbackMenaPool = listOf("beIN Sports 2 HD", "beIN Sports 3 HD", "beIN Sports Xtra 1"),
                defaultSortOrder = 2,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "premier_league",
                name = "Premier League",
                countryOrRegion = "England",
                espnSlug = "eng.1",
                sportsDbLeagueId = "4328",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Sports 3 HD", "beIN Sports 4 HD", "beIN Sports 1 English", "beIN Sports 1 4K"),
                fallbackMenaPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Sports 1 English"),
                defaultSortOrder = 3,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "laliga",
                name = "LaLiga EA Sports",
                countryOrRegion = "Spain",
                espnSlug = "esp.1",
                sportsDbLeagueId = "4335",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 3 HD", "beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Sports 4 HD", "beIN Sports 1 4K"),
                fallbackMenaPool = listOf("beIN Sports 3 HD", "beIN Sports 1 HD", "beIN Sports 1 4K"),
                defaultSortOrder = 4,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "serie_a",
                name = "Serie A",
                countryOrRegion = "Italy",
                espnSlug = "ita.1",
                sportsDbLeagueId = "4332",
                primaryMenaProvider = "AD Sports / STARZPLAY",
                defaultBeinPool = listOf("AD Sports Premium 1", "AD Sports Premium 2", "STARZPLAY"),
                fallbackMenaPool = listOf("AD Sports Premium 2", "STARZPLAY"),
                defaultSortOrder = 5,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "bundesliga",
                name = "Bundesliga",
                countryOrRegion = "Germany",
                espnSlug = "ger.1",
                sportsDbLeagueId = "4331",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 5 HD", "beIN Sports 6 HD", "beIN Sports 4 HD", "beIN Sports Xtra 1", "beIN Sports Max 5"),
                fallbackMenaPool = listOf("beIN Sports 5 HD", "beIN Sports 6 HD", "beIN Sports Xtra 1"),
                defaultSortOrder = 6,
                category = CompetitionCategory.EUROPEAN
            ),
            TournamentCatalogItem(
                tournamentId = "ligue_1",
                name = "Ligue 1 McDonald's",
                countryOrRegion = "France",
                espnSlug = "fra.1",
                sportsDbLeagueId = "4334",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 4 HD", "beIN Sports 2 HD", "beIN Sports 1 French", "beIN Sports 5 HD", "beIN Sports Max 4"),
                fallbackMenaPool = listOf("beIN Sports 4 HD", "beIN Sports 1 French", "beIN Sports Max 4"),
                defaultSortOrder = 7,
                category = CompetitionCategory.EUROPEAN
            ),
            // B. African & Arab Competitions
            TournamentCatalogItem(
                tournamentId = "caf_cl",
                name = "CAF Champions League",
                countryOrRegion = "Africa",
                espnSlug = "caf.champions",
                sportsDbLeagueId = "4486",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 6 HD", "beIN Sports 5 HD", "Arryadia TNT", "ON Time Sports 1"),
                fallbackMenaPool = listOf("Arryadia TNT", "ON Time Sports 1", "beIN Sports 5 HD"),
                defaultSortOrder = 8,
                category = CompetitionCategory.AFRICAN_ARAB
            ),
            TournamentCatalogItem(
                tournamentId = "caf_confed",
                name = "CAF Confederation Cup",
                countryOrRegion = "Africa",
                espnSlug = "caf.confed",
                sportsDbLeagueId = "4487",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 6 HD", "beIN Sports 5 HD", "Arryadia TNT", "ON Time Sports 1"),
                fallbackMenaPool = listOf("Arryadia TNT", "ON Time Sports 1", "beIN Sports 5 HD"),
                defaultSortOrder = 9,
                category = CompetitionCategory.AFRICAN_ARAB
            ),
            TournamentCatalogItem(
                tournamentId = "botola_pro",
                name = "Botola Pro Inwi",
                countryOrRegion = "Morocco",
                espnSlug = "mar.1",
                sportsDbLeagueId = "4520",
                primaryMenaProvider = "Arryadia / SNRT",
                defaultBeinPool = listOf("Arryadia HD", "Arryadia TNT", "Al Aoula HD", "Tamazight HD"),
                fallbackMenaPool = listOf("Arryadia TNT", "Al Aoula HD", "Tamazight HD", "SNRT Live"),
                defaultSortOrder = 10,
                category = CompetitionCategory.AFRICAN_ARAB
            ),
            TournamentCatalogItem(
                tournamentId = "saudi_pro",
                name = "Roshn Saudi League",
                countryOrRegion = "Saudi Arabia",
                espnSlug = "ksa.1",
                sportsDbLeagueId = "4668",
                primaryMenaProvider = "SSC Sports",
                defaultBeinPool = listOf("SSC 1 HD", "SSC Extra 1", "SSC Extra 2", "Thmanyah Sports 1"),
                fallbackMenaPool = listOf("SSC Extra 1", "SSC Extra 2", "Thmanyah Sports 1"),
                defaultSortOrder = 11,
                category = CompetitionCategory.AFRICAN_ARAB
            ),
            // C. International Fixtures (Filtered by Dynamic FIFA World Ranking Top-N per Confederation)
            TournamentCatalogItem(
                tournamentId = "intl_official",
                name = "International Official Fixtures",
                countryOrRegion = "International",
                espnSlug = "fifa.worldq.caf",
                sportsDbLeagueId = "4429",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "Arryadia TNT", "SSC 1 HD"),
                fallbackMenaPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "Arryadia TNT"),
                defaultSortOrder = 12,
                category = CompetitionCategory.INTERNATIONAL
            ),
            TournamentCatalogItem(
                tournamentId = "intl_friendly",
                name = "International Friendlies",
                countryOrRegion = "International",
                espnSlug = "fifa.friendly",
                sportsDbLeagueId = "4569",
                primaryMenaProvider = "beIN Sports MENA",
                defaultBeinPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "Arryadia TNT"),
                fallbackMenaPool = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "Arryadia TNT"),
                defaultSortOrder = 13,
                category = CompetitionCategory.INTERNATIONAL
            )
        )

        val GLOBAL_TEAM_INDEX = listOf(
            // Global & European Clubs
            FootballTeam("team_realmadrid", "Real Madrid", "RMA", "https://a.espncdn.com/i/teamlogos/soccer/500/86.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_barcelona", "FC Barcelona", "BAR", "https://a.espncdn.com/i/teamlogos/soccer/500/83.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_atletico", "Atlético Madrid", "ATM", "https://a.espncdn.com/i/teamlogos/soccer/500/1068.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_sevilla", "Sevilla FC", "SEV", "https://a.espncdn.com/i/teamlogos/soccer/500/243.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_realsociedad", "Real Sociedad", "RSO", "https://a.espncdn.com/i/teamlogos/soccer/500/89.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_villarreal", "Villarreal CF", "VIL", "https://a.espncdn.com/i/teamlogos/soccer/500/102.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_betis", "Real Betis", "BET", "https://a.espncdn.com/i/teamlogos/soccer/500/244.png", "Spain", "LaLiga EA Sports"),
            FootballTeam("team_mancity", "Manchester City", "MCI", "https://a.espncdn.com/i/teamlogos/soccer/500/382.png", "England", "Premier League"),
            FootballTeam("team_arsenal", "Arsenal", "ARS", "https://a.espncdn.com/i/teamlogos/soccer/500/359.png", "England", "Premier League"),
            FootballTeam("team_liverpool", "Liverpool", "LIV", "https://a.espncdn.com/i/teamlogos/soccer/500/364.png", "England", "Premier League"),
            FootballTeam("team_chelsea", "Chelsea", "CHE", "https://a.espncdn.com/i/teamlogos/soccer/500/363.png", "England", "Premier League"),
            FootballTeam("team_manutd", "Manchester United", "MUN", "https://a.espncdn.com/i/teamlogos/soccer/500/360.png", "England", "Premier League"),
            FootballTeam("team_tottenham", "Tottenham Hotspur", "TOT", "https://a.espncdn.com/i/teamlogos/soccer/500/367.png", "England", "Premier League"),
            FootballTeam("team_newcastle", "Newcastle United", "NEW", "https://a.espncdn.com/i/teamlogos/soccer/500/361.png", "England", "Premier League"),
            FootballTeam("team_astonvilla", "Aston Villa", "AVL", "https://a.espncdn.com/i/teamlogos/soccer/500/362.png", "England", "Premier League"),
            FootballTeam("team_psg", "Paris Saint-Germain", "PSG", "https://a.espncdn.com/i/teamlogos/soccer/500/160.png", "France", "Ligue 1 McDonald's"),
            FootballTeam("team_marseille", "Olympique de Marseille", "OM", "https://a.espncdn.com/i/teamlogos/soccer/500/176.png", "France", "Ligue 1 McDonald's"),
            FootballTeam("team_monaco", "AS Monaco", "ASM", "https://a.espncdn.com/i/teamlogos/soccer/500/174.png", "France", "Ligue 1 McDonald's"),
            FootballTeam("team_lyon", "Olympique Lyonnais", "OL", "https://a.espncdn.com/i/teamlogos/soccer/500/167.png", "France", "Ligue 1 McDonald's"),
            FootballTeam("team_lille", "LOSC Lille", "LIL", "https://a.espncdn.com/i/teamlogos/soccer/500/166.png", "France", "Ligue 1 McDonald's"),
            FootballTeam("team_bayern", "Bayern Munich", "BAY", "https://a.espncdn.com/i/teamlogos/soccer/500/132.png", "Germany", "Bundesliga"),
            FootballTeam("team_dortmund", "Borussia Dortmund", "BVB", "https://a.espncdn.com/i/teamlogos/soccer/500/124.png", "Germany", "Bundesliga"),
            FootballTeam("team_leverkusen", "Bayer Leverkusen", "B04", "https://a.espncdn.com/i/teamlogos/soccer/500/131.png", "Germany", "Bundesliga"),
            FootballTeam("team_leipzig", "RB Leipzig", "RBL", "https://a.espncdn.com/i/teamlogos/soccer/500/11420.png", "Germany", "Bundesliga"),
            FootballTeam("team_inter", "Inter Milan", "INT", "https://a.espncdn.com/i/teamlogos/soccer/500/110.png", "Italy", "Serie A"),
            FootballTeam("team_acmilan", "AC Milan", "MIL", "https://a.espncdn.com/i/teamlogos/soccer/500/103.png", "Italy", "Serie A"),
            FootballTeam("team_juventus", "Juventus", "JUV", "https://a.espncdn.com/i/teamlogos/soccer/500/111.png", "Italy", "Serie A"),
            FootballTeam("team_napoli", "Napoli", "NAP", "https://a.espncdn.com/i/teamlogos/soccer/500/114.png", "Italy", "Serie A"),
            FootballTeam("team_roma", "AS Roma", "ROM", "https://a.espncdn.com/i/teamlogos/soccer/500/104.png", "Italy", "Serie A"),
            // Moroccan, African & Arab Clubs (with TheSportsDB `/tiny` badges)
            FootballTeam("team_raja", "Raja Club Athletic", "RCA", "https://r2.thesportsdb.com/images/media/team/badge/xsuwtw1473538028.png/tiny", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_wydad", "Wydad AC", "WAC", "https://r2.thesportsdb.com/images/media/team/badge/vwpvry1467462651.png/tiny", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_far", "AS FAR Rabat", "FAR", "https://r2.thesportsdb.com/images/media/team/badge/k7333w1579976542.png/tiny", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_berkane", "RS Berkane", "RSB", "https://r2.thesportsdb.com/images/media/team/badge/8y9v5v1547392341.png/tiny", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_fus", "FUS Rabat", "FUS", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_mas", "MAS Fès", "MAS", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_irt", "Ittihad Tanger", "IRT", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_husa", "Hassania Agadir", "HUSA", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_ocs", "Olympic Safi", "OCS", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_mat", "Moghreb Tétouan", "MAT", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_codm", "CODM Meknès", "CODM", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_difaa", "Difaâ Hassani El Jadidi", "DHJ", "", "Morocco", "Botola Pro Inwi"),
            FootballTeam("team_alahly", "Al Ahly SC", "AHL", "https://r2.thesportsdb.com/images/media/team/badge/17499d1547391568.png/tiny", "Egypt", "CAF Champions League"),
            FootballTeam("team_zamalek", "Zamalek SC", "ZSC", "", "Egypt", "CAF Confederations Cup"),
            FootballTeam("team_esperance", "Espérance de Tunis", "EST", "", "Tunisia", "CAF Champions League"),
            FootballTeam("team_sundowns", "Mamelodi Sundowns", "SUN", "", "South Africa", "CAF Champions League"),
            FootballTeam("team_alhilal", "Al Hilal SFC", "HIL", "https://a.espncdn.com/i/teamlogos/soccer/500/929.png", "Saudi Arabia", "Roshn Saudi League"),
            FootballTeam("team_alnassr", "Al Nassr FC", "NAS", "https://a.espncdn.com/i/teamlogos/soccer/500/8171.png", "Saudi Arabia", "Roshn Saudi League"),
            FootballTeam("team_alittihad", "Al Ittihad Club", "ITT", "", "Saudi Arabia", "Roshn Saudi League"),
            FootballTeam("team_alahli_ksa", "Al Ahli Saudi FC", "AHL", "", "Saudi Arabia", "Roshn Saudi League"),
            // National Teams
            FootballTeam("nat_morocco", "Morocco National Team", "MAR", "https://a.espncdn.com/i/teamlogos/countries/500/mar.png", "Morocco", "International / AFCON"),
            FootballTeam("nat_spain", "Spain National Team", "ESP", "https://a.espncdn.com/i/teamlogos/countries/500/esp.png", "Spain", "International"),
            FootballTeam("nat_france", "France National Team", "FRA", "https://a.espncdn.com/i/teamlogos/countries/500/fra.png", "France", "International"),
            FootballTeam("nat_argentina", "Argentina National Team", "ARG", "https://a.espncdn.com/i/teamlogos/countries/500/arg.png", "Argentina", "International"),
            FootballTeam("nat_brazil", "Brazil National Team", "BRA", "https://a.espncdn.com/i/teamlogos/countries/500/bra.png", "Brazil", "International"),
            FootballTeam("nat_portugal", "Portugal National Team", "POR", "https://a.espncdn.com/i/teamlogos/countries/500/por.png", "Portugal", "International")
        )

        internal data class ClubAliasDictionary(
            val schemaVersion: Int,
            val ambiguousPrefixes: Set<String>,
            val stripTokens: Set<String>,
            val aliases: Map<String, String>,
            val canonicalSlugs: Set<String> = aliases.values.toSet()
        )

        private const val CLUB_ALIASES_ASSET_NAME = "kickoff_club_aliases.json"

        private val CONFLICTING_QUALIFIER_TOKENS = setOf(
            "milan", "milano", "miami", "madrid", "sociedad", "betis", "valladolid", "gijon",
            "lisbon", "braga", "cairo", "egypt", "jeddah", "riyadh", "saudi", "ksa", "sudan",
            "omdurman", "tanger", "tangier", "casablanca", "rabat", "berkane", "manchester",
            "united", "city", "london", "liverpool", "everton", "munich", "dortmund", "berlin",
            "zagreb", "kyiv", "moscow", "tbilisi", "bucharest", "paris", "marseille", "lyon",
            "porto", "alegre", "turin", "roma", "napoli", "genoa", "verona", "florence",
            "bologna", "seville", "sevilla", "valencia", "bilbao", "tunis", "algiers", "oran",
            "tripoli", "benghazi", "dubai", "doha", "amman", "baghdad", "beirut", "damascus",
            "kuwait", "bahrain", "qatar", "uae", "oman", "yemen", "libya", "morocco", "tunisia",
            "algeria", "br", "mx", "col", "uruguay", "cali", "montevideo", "mineiro"
        )

        private val BUILTIN_CLUB_ALIAS_DICTIONARY: ClubAliasDictionary by lazy {
            val ambiguous = setOf(
                "inter", "real", "sporting", "atletico", "athletic", "olympique", "olympic",
                "united", "city", "dynamo", "dinamo", "borussia", "al hilal", "al ahli", "al ahly",
                "al itti", "al ittihad", "al nasr", "al nassr", "al wahda", "al ain", "al shabab",
                "hilal", "ahli", "ahly", "ittihad", "nasr", "nassr", "shabab", "chabab", "faisaly",
                "club", "racing", "union", "nacional", "independiente", "america", "stade",
                "as", "fc", "sc", "ac", "al"
            )
            val strip = setOf(
                "fc", "cf", "sc", "ac", "afc", "cfc", "sfc", "rc", "cd", "ud", "sd", "fk", "sk",
                "bk", "ik", "sv", "tsg", "vfb", "vfl", "fsv", "rb", "ssc", "as", "us", "ss",
                "ogc", "osc", "losc", "aj", "estac", "rcd", "ca", "rs", "sl", "bc", "acf", "gnk",
                "bsc", "kv", "krc", "club", "sporting", "athletic", "de", "la", "el", "al", "the",
                "football", "futbol", "calcio", "1", "04", "05", "1899"
            )
            val aliases = mapOf(
                "inter" to "inter_milan",
                "inter milan" to "inter_milan",
                "inter milano" to "inter_milan",
                "internazionale" to "inter_milan",
                "internazionale milano" to "inter_milan",
                "fc internazionale" to "inter_milan",
                "fc internazionale milano" to "inter_milan",
                "inter miami" to "inter_miami",
                "inter miami cf" to "inter_miami",
                "sc internacional" to "internacional_br",
                "internacional porto alegre" to "internacional_br",
                "al hilal" to "al_hilal_ksa",
                "al hilal fc" to "al_hilal_ksa",
                "al hilal sfc" to "al_hilal_ksa",
                "al hilal riyadh" to "al_hilal_ksa",
                "al hilal saudi" to "al_hilal_ksa",
                "hilal" to "al_hilal_ksa",
                "hilal riyadh" to "al_hilal_ksa",
                "hilal saudi" to "al_hilal_ksa",
                "الهلال" to "al_hilal_ksa",
                "الهلال السعودي" to "al_hilal_ksa",
                "al hilal omdurman" to "al_hilal_sudan",
                "al hilal sudan" to "al_hilal_sudan",
                "hilal omdurman" to "al_hilal_sudan",
                "hilal sudan" to "al_hilal_sudan",
                "al ahly" to "al_ahly_egypt",
                "al ahly sc" to "al_ahly_egypt",
                "al ahly cairo" to "al_ahly_egypt",
                "al ahly egypt" to "al_ahly_egypt",
                "ahly" to "al_ahly_egypt",
                "ahly cairo" to "al_ahly_egypt",
                "الأهلي" to "al_ahly_egypt",
                "الاهلي" to "al_ahly_egypt",
                "al ahli" to "al_ahli_ksa",
                "ahli" to "al_ahli_ksa",
                "al ahli jeddah" to "al_ahli_ksa",
                "al ahli saudi" to "al_ahli_ksa",
                "al ahli saudi fc" to "al_ahli_ksa",
                "ahli jeddah" to "al_ahli_ksa",
                "ahli saudi" to "al_ahli_ksa",
                "raja" to "raja_casablanca",
                "raja ca" to "raja_casablanca",
                "raja casablanca" to "raja_casablanca",
                "raja club athletic" to "raja_casablanca",
                "الرجاء" to "raja_casablanca",
                "wydad" to "wydad_casablanca",
                "wydad ac" to "wydad_casablanca",
                "wydad casablanca" to "wydad_casablanca",
                "الوداد" to "wydad_casablanca",
                "rs berkane" to "rs_berkane",
                "rsb berkane" to "rs_berkane",
                "renaissance berkane" to "rs_berkane",
                "berkane" to "rs_berkane",
                "نهضة بركان" to "rs_berkane",
                "far rabat" to "as_far_rabat",
                "as far" to "as_far_rabat",
                "as far rabat" to "as_far_rabat",
                "far" to "as_far_rabat",
                "الجيش الملكي" to "as_far_rabat",
                "ittihad tanger" to "ittihad_tanger",
                "ir tanger" to "ittihad_tanger",
                "al nassr" to "al_nassr_ksa",
                "al nassr fc" to "al_nassr_ksa",
                "al nassr riyadh" to "al_nassr_ksa",
                "nassr" to "al_nassr_ksa",
                "al ittihad" to "al_ittihad_ksa",
                "al ittihad club" to "al_ittihad_ksa",
                "al ittihad jeddah" to "al_ittihad_ksa",
                "ittihad" to "al_ittihad_ksa",
                "ittihad jeddah" to "al_ittihad_ksa",
                "al qadsiah" to "al_qadsiah",
                "al qadsiyah" to "al_qadsiah",
                "al qadisiya" to "al_qadsiah",
                "qadsiah" to "al_qadsiah",
                "qadsiyah" to "al_qadsiah",
                "qadisiya" to "al_qadsiah",
                "al fayha" to "al_fayha",
                "al feiha" to "al_fayha",
                "fayha" to "al_fayha",
                "feiha" to "al_fayha",
                "al khaleej" to "al_khaleej",
                "al khaleej club" to "al_khaleej",
                "khaleej" to "al_khaleej",
                "al kholood" to "al_kholood",
                "kholood" to "al_kholood",
                "al taawoun" to "al_taawoun",
                "al taawon" to "al_taawoun",
                "taawoun" to "al_taawoun",
                "taawon" to "al_taawoun",
                "al ettifaq" to "al_ettifaq",
                "ettifaq" to "al_ettifaq",
                "al shabab" to "al_shabab_ksa",
                "al shabab riyadh" to "al_shabab_ksa",
                "shabab" to "al_shabab_ksa",
                "al raed" to "al_raed",
                "raed" to "al_raed",
                "al faisaly" to "al_faisaly",
                "faisaly" to "al_faisaly",
                "real madrid" to "real_madrid",
                "real sociedad" to "real_sociedad",
                "real betis" to "real_betis",
                "barcelona" to "barcelona",
                "fc barcelona" to "barcelona",
                "atletico madrid" to "atletico_madrid",
                "club atletico de madrid" to "atletico_madrid",
                "athletic bilbao" to "athletic_bilbao",
                "athletic club" to "athletic_bilbao",
                "paris saint germain" to "paris_saint_germain",
                "paris saint germain fc" to "paris_saint_germain",
                "psg" to "paris_saint_germain",
                "sporting cp" to "sporting_cp",
                "sporting lisbon" to "sporting_cp",
                "sporting gijon" to "sporting_gijon",
                "feyenoord" to "feyenoord",
                "feyenoord rotterdam" to "feyenoord"
            )
            ClubAliasDictionary(1, ambiguous, strip, aliases)
        }

        @Volatile
        private var loadedClubAliasDictionary: ClubAliasDictionary? = null

        internal fun ensureClubAliasDictionaryLoaded(context: Context? = null): ClubAliasDictionary {
            val cached = loadedClubAliasDictionary
            if (cached != null) return cached

            val rawJson = readClubAliasesJsonText(context)
            val parsed = rawJson?.let { parseClubAliasDictionaryJson(it) } ?: BUILTIN_CLUB_ALIAS_DICTIONARY
            loadedClubAliasDictionary = parsed
            return parsed
        }

        private fun readClubAliasesJsonText(context: Context?): String? {
            if (context != null) {
                val fromAssets = runCatching {
                    context.assets.open(CLUB_ALIASES_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrNull()
                if (!fromAssets.isNullOrBlank()) return fromAssets
            }
            val diskCandidates = listOf(
                File("app/src/main/assets/$CLUB_ALIASES_ASSET_NAME"),
                File("src/main/assets/$CLUB_ALIASES_ASSET_NAME"),
                File("../app/src/main/assets/$CLUB_ALIASES_ASSET_NAME")
            )
            val existingFile = diskCandidates.firstOrNull { it.exists() && it.isFile }
            return existingFile?.let { file ->
                runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            }
        }

        internal fun parseClubAliasDictionaryJson(rawJson: String): ClubAliasDictionary? {
            if (rawJson.isBlank()) return null
            return runCatching {
                val root = JSONObject(rawJson)
                val schemaVersion = root.optInt("schemaVersion", 1)
                val ambiguousSet = LinkedHashSet<String>()
                root.optJSONArray("ambiguousPrefixes")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val value = arr.optString(i, "").trim().lowercase(Locale.ROOT)
                        if (value.isNotEmpty()) ambiguousSet.add(value)
                    }
                }
                val stripSet = LinkedHashSet<String>()
                root.optJSONArray("stripTokens")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val value = arr.optString(i, "").trim().lowercase(Locale.ROOT)
                        if (value.isNotEmpty()) stripSet.add(value)
                    }
                }
                val aliasMap = LinkedHashMap<String, String>()
                root.optJSONObject("aliases")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().trim().lowercase(Locale.ROOT)
                        val v = obj.optString(k, "").trim().lowercase(Locale.ROOT)
                        if (k.isNotEmpty() && v.isNotEmpty()) {
                            aliasMap[k] = v
                            val foldedArabic = foldArabicKey(k)
                            if (foldedArabic != k && !aliasMap.containsKey(foldedArabic)) {
                                aliasMap[foldedArabic] = v
                            }
                        }
                    }
                }
                if (aliasMap.isEmpty()) return null
                ClubAliasDictionary(
                    schemaVersion = schemaVersion,
                    ambiguousPrefixes = if (ambiguousSet.isNotEmpty()) ambiguousSet else BUILTIN_CLUB_ALIAS_DICTIONARY.ambiguousPrefixes,
                    stripTokens = if (stripSet.isNotEmpty()) stripSet else BUILTIN_CLUB_ALIAS_DICTIONARY.stripTokens,
                    aliases = aliasMap
                )
            }.getOrNull()
        }

        private fun foldArabicKey(input: String): String {
            return input
                .replace(REGEX_ARABIC_TASHKEEL, "")
                .replace('أ', 'ا')
                .replace('إ', 'ا')
                .replace('آ', 'ا')
                .replace('ى', 'ي')
                .replace('ة', 'ه')
                .trim()
        }

        private fun cleanRawTeamString(rawName: String): String {
            if (rawName.isBlank()) return ""
            val hasArabic = rawName.any { ch -> ch in '\u0600'..'\u06FF' }
            val normalizedBase = if (hasArabic) {
                rawName.replace(REGEX_ARABIC_TASHKEEL, "")
            } else {
                Normalizer.normalize(rawName, Normalizer.Form.NFD)
                    .replace(REGEX_COMBINING_DIACRITICS, "")
            }
            return normalizedBase
                .replace("ı", "i", ignoreCase = true)
                .replace("İ", "i", ignoreCase = true)
                .replace("ø", "o", ignoreCase = true)
                .replace("æ", "ae", ignoreCase = true)
                .replace("ß", "ss", ignoreCase = true)
                .replace("&", " and ")
                .lowercase(Locale.ROOT)
                .replace(REGEX_NATIONAL_TEAM_WORDS, " ")
                .replace(REGEX_NON_ALPHANUM_SPACE, " ")
                .replace(REGEX_WHITESPACE, " ")
                .trim()
        }

        fun normalizeTeamNameForMerge(rawName: String): String {
            if (rawName.isBlank()) return ""
            val dict = ensureClubAliasDictionaryLoaded()
            val cleanedFull = cleanRawTeamString(rawName)
            if (cleanedFull.isBlank()) return ""

            // 1. Check unified alias dictionary BEFORE stripping generic tokens so
            //    "Inter Miami CF", "Sporting CP", "Sporting Gijon", "Al Hilal Omdurman",
            //    "Al Hilal SFC", "Athletic Club", and Arabic names match with zero ambiguity.
            dict.aliases[cleanedFull]?.let { return it }
            dict.aliases[foldArabicKey(cleanedFull)]?.let { return it }

            // 2. Strip generic club affixes and re-check unified alias dictionary
            val stripSet = dict.stripTokens
            val baseTokens = cleanedFull
                .split(REGEX_WHITESPACE)
                .filter { token -> token.isNotBlank() && token !in stripSet }
            val finalTokens = if (baseTokens.size > 1 && baseTokens.last() == "athletic" && baseTokens.first() != "athletic") {
                baseTokens.dropLast(1)
            } else {
                baseTokens
            }
            val joined = finalTokens.joinToString(" ").trim().ifBlank { cleanedFull }
            return canonicalizeClubMergeName(joined)
        }

        fun canonicalizeClubMergeName(normalized: String): String {
            if (normalized.isBlank()) return ""
            val dict = ensureClubAliasDictionaryLoaded()
            val clean = cleanRawTeamString(normalized)
            if (clean.isBlank()) return ""

            // Direct lookup in unified kickoff_club_aliases.json dictionary
            dict.aliases[clean]?.let { return it }
            val folded = foldArabicKey(clean)
            dict.aliases[folded]?.let { return it }

            // Secondary lookup after stripping legal tokens
            val stripped = clean
                .split(REGEX_WHITESPACE)
                .filter { tok -> tok.isNotBlank() && tok !in dict.stripTokens }
                .joinToString(" ")
                .trim()
            if (stripped.isNotEmpty()) {
                dict.aliases[stripped]?.let { return it }
                dict.aliases[foldArabicKey(stripped)]?.let { return it }
            }

            // Preserve canonical slugs already passed in (e.g. "inter_milan", "al_hilal_ksa")
            val underscored = normalized.trim().lowercase(Locale.ROOT)
            if (underscored in dict.canonicalSlugs) return underscored

            // Safe fallback substring patterns (strictly excluding disambiguated clubs)
            return when {
                clean.contains("feyenoord") -> "feyenoord"
                clean.contains("paris saint") -> "paris_saint_germain"
                clean.contains("manchester city") -> "manchester_city"
                clean.contains("manchester united") -> "manchester_united"
                clean.contains("tottenham") -> "tottenham_hotspur"
                clean.contains("newcastle") -> "newcastle_united"
                clean.contains("west ham") -> "west_ham_united"
                clean.contains("wolverhampton") -> "wolverhampton"
                clean.contains("brighton") -> "brighton"
                clean.contains("nottingham") -> "nottingham_forest"
                clean.contains("bayern") -> "bayern_munich"
                clean.contains("dortmund") -> "borussia_dortmund"
                clean.contains("leverkusen") -> "bayer_leverkusen"
                clean.contains("leipzig") -> "rb_leipzig"
                clean.contains("monchengladbach") || clean.contains("gladbach") -> "borussia_monchengladbach"
                clean.contains("frankfurt") -> "eintracht_frankfurt"
                clean.contains("qadisiy") || clean.contains("qadsiah") || clean.contains("qadsiyah") ||
                    clean.contains("qadisiah") || clean.contains("qadisiya") -> "al_qadsiah"
                clean.contains("feiha") || clean.contains("fayha") || clean.contains("faiha") -> "al_fayha"
                clean.contains("khaleej") -> "al_khaleej"
                clean.contains("kholood") || clean.contains("khulood") ||
                    clean.contains("kholoud") || clean.contains("khuloud") -> "al_kholood"
                clean.contains("taawoun") || clean.contains("taawon") ||
                    clean.contains("tawoun") || clean.contains("tawon") -> "al_taawoun"
                clean.contains("ettifaq") || clean.contains("ittifaq") -> "al_ettifaq"
                clean.contains("cote d ivoire") || clean.contains("ivory coast") -> "ivory_coast"
                clean.contains("korea republic") || clean.contains("south korea") -> "south_korea"
                else -> clean
            }
        }

        fun canonicalizeDisplayTeamName(rawName: String): String {
            val trimmed = rawName.trim()
            if (trimmed.isBlank()) return ""
            val lower = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace("ı", "i", ignoreCase = true)
                .replace("İ", "i", ignoreCase = true)
                .lowercase(Locale.ROOT)
                .trim()
            return when (lower) {
                "turkey", "turkiye" -> "Türkiye"
                "cote d'ivoire", "cote divoire", "ivory coast" -> "Ivory Coast"
                "korea republic", "republic of korea", "south korea", "korea south" -> "South Korea"
                "ir iran", "islamic republic of iran", "iran" -> "Iran"
                "czech republic", "czechia" -> "Czechia"
                "cabo verde", "cape verde" -> "Cape Verde"
                "congo dr", "rd congo", "dr congo", "democratic republic of congo" -> "DR Congo"
                "the netherlands", "holland", "nederland" -> "Netherlands"
                "fc cologne", "1. fc koln", "1. fc köln", "fc koln" -> "1. FC Köln"
                "fc bayern munchen", "bayern munchen", "fc bayern münchen", "bayern münchen", "fc bayern munich" -> "Bayern Munich"
                "deportivo alaves", "alaves", "alavés" -> "Alavés"
                "al nassr fc riyadh", "al-nassr fc riyadh", "al nassr riyadh" -> "Al Nassr"
                "al ahli jeddah", "al-ahli jeddah", "al ahli saudi fc" -> "Al Ahli"
                "al hilal riyadh", "al hilal sfc" -> "Al Hilal"
                "ittihad", "al ittihad jeddah", "al-ittihad jeddah", "al ittihad club", "al-ittihad club" -> "Al Ittihad"
                "qadisiya", "al qadisiya", "al-qadisiya", "al qadsiah", "al-qadsiah", "al qadsiyah", "al-qadsiyah", "al qadisiyah" -> "Al Qadsiah"
                "al feiha", "al-feiha", "al fayha", "al-fayha", "al faiha", "al-faiha" -> "Al Fayha"
                "al khaleej", "al-khaleej", "al khaleej club", "al-khaleej club" -> "Al Khaleej"
                "al kholood", "al-kholood", "al khulood", "al-khulood" -> "Al Kholood"
                "al taawon", "al-taawon", "al taawoun", "al-taawoun" -> "Al Taawoun"
                "al ettifaq", "al-ettifaq", "al ittifaq" -> "Al Ettifaq"
                "al shabab", "al-shabab", "al shabab riyadh", "al-shabab riyadh" -> "Al Shabab"
                "al raed", "al-raed", "al raid" -> "Al Raed"
                "al faisaly", "al-faisaly", "al faysaly" -> "Al Faisaly"
                else -> trimmed
            }
        }

        private val FALLBACK_TIER1_CLUB_PNG_CRESTS = mapOf(
            "Fulham" to "https://a.espncdn.com/i/teamlogos/soccer/500/370.png",
            "Brighton" to "https://a.espncdn.com/i/teamlogos/soccer/500/331.png",
            "Crystal Palace" to "https://a.espncdn.com/i/teamlogos/soccer/500/384.png",
            "Ipswich" to "https://a.espncdn.com/i/teamlogos/soccer/500/373.png",
            "1. FC Köln" to "https://a.espncdn.com/i/teamlogos/soccer/500/122.png",
            "Athletic Bilbao" to "https://a.espncdn.com/i/teamlogos/soccer/500/93.png",
            "Espanyol" to "https://a.espncdn.com/i/teamlogos/soccer/500/88.png",
            "Alavés" to "https://a.espncdn.com/i/teamlogos/soccer/500/96.png",
            "Osasuna" to "https://a.espncdn.com/i/teamlogos/soccer/500/97.png",
            "Le Havre" to "https://a.espncdn.com/i/teamlogos/soccer/500/3236.png"
        )

        private fun isSvgBadgeUrl(url: String): Boolean {
            val trimmed = url.trim()
            return trimmed.endsWith(".svg", ignoreCase = true) ||
                trimmed.contains(".svg?", ignoreCase = true)
        }

        fun resolveFallbackClubCrestPngUrl(teamName: String, currentBadgeUrl: String): String {
            val cleanedCurrent = currentBadgeUrl.trim()
            if (cleanedCurrent.isNotBlank() && !isSvgBadgeUrl(cleanedCurrent)) {
                return cleanedCurrent
            }
            if (teamName.isBlank()) return cleanedCurrent

            val indexedPng = GLOBAL_TEAM_INDEX.firstOrNull { team ->
                team.badgeUrl.isNotBlank() &&
                    !isSvgBadgeUrl(team.badgeUrl) &&
                    areSameClubNames(team.name, teamName)
            }?.badgeUrl
            if (!indexedPng.isNullOrBlank()) return indexedPng

            val builtinPng = FALLBACK_TIER1_CLUB_PNG_CRESTS.entries.firstOrNull { (clubName, _) ->
                areSameClubNames(clubName, teamName)
            }?.value
            if (!builtinPng.isNullOrBlank()) return builtinPng

            return cleanedCurrent
        }

        fun areSameClubNames(nameA: String, nameB: String): Boolean {
            val dict = ensureClubAliasDictionaryLoaded()
            val normA = normalizeTeamNameForMerge(nameA)
            val normB = normalizeTeamNameForMerge(nameB)
            if (normA.isBlank() || normB.isBlank()) return false

            // 1. Exact canonical alias or exact normalized string match
            if (normA == normB) return true

            // 2. If both names resolved to distinct known canonical club slugs, they are definitively different clubs
            if (normA in dict.canonicalSlugs && normB in dict.canonicalSlugs) {
                return false
            }

            // 3. Tokenize normalized names (splitting spaces & underscores)
            val tokensA = normA.split(' ', '_').filter { it.length >= 2 }
            val tokensB = normB.split(' ', '_').filter { it.length >= 2 }
            if (tokensA.isEmpty() || tokensB.isEmpty()) return false

            // 4. Reject whenever conflicting geographic/city/region qualifiers exist
            val rawTokensA = cleanRawTeamString(nameA).split(REGEX_WHITESPACE).filter { it.isNotBlank() }.toSet() + tokensA
            val rawTokensB = cleanRawTeamString(nameB).split(REGEX_WHITESPACE).filter { it.isNotBlank() }.toSet() + tokensB
            val qualifiersA = rawTokensA.intersect(CONFLICTING_QUALIFIER_TOKENS)
            val qualifiersB = rawTokensB.intersect(CONFLICTING_QUALIFIER_TOKENS)
            if (qualifiersA.isNotEmpty() && qualifiersB.isNotEmpty() && qualifiersA != qualifiersB) {
                return false
            }

            // 5. Reject ambiguous prefix-only matches (e.g., "Inter ...", "Al Hilal ...", "Real ...", "Sporting ...")
            val setA = tokensA.toSet()
            val setB = tokensB.toSet()
            val intersection = setA.intersect(setB)
            if (intersection.isEmpty()) return false

            val nonAmbiguousShared = intersection.filter { tok -> tok !in dict.ambiguousPrefixes && tok !in dict.stripTokens }
            if (nonAmbiguousShared.isEmpty()) return false

            // Check two-token ambiguous prefix (e.g. "al hilal", "al ahli")
            if (tokensA.size >= 2 && tokensB.size >= 2) {
                val twoPrefixA = "${tokensA[0]} ${tokensA[1]}"
                val twoPrefixB = "${tokensB[0]} ${tokensB[1]}"
                if (twoPrefixA == twoPrefixB && twoPrefixA in dict.ambiguousPrefixes) {
                    val remainderA = tokensA.drop(2).toSet()
                    val remainderB = tokensB.drop(2).toSet()
                    if (remainderA != remainderB) return false
                }
            }

            // 6. Require high token Jaccard overlap (>= 0.67) with no conflicting qualifiers
            val unionSize = setA.union(setB).size
            if (unionSize == 0) return false
            val jaccard = intersection.size.toDouble() / unionSize.toDouble()
            return jaccard >= 0.67
        }

        internal fun areConflictingClubs(nameA: String, nameB: String): Boolean {
            val dict = ensureClubAliasDictionaryLoaded()
            val normA = normalizeTeamNameForMerge(nameA)
            val normB = normalizeTeamNameForMerge(nameB)
            if (normA.isBlank() || normB.isBlank() || normA == normB) return false
            if (normA in dict.canonicalSlugs && normB in dict.canonicalSlugs) return true
            val tokensA = normA.split(' ', '_').filter { it.length >= 2 }
            val tokensB = normB.split(' ', '_').filter { it.length >= 2 }
            val rawTokensA = cleanRawTeamString(nameA).split(REGEX_WHITESPACE).filter { it.isNotBlank() }.toSet() + tokensA
            val rawTokensB = cleanRawTeamString(nameB).split(REGEX_WHITESPACE).filter { it.isNotBlank() }.toSet() + tokensB
            val qualifiersA = rawTokensA.intersect(CONFLICTING_QUALIFIER_TOKENS)
            val qualifiersB = rawTokensB.intersect(CONFLICTING_QUALIFIER_TOKENS)
            return qualifiersA.isNotEmpty() && qualifiersB.isNotEmpty() && qualifiersA != qualifiersB
        }

        private val STOPPAGE_CLOCK_REGEX = Regex("""^(1H\s*•\s*|2H\s*•\s*)?(\d+)\s*\+\s*(\d+)'?$""", RegexOption.IGNORE_CASE)
        private val STANDARD_CLOCK_REGEX = Regex("""^(1H\s*•\s*|2H\s*•\s*)?(\d+)'?$""", RegexOption.IGNORE_CASE)

        internal fun extractMatchMinuteForHorizon(liveMinuteOrBadge: String): Int? {
            val clean = liveMinuteOrBadge.trim()
            if (clean.isEmpty() || clean.equals("HT", ignoreCase = true) || clean.equals("FT", ignoreCase = true)) {
                return null
            }
            STOPPAGE_CLOCK_REGEX.matchEntire(clean)?.let { m ->
                val base = m.groupValues[2].toIntOrNull() ?: return null
                val added = m.groupValues[3].toIntOrNull() ?: 0
                return if (base <= 45) {
                    (base + added).coerceIn(45, 48)
                } else {
                    base + added
                }
            }
            STANDARD_CLOCK_REGEX.matchEntire(clean)?.let { m ->
                return m.groupValues[2].toIntOrNull()
            }
            val afterBullet = clean.substringAfterLast("•").trim()
            val fallbackDigits = Regex("""(\d+)""").find(afterBullet)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return fallbackDigits
        }

        /**
         * Adaptive Event-Horizon Live Poll Interval Calculator:
         * - If no matches are `LIVE` or `HALFTIME`, returns `0L` (polling off).
         * - If all in-play matches are in `MatchStatus.HALFTIME` (`liveMinuteOrBadge == "HT"`), returns `180_000L` (3 minutes).
         * - Critical Event Horizons (`minute in 40..48` or `minute >= 85`): returns `30_000L` (30s fast polling for stoppage time, late goals & FT whistle).
         * - Calm Match Windows (`minute in 1..39` or `minute in 49..84`): returns `180_000L` (3-minute interval, saving 85%+ of API quota).
         */
        fun calculateAdaptiveLivePollIntervalMs(matches: List<FootballMatch>): Long {
            val inPlay = matches.filter { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }
            if (inPlay.isEmpty()) return 0L

            val activeLive = inPlay.filter {
                it.status == MatchStatus.LIVE && !it.liveMinuteOrBadge.trim().equals("HT", ignoreCase = true)
            }
            if (activeLive.isEmpty()) {
                // All in-play matches are in HALFTIME break
                return 180_000L
            }

            val hasCriticalHorizonMatch = activeLive.any { match ->
                val minute = extractMatchMinuteForHorizon(match.liveMinuteOrBadge)
                minute != null && (minute in 40..48 || minute >= 85)
            }
            return if (hasCriticalHorizonMatch) 30_000L else 180_000L
        }

        /**
         * Advances the minute in `liveMinuteOrBadge` (`"1H • 37'"` -> `"1H • 38'"`, capping 1st half at `"1H • 45+3'"`
         * and 2nd half at `"2H • 90+5'"`) once every 60 seconds between network polls so live match clocks tick
         * smoothly on screen with zero API calls.
         */
        fun advanceClientSideLiveMatchClocks(matches: List<FootballMatch>): List<FootballMatch> {
            return matches.map { match ->
                if (match.status != MatchStatus.LIVE) {
                    return@map match
                }
                val clean = match.liveMinuteOrBadge.trim()
                if (clean.isEmpty() || clean.equals("HT", ignoreCase = true) || clean.equals("FT", ignoreCase = true)) {
                    return@map match
                }

                val updatedBadge = STOPPAGE_CLOCK_REGEX.matchEntire(clean)?.let { m ->
                    val rawPrefix = m.groupValues[1]
                    val base = m.groupValues[2].toIntOrNull() ?: return@let null
                    val added = m.groupValues[3].toIntOrNull() ?: 0
                    val isFirstHalf = rawPrefix.contains("1H", ignoreCase = true) ||
                        (!rawPrefix.contains("2H", ignoreCase = true) && base <= 45)
                    val normalizedPrefix = when {
                        rawPrefix.isNotEmpty() -> if (rawPrefix.contains("1H", true)) "1H • " else "2H • "
                        isFirstHalf -> "1H • "
                        else -> "2H • "
                    }
                    if (isFirstHalf) {
                        val nextAdded = (added + 1).coerceAtMost(3)
                        "${normalizedPrefix}45+${nextAdded}'"
                    } else {
                        val nextAdded = (added + 1).coerceAtMost(5)
                        "${normalizedPrefix}90+${nextAdded}'"
                    }
                } ?: STANDARD_CLOCK_REGEX.matchEntire(clean)?.let { m ->
                    val rawPrefix = m.groupValues[1]
                    val minute = m.groupValues[2].toIntOrNull() ?: return@let null
                    val isFirstHalf = rawPrefix.contains("1H", ignoreCase = true) ||
                        (!rawPrefix.contains("2H", ignoreCase = true) && minute <= 45)
                    val normalizedPrefix = when {
                        rawPrefix.isNotEmpty() -> if (rawPrefix.contains("1H", true)) "1H • " else "2H • "
                        isFirstHalf -> "1H • "
                        else -> "2H • "
                    }
                    if (isFirstHalf) {
                        if (minute < 45) {
                            "$normalizedPrefix${minute + 1}'"
                        } else {
                            "${normalizedPrefix}45+1'"
                        }
                    } else {
                        if (minute < 90) {
                            "$normalizedPrefix${minute + 1}'"
                        } else {
                            "${normalizedPrefix}90+1'"
                        }
                    }
                } ?: clean

                if (updatedBadge != match.liveMinuteOrBadge) {
                    match.copy(liveMinuteOrBadge = updatedBadge)
                } else {
                    match
                }
            }
        }

        private val REGEX_LEADING_REGION_PREFIX = Regex("""^\s*\[?([A-Za-z]{2,4})\]?\s*[\|:\-/]""")
        private val REGEX_BRAND_REGION_SUFFIX = Regex(
            """\b(prime|dazn|sky|canal\+?|bein|espn|fox|tnt|eurosport|viaplay|eleven|sport\s*tv|paramount|peacock|vix)\s+(us|usa|uk|gb|fr|fra|de|ger|es|esp|it|ita|pt|por|nl|ned|tr|tur|mx|mex|br|bra|ca|can|au|mena)\b"""
        )
        private val REGEX_FOREIGN_PPV_BRAND = Regex("""\b(ppv|vix|peacock|paramount)\b""")

        private val NON_MENA_REGION_PREFIX_CODES = setOf(
            "US", "USA", "UK", "GB", "FR", "FRA", "DE", "GER", "ES", "ESP", "IT", "ITA",
            "PT", "POR", "NL", "NED", "TR", "TUR", "MX", "MEX", "BR", "BRA", "CA", "CAN",
            "AU", "NZ", "BE", "CH", "AT", "PL", "GR", "SE", "NO", "DK"
        )

        private val KNOWN_REGION_PREFIX_CODES = NON_MENA_REGION_PREFIX_CODES + setOf(
            "MA", "EG", "SA", "AE", "QA", "TN", "DZ", "JO", "KW", "OM", "BH", "IQ", "LB",
            "AR", "ARB", "ARAB", "MENA"
        )

        private val NON_BEIN_MENA_BROADCASTER_KEYWORDS = listOf(
            "arryadia", "riyadia", "snrt", "al aoula", "tamazight", "maghribia",
            "ssc", "thmanyah", "shahid", "ad sport", "abu dhabi", "starz",
            "alkass", "al kass", "on time", "ontime", "dubai sport", "sharjah sport",
            "kuwait sport", "oman sport", "bahrain sport", "iraqia", "watania"
        )

        private fun allowedRegionCodesForZone(zone: UserCountryZone): Set<String> {
            val code = zone.countryCode.trim().uppercase(Locale.ROOT)
            val codes = mutableSetOf(code)
            when (code) {
                "GB" -> codes.add("UK")
                "UK" -> codes.add("GB")
                "US" -> codes.add("USA")
                "FR" -> codes.add("FRA")
                "DE" -> codes.add("GER")
                "ES" -> codes.add("ESP")
                "IT" -> codes.add("ITA")
                "PT" -> codes.add("POR")
                "NL" -> codes.add("NED")
                "TR" -> codes.add("TUR")
                "MX" -> codes.add("MEX")
                "BR" -> codes.add("BRA")
                "CA" -> codes.add("CAN")
            }
            zone.iptvCategoryPrefixes.forEach { rawPrefix ->
                val cleaned = rawPrefix.trim().trimEnd('|', ':', '-', '/', ' ').uppercase(Locale.ROOT)
                if (cleaned.length in 2..4 && cleaned.all { it.isLetter() }) {
                    codes.add(cleaned)
                }
            }
            return codes
        }

        private fun isRegionalPlaylistChannelForZone(
            channelName: String,
            zone: UserCountryZone,
            allowedCodes: Set<String>,
            zoneBroadcasterTokens: List<String>
        ): Boolean {
            val trimmed = channelName.trim()
            if (trimmed.isEmpty()) return false
            val lower = trimmed.lowercase(Locale.ROOT)

            if (zone.macroRegion == BroadcastMacroRegion.MENA) {
                val prefixCode = REGEX_LEADING_REGION_PREFIX.find(trimmed)
                    ?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
                if (prefixCode != null && prefixCode in NON_MENA_REGION_PREFIX_CODES) {
                    return false
                }
                return MENA_BROADCASTER_KEYWORDS.any { keyword -> lower.contains(keyword) }
            }

            if (zone.macroRegion == BroadcastMacroRegion.ALL) {
                return true
            }

            val prefixCode = REGEX_LEADING_REGION_PREFIX.find(trimmed)
                ?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
            if (prefixCode != null && prefixCode in KNOWN_REGION_PREFIX_CODES) {
                return prefixCode in allowedCodes
            }

            val brandSuffixMatch = REGEX_BRAND_REGION_SUFFIX.find(lower)
            if (brandSuffixMatch != null) {
                val regionToken = brandSuffixMatch.groupValues[2].uppercase(Locale.ROOT)
                return regionToken in allowedCodes
            }

            if (NON_BEIN_MENA_BROADCASTER_KEYWORDS.any { keyword -> lower.contains(keyword) }) {
                return false
            }

            if (zoneBroadcasterTokens.any { token -> lower.contains(token) }) {
                return true
            }

            if (REGEX_FOREIGN_PPV_BRAND.containsMatchIn(lower)) {
                return false
            }

            return true
        }

        /**
         * Pure JVM-testable helper partitioning user playlist channels into
         * `(regionalChannels, foreignChannels)` for the active [UserCountryZone].
         */
        fun partitionRegionalVsForeignPlaylistChannels(
            playlistChannels: List<String>,
            zone: UserCountryZone
        ): Pair<List<String>, List<String>> {
            if (playlistChannels.isEmpty()) return emptyList<String>() to emptyList()
            val allowedCodes = allowedRegionCodesForZone(zone)
            val zoneBroadcasterTokens = zone.primaryBroadcastersSummary
                .split('•', '/', ',')
                .map { it.trim().lowercase(Locale.ROOT).trimEnd('+').trim() }
                .filter { it.length >= 3 }
            return playlistChannels.partition { channel ->
                isRegionalPlaylistChannelForZone(
                    channelName = channel,
                    zone = zone,
                    allowedCodes = allowedCodes,
                    zoneBroadcasterTokens = zoneBroadcasterTokens
                )
            }
        }

        private val REGEX_STREAM_ISO_DATE = Regex("""\b(20\d{2})-(\d{2})-(\d{2})\b""")

        /**
         * Guards playlist-to-match linking against stale prior-week PPV channels whose titles
         * include an explicit ISO date (e.g. `[Ipswich vs Brentford (2026-12-10 15:00:00)]`).
         * Returns `true` when [matchKickoffEpochMs] <= 0, when no ISO date is present, or when
         * the UTC calendar date is within ±2 days of [matchKickoffEpochMs].
         */
        internal fun isPlaylistStreamDateCompatibleWithMatch(
            streamName: String,
            matchKickoffEpochMs: Long
        ): Boolean {
            if (matchKickoffEpochMs <= 0L) return true
            val matchResult = REGEX_STREAM_ISO_DATE.find(streamName) ?: return true
            val year = matchResult.groupValues[1].toIntOrNull() ?: return true
            val month = matchResult.groupValues[2].toIntOrNull() ?: return true
            val day = matchResult.groupValues[3].toIntOrNull() ?: return true
            if (month !in 1..12 || day !in 1..31) return true

            val utc = TimeZone.getTimeZone("UTC")
            val streamCal = Calendar.getInstance(utc).apply {
                isLenient = false
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val streamDateEpochMs = runCatching { streamCal.timeInMillis }.getOrNull() ?: return true

            val matchCal = Calendar.getInstance(utc).apply {
                timeInMillis = matchKickoffEpochMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return kotlin.math.abs(streamDateEpochMs - matchCal.timeInMillis) <= 2L * 86_400_000L
        }
    }

    fun calculateAdaptiveLivePollIntervalMs(matches: List<FootballMatch>): Long =
        Companion.calculateAdaptiveLivePollIntervalMs(matches)

    fun advanceClientSideLiveMatchClocks(matches: List<FootballMatch>): List<FootballMatch> =
        Companion.advanceClientSideLiveMatchClocks(matches)
}

/**
 * Top-level convenience entry point delegating to
 * [FootballRepository.partitionRegionalVsForeignPlaylistChannels].
 */
fun partitionRegionalVsForeignPlaylistChannels(
    playlistChannels: List<String>,
    zone: UserCountryZone
): Pair<List<String>, List<String>> =
    FootballRepository.partitionRegionalVsForeignPlaylistChannels(playlistChannels, zone)
