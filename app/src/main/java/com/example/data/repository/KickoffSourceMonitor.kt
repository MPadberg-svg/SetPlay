package com.example.data.repository

import android.content.Context
import com.example.BuildConfig
import com.example.util.SecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Identifies each of the 6 upstream football data providers used by SetPlay Kickoff.
 */
enum class KickoffProviderId(
    val id: String,
    val displayName: String,
    val requiresApiKey: Boolean,
    val dependentFeatures: String,
    val endpointSummary: String
) {
    API_FOOTBALL(
        id = "api_football",
        displayName = "API-Football v3",
        requiresApiKey = true,
        dependentFeatures = "Official Lineups, Player Cutouts, Timeline Events & xG Stats",
        endpointSummary = "v3.football.api-sports.io"
    ),
    FOOTBALL_DATA_ORG(
        id = "football_data",
        displayName = "Football-Data.org v4",
        requiresApiKey = true,
        dependentFeatures = "UEFA Champions League & Europe Top 5 League Fixtures",
        endpointSummary = "api.football-data.org/v4"
    ),
    SPORT_API_AI(
        id = "sportapi_ai",
        displayName = "SportAPI.ai Live",
        requiresApiKey = true,
        dependentFeatures = "Real-Time Live Scores, Match Clocks & Broad Schedules",
        endpointSummary = "sportapi.ai/api/v1"
    ),
    ESPN_SOCCER(
        id = "espn_soccer",
        displayName = "ESPN Soccer API",
        requiresApiKey = false,
        dependentFeatures = "Live Scoreboards, H2H History, Form & Standings",
        endpointSummary = "site.api.espn.com"
    ),
    SOFASCORE_LIVE(
        id = "sofascore",
        displayName = "Sofascore Feed",
        requiresApiKey = false,
        dependentFeatures = "Regional TV Broadcast Channels & Player Ratings",
        endpointSummary = "api.sofascore.com"
    ),
    THESPORTSDB(
        id = "thesportsdb",
        displayName = "TheSportsDB v1",
        requiresApiKey = false,
        dependentFeatures = "High-Res Club Crests (/tiny), Squad Cutouts & TV Listings",
        endpointSummary = "thesportsdb.com/api/v1"
    ),
    SCORES_365(
        id = "scores_365",
        displayName = "365Scores Feed",
        requiresApiKey = false,
        dependentFeatures = "Global Fallback Scoreboard & Match Status",
        endpointSummary = "webws.365scores.com"
    )
}

/**
 * Per-provider circuit breaker state protecting Kickoff from repeated failing or quota-exhausted calls.
 */
enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

/**
 * Real-time health and quota status for a Kickoff upstream data source.
 */
enum class SourceHealthStatus(val label: String) {
    HEALTHY("Active & Healthy"),
    QUOTA_EXHAUSTED("Quota Exhausted"),
    QUOTA_WARNING("Rate-Limited / Quota Low"),
    ACCOUNT_SUSPENDED("Account Suspended"),
    KEY_INVALID_OR_EXPIRED("API Key Invalid or Expired"),
    TEMPORARY_OUTAGE("Temporary Outage"),
    NETWORK_FAILURE("Network Failure"),
    PARSE_ERROR("Parse / Schema Error"),
    UNCONFIGURED("Not Configured"),
    @Deprecated("Use TEMPORARY_OUTAGE or NETWORK_FAILURE instead")
    UNREACHABLE("Source Unreachable")
}

/**
 * Snapshot of a single Kickoff provider's health, quota, and key configuration state.
 */
data class KickoffSourceHealthState(
    val provider: KickoffProviderId,
    val status: SourceHealthStatus,
    val statusDetail: String,
    val remainingQuotaLabel: String,
    val isUsingCustomKey: Boolean,
    val maskedKeyPreview: String,
    val lastCheckedEpochMs: Long = 0L,
    val isEnabled: Boolean = true
)

/**
 * Result of an on-demand API key validation check before activating or saving a key.
 */
data class ApiKeyValidationResult(
    val provider: KickoffProviderId,
    val isValid: Boolean,
    val status: SourceHealthStatus,
    val message: String,
    val remainingQuotaLabel: String = ""
)

/**
 * Immutable pipeline diagnostics summary rendered in Display & Data -> Advanced Data Sources
 * on both Phone and Android TV.
 */
data class KickoffPipelineDiagnosticsSummary(
    val staticIndexAgeHours: Long?,
    val isStaticIndexStale: Boolean,
    val coveredTournamentCount: Int,
    val totalTournamentCount: Int,
    val isEdgeWorkerConfigured: Boolean,
    val isDeviceTzDataStale: Boolean
)

/**
 * Monitors, validates, and manages all 6 Kickoff data sources and API keys:
 * - Stores user-supplied replacement API keys encrypted at rest via [SecurityManager] in `SharedPreferences` (`setplay_kickoff_sources_v1`).
 * - Passively tracks runtime HTTP responses (`200`, `401`/`403`, `429`, network failures) and remaining quotas without extra API overhead.
 * - Supports on-demand validation of candidate API keys (`validateAndSaveApiKey`) and parallel health checks across all 6 sources (`checkAllSourcesHealth`).
 * - Emits non-intrusive user alerts via [activeSourceAlertFlow] whenever a configured key expires, hits its rate/quota limit, or becomes unreachable.
 */
class KickoffSourceMonitor(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val quotaLedgerLock = Any()

    private data class ProviderCircuitState(
        val consecutiveFailureCount: Int = 0,
        val circuitState: CircuitState = CircuitState.CLOSED,
        val openUntilEpochMs: Long = 0L,
        val exponentialTripCount: Int = 0,
        val halfOpenProbeInFlight: Boolean = false
    )

    private val circuitStates = ConcurrentHashMap<KickoffProviderId, ProviderCircuitState>()

    private val _sourceHealthFlow = MutableStateFlow(buildInitialHealthStates())
    val sourceHealthFlow: StateFlow<List<KickoffSourceHealthState>> = _sourceHealthFlow.asStateFlow()

    private val _activeSourceAlertFlow = MutableStateFlow<String?>(null)
    val activeSourceAlertFlow: StateFlow<String?> = _activeSourceAlertFlow.asStateFlow()

    init {
        syncCustomKeysIntoCompanionCache()
        _sourceHealthFlow.value = buildInitialHealthStates()
        loadPersistedStates()
    }

    /**
     * Thread-safe circuit breaker gate for upstream provider requests:
     * - CLOSED: allowed (`true`).
     * - OPEN & `nowMs < openUntilEpochMs`: blocked (`false`).
     * - OPEN & `nowMs >= openUntilEpochMs`: atomically transitions to HALF_OPEN with
     *   `halfOpenProbeInFlight = true` and allows ONLY THAT ONE caller (`true`).
     * - HALF_OPEN & `halfOpenProbeInFlight == true`: blocked (`false`) for all other concurrent callers
     *   until `recordRuntimeResponse(...)` completes the probe.
     */
    fun isProviderAllowed(
        provider: KickoffProviderId,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        // T-035: Sofascore is permanently retired (no public API) — never issue runtime calls.
        if (provider == KickoffProviderId.SOFASCORE_LIVE) {
            return false
        }
        var allowed = true
        circuitStates.compute(provider) { _, existing ->
            val current = existing ?: ProviderCircuitState()
            when (current.circuitState) {
                CircuitState.CLOSED -> {
                    allowed = true
                    current
                }
                CircuitState.OPEN -> {
                    if (nowMs >= current.openUntilEpochMs) {
                        allowed = true
                        current.copy(
                            circuitState = CircuitState.HALF_OPEN,
                            halfOpenProbeInFlight = true
                        )
                    } else {
                        allowed = false
                        current
                    }
                }
                CircuitState.HALF_OPEN -> {
                    if (!current.halfOpenProbeInFlight) {
                        allowed = true
                        current.copy(halfOpenProbeInFlight = true)
                    } else {
                        allowed = false
                        current
                    }
                }
            }
        }
        return allowed
    }

    internal fun getCircuitState(provider: KickoffProviderId): CircuitState {
        return circuitStates[provider]?.circuitState ?: CircuitState.CLOSED
    }

    /**
     * Formats [nowMs] into a deterministic UTC calendar date key (`YYYY-MM-DD`) so daily provider
     * quota counters align with upstream 00:00 UTC quota resets regardless of device local timezone.
     */
    fun currentUtcDateKey(nowMs: Long = System.currentTimeMillis()): String {
        return formatUtcDateKey(nowMs)
    }

    /**
     * Increments and persists the daily request count for [provider] in SharedPreferences
     * (`setplay_kickoff_sources_v1`), automatically resetting to `1` whenever the persisted UTC
     * date key rolls over past 00:00 UTC. Survives Android process restarts.
     */
    fun recordProviderRequestCount(
        provider: KickoffProviderId,
        nowMs: Long = System.currentTimeMillis()
    ): Int = synchronized(quotaLedgerLock) {
        val todayUtcKey = currentUtcDateKey(nowMs)
        val datePrefKey = quotaDatePrefKey(provider)
        val countPrefKey = quotaCountPrefKey(provider)
        val persistedDate = prefs.getString(datePrefKey, null)
        val nextCount = if (persistedDate == todayUtcKey) {
            prefs.getInt(countPrefKey, 0).coerceAtLeast(0) + 1
        } else {
            1
        }
        prefs.edit()
            .putString(datePrefKey, todayUtcKey)
            .putInt(countPrefKey, nextCount)
            .apply()
        nextCount
    }

    /**
     * Returns the persisted daily request count for [provider] for the UTC day of [nowMs],
     * returning `0` immediately if the UTC calendar date has rolled over since the last recorded call.
     */
    fun getProviderDailyRequestCount(
        provider: KickoffProviderId,
        nowMs: Long = System.currentTimeMillis()
    ): Int = synchronized(quotaLedgerLock) {
        val todayUtcKey = currentUtcDateKey(nowMs)
        val persistedDate = prefs.getString(quotaDatePrefKey(provider), null)
        if (persistedDate != todayUtcKey) {
            return@synchronized 0
        }
        prefs.getInt(quotaCountPrefKey(provider), 0).coerceAtLeast(0)
    }

    /**
     * Returns `true` when [provider] has made strictly fewer than [dailyLimit] recorded requests
     * during the current UTC day (`00:00`–`23:59` UTC).
     */
    fun isWithinDailyQuotaBudget(
        provider: KickoffProviderId,
        dailyLimit: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (dailyLimit <= 0) return false
        return getProviderDailyRequestCount(provider, nowMs) < dailyLimit
    }

    /**
     * Builds an immutable [KickoffPipelineDiagnosticsSummary] flagging [isStaticIndexStale]
     * whenever `staticGeneratedAtMs <= 0L || (nowMs - staticGeneratedAtMs) > 12h`.
     */
    fun buildPipelineDiagnosticsSummary(
        staticGeneratedAtMs: Long,
        coveredCount: Int,
        totalCount: Int,
        isEdgeConfigured: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): KickoffPipelineDiagnosticsSummary = Companion.buildPipelineDiagnosticsSummary(
        staticGeneratedAtMs = staticGeneratedAtMs,
        coveredCount = coveredCount,
        totalCount = totalCount,
        isEdgeConfigured = isEdgeConfigured,
        nowMs = nowMs
    )

    private fun resetCircuitBreaker(provider: KickoffProviderId) {
        circuitStates[provider] = ProviderCircuitState()
    }

    private fun updateCircuitBreakerForResponse(
        provider: KickoffProviderId,
        httpCode: Int,
        remainingQuota: Int?,
        retryAfterSeconds: Long?,
        nowMs: Long,
        isAccountSuspended: Boolean = false
    ) {
        circuitStates.compute(provider) { _, existing ->
            val current = existing ?: ProviderCircuitState()
            when {
                isAccountSuspended -> {
                    current.copy(
                        circuitState = CircuitState.OPEN,
                        openUntilEpochMs = Long.MAX_VALUE,
                        halfOpenProbeInFlight = false
                    )
                }
                httpCode == 429 || (remainingQuota != null && remainingQuota <= 0) -> {
                    val cooldownMs = if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
                        retryAfterSeconds * 1_000L
                    } else {
                        CIRCUIT_QUOTA_COOLDOWN_MS
                    }
                    current.copy(
                        circuitState = CircuitState.OPEN,
                        openUntilEpochMs = nowMs + cooldownMs,
                        halfOpenProbeInFlight = false
                    )
                }
                httpCode in 200..299 -> {
                    ProviderCircuitState(
                        consecutiveFailureCount = 0,
                        circuitState = CircuitState.CLOSED,
                        openUntilEpochMs = 0L,
                        exponentialTripCount = 0,
                        halfOpenProbeInFlight = false
                    )
                }
                httpCode == 401 || httpCode == 403 -> {
                    val openUntil = if (!provider.requiresApiKey) {
                        nowMs + CIRCUIT_KEYLESS_AUTH_COOLDOWN_MS
                    } else {
                        Long.MAX_VALUE
                    }
                    current.copy(
                        circuitState = CircuitState.OPEN,
                        openUntilEpochMs = openUntil,
                        halfOpenProbeInFlight = false
                    )
                }
                httpCode <= 0 || httpCode >= 500 -> {
                    val nextFailures = current.consecutiveFailureCount + 1
                    val shouldOpen = nextFailures >= CIRCUIT_FAILURE_THRESHOLD ||
                        current.circuitState == CircuitState.HALF_OPEN
                    if (shouldOpen) {
                        val nextTrip = current.exponentialTripCount + 1
                        val backoffMs = when (nextTrip) {
                            1 -> CIRCUIT_BACKOFF_STEP1_MS
                            2 -> CIRCUIT_BACKOFF_STEP2_MS
                            else -> CIRCUIT_BACKOFF_STEP3_MS
                        }
                        current.copy(
                            consecutiveFailureCount = nextFailures,
                            circuitState = CircuitState.OPEN,
                            openUntilEpochMs = nowMs + backoffMs,
                            exponentialTripCount = nextTrip,
                            halfOpenProbeInFlight = false
                        )
                    } else {
                        current.copy(
                            consecutiveFailureCount = nextFailures,
                            circuitState = CircuitState.CLOSED,
                            halfOpenProbeInFlight = false
                        )
                    }
                }
                else -> current.copy(halfOpenProbeInFlight = false)
            }
        }
    }

    internal fun loadPersistedStates() {
        var anyHealed = false
        val healedStates = _sourceHealthFlow.value.map { state ->
            if (state.provider == KickoffProviderId.SOFASCORE_LIVE) {
                return@map buildRetiredSofascoreState(lastCheckedEpochMs = state.lastCheckedEpochMs)
            }
            val persistedDetail = prefs.getString("persisted_detail_${state.provider.id}", null)
            val persistedStatusName = prefs.getString("persisted_status_${state.provider.id}", null)
            val persistedStatus = persistedStatusName?.let { name ->
                runCatching { SourceHealthStatus.valueOf(name) }.getOrNull()
            }
            val effectiveStatus = persistedStatus ?: state.status
            val effectiveDetail = persistedDetail ?: state.statusDetail

            val isFalsePlanError = effectiveStatus == SourceHealthStatus.KEY_INVALID_OR_EXPIRED &&
                (effectiveDetail.contains("Free plans", ignoreCase = true) ||
                    effectiveDetail.contains("do not have access to this date", ignoreCase = true))
            val isAccountSuspendedNotice = effectiveStatus == SourceHealthStatus.ACCOUNT_SUSPENDED ||
                effectiveDetail.contains("suspended", ignoreCase = true) ||
                effectiveDetail.contains("dashboard.api-football.com", ignoreCase = true)
            val isKeylessFalseInvalid = !state.provider.requiresApiKey &&
                effectiveStatus == SourceHealthStatus.KEY_INVALID_OR_EXPIRED
            val isDefaultSportApiFalseError = state.provider == KickoffProviderId.SPORT_API_AI &&
                !state.isUsingCustomKey &&
                resolveActiveApiKey(state.provider).isBlank() &&
                effectiveStatus != SourceHealthStatus.HEALTHY
            val isStaleTransientRateLimit = state.provider == KickoffProviderId.FOOTBALL_DATA_ORG &&
                (effectiveStatus == SourceHealthStatus.QUOTA_WARNING || effectiveStatus == SourceHealthStatus.QUOTA_EXHAUSTED)

            when {
                isStaleTransientRateLimit -> {
                    anyHealed = true
                    prefs.edit()
                        .remove("persisted_status_${state.provider.id}")
                        .remove("persisted_detail_${state.provider.id}")
                        .apply()
                    state.copy(
                        status = SourceHealthStatus.HEALTHY,
                        statusDetail = "Active & Healthy • 10 req/min sliding window ready"
                    )
                }
                isFalsePlanError -> {
                    anyHealed = true
                    prefs.edit()
                        .remove("persisted_status_${state.provider.id}")
                        .remove("persisted_detail_${state.provider.id}")
                        .apply()
                    state.copy(
                        status = SourceHealthStatus.HEALTHY,
                        statusDetail = "Active & Healthy • Verified live response"
                    )
                }
                isAccountSuspendedNotice -> {
                    anyHealed = true
                    state.copy(
                        status = SourceHealthStatus.ACCOUNT_SUSPENDED,
                        statusDetail = API_FOOTBALL_SUSPENDED_DETAIL,
                        remainingQuotaLabel = "Suspended"
                    )
                }
                isKeylessFalseInvalid -> {
                    anyHealed = true
                    prefs.edit()
                        .remove("persisted_status_${state.provider.id}")
                        .remove("persisted_detail_${state.provider.id}")
                        .apply()
                    state.copy(
                        status = SourceHealthStatus.HEALTHY,
                        statusDetail = "Public feed active • Automatic fallback ready"
                    )
                }
                isDefaultSportApiFalseError -> {
                    anyHealed = true
                    prefs.edit()
                        .remove("persisted_status_${state.provider.id}")
                        .remove("persisted_detail_${state.provider.id}")
                        .apply()
                    state.copy(
                        status = SourceHealthStatus.UNCONFIGURED,
                        statusDetail = "Optional secondary feed • Primary sources active"
                    )
                }
                else -> state
            }
        }
        if (anyHealed) {
            _sourceHealthFlow.value = healedStates
        }
        refreshAlertBannerFromCurrentStates()
    }

    private fun syncCustomKeysIntoCompanionCache() {
        for (provider in KickoffProviderId.entries) {
            if (provider.requiresApiKey) {
                val custom = readDecryptedCustomKey(provider)
                if (custom.isNotBlank()) {
                    activeCustomKeyCache[provider] = custom
                } else {
                    activeCustomKeyCache.remove(provider)
                }
            }
        }
    }

    private fun readDecryptedCustomKey(provider: KickoffProviderId): String {
        val rawStored = prefs.getString(prefKeyForProvider(provider), "").orEmpty().trim()
        if (rawStored.isBlank()) return ""
        val decrypted = SecurityManager.decryptString(rawStored).trim()
        return if (isCleanedKeyUsable(decrypted)) decrypted else ""
    }

    /**
     * Resolves the active API key for [provider], preferring a user-saved custom key (decrypted via [SecurityManager])
     * and falling back to [buildConfigFallback] if usable.
     */
    fun resolveActiveApiKey(
        provider: KickoffProviderId,
        buildConfigFallback: String = getDefaultBuildConfigKey(provider)
    ): String {
        val custom = readDecryptedCustomKey(provider)
        if (custom.isNotBlank()) {
            activeCustomKeyCache[provider] = custom
            return custom
        }
        activeCustomKeyCache.remove(provider)
        val cleanedFallback = buildConfigFallback.trim()
        return if (isCleanedKeyUsable(cleanedFallback)) cleanedFallback else ""
    }

    fun isUsingCustomKey(provider: KickoffProviderId): Boolean {
        return readDecryptedCustomKey(provider).isNotBlank()
    }

    /**
     * Clears any custom API key override for [provider] and restores the default BuildConfig state.
     */
    fun resetToDefaultKey(provider: KickoffProviderId) {
        prefs.edit().remove(prefKeyForProvider(provider)).apply()
        activeCustomKeyCache.remove(provider)
        resetCircuitBreaker(provider)
        val defaultKey = getDefaultBuildConfigKey(provider)
        val isConfigured = isCleanedKeyUsable(defaultKey)
        updateSingleProviderState(
            provider = provider,
            status = if (!provider.requiresApiKey || isConfigured) {
                SourceHealthStatus.HEALTHY
            } else {
                SourceHealthStatus.UNCONFIGURED
            },
            statusDetail = if (!provider.requiresApiKey) {
                "Public feed active • Zero API key required"
            } else if (isConfigured) {
                "Restored built-in default API key"
            } else {
                "Using keyless fallback providers • Optional custom key supported"
            },
            remainingQuotaLabel = defaultQuotaLabel(provider, isConfigured),
            lastCheckedEpochMs = System.currentTimeMillis()
        )
        refreshAlertBannerFromCurrentStates()
    }

    fun dismissAlert() {
        _activeSourceAlertFlow.value = null
    }

    /**
     * Passively records a runtime HTTP response from `FootballRepository` so expired keys (`401`/`403`),
     * rate limits (`429`), or quota exhaustion are surfaced immediately without extra network calls.
     */
    fun recordRuntimeResponse(
        provider: KickoffProviderId,
        httpCode: Int,
        remainingQuota: Int? = null,
        errorNote: String? = null,
        retryAfterSeconds: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        // Ignore HTTP 400/404 from keyless multi-slug public endpoints (unsupported league/team slugs),
        // while releasing any HALF_OPEN in-flight probe so the breaker never stays wedged.
        if ((provider == KickoffProviderId.ESPN_SOCCER || provider == KickoffProviderId.THESPORTSDB) &&
            (httpCode == 400 || httpCode == 404)
        ) {
            circuitStates.computeIfPresent(provider) { _, current ->
                if (current.halfOpenProbeInFlight) current.copy(halfOpenProbeInFlight = false) else current
            }
            return
        }

        val now = nowMs
        val isSuspendedNotice = errorNote != null &&
            (errorNote.contains("suspended", ignoreCase = true) ||
                errorNote.contains("dashboard.api-football.com", ignoreCase = true))
        val isPlanWindowNotice = errorNote != null &&
            (errorNote.contains("Free plans", ignoreCase = true) ||
                errorNote.contains("do not have access to this date", ignoreCase = true))
        val isParseErrorNotice = errorNote != null &&
            (errorNote.contains("JSONException", ignoreCase = true) ||
                errorNote.contains("parse error", ignoreCase = true) ||
                errorNote.contains("malformed", ignoreCase = true) ||
                errorNote.contains("schema", ignoreCase = true))

        updateCircuitBreakerForResponse(
            provider = provider,
            httpCode = httpCode,
            remainingQuota = remainingQuota,
            retryAfterSeconds = retryAfterSeconds,
            nowMs = now,
            isAccountSuspended = isSuspendedNotice
        )

        val currentEntry = _sourceHealthFlow.value.find { it.provider == provider }
        val baseQuotaLabel = when {
            isSuspendedNotice -> "Suspended"
            remainingQuota != null && provider == KickoffProviderId.API_FOOTBALL ->
                "$remainingQuota / 100 req today"
            remainingQuota != null ->
                "$remainingQuota remaining"
            else -> currentEntry?.remainingQuotaLabel ?: defaultQuotaLabel(provider, true)
        }

        val (newStatus, detail, finalQuotaLabel) = when {
            isSuspendedNotice -> {
                Triple(
                    SourceHealthStatus.ACCOUNT_SUSPENDED,
                    API_FOOTBALL_SUSPENDED_DETAIL,
                    "Suspended"
                )
            }
            isPlanWindowNotice -> {
                Triple(
                    SourceHealthStatus.HEALTHY,
                    "Active & Healthy • Free tier 3-day window",
                    baseQuotaLabel
                )
            }
            isParseErrorNotice -> {
                Triple(
                    SourceHealthStatus.PARSE_ERROR,
                    errorNote?.takeIf { it.isNotBlank() }
                        ?: "${provider.displayName} returned an unexpected or malformed payload.",
                    baseQuotaLabel
                )
            }
            !provider.requiresApiKey && (httpCode == 401 || httpCode == 403) -> {
                Triple(
                    SourceHealthStatus.HEALTHY,
                    "Public feed active • Cooldown fallback ready",
                    baseQuotaLabel
                )
            }
            provider == KickoffProviderId.SPORT_API_AI &&
                !isUsingCustomKey(provider) &&
                httpCode !in 200..299 &&
                resolveActiveApiKey(provider).isBlank() -> {
                Triple(
                    SourceHealthStatus.UNCONFIGURED,
                    "Optional secondary feed • Primary schedule sources active",
                    defaultQuotaLabel(provider, false)
                )
            }
            httpCode == 401 || httpCode == 403 -> {
                Triple(
                    SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                    errorNote?.takeIf { it.isNotBlank() }
                        ?: "${provider.displayName} rejected the API key (HTTP $httpCode). Update or reset your key in Sources & Keys.",
                    baseQuotaLabel
                )
            }
            httpCode == 429 || (remainingQuota != null && remainingQuota <= 0) -> {
                val isWarningOnly = remainingQuota != null && remainingQuota > 0
                val status = if (isWarningOnly) {
                    SourceHealthStatus.QUOTA_WARNING
                } else {
                    SourceHealthStatus.QUOTA_EXHAUSTED
                }
                val defaultCooldownNote = if (provider == KickoffProviderId.FOOTBALL_DATA_ORG) {
                    "Cooling down (10 req/min limit) • Resumes in ~60s while fallback feeds stay active"
                } else {
                    "${provider.displayName} reached its rate or daily quota limit ($baseQuotaLabel). Fallback sources are active."
                }
                val quotaText = if (remainingQuota != null) {
                    baseQuotaLabel
                } else if (provider == KickoffProviderId.API_FOOTBALL) {
                    "0 / 100 req today"
                } else {
                    "0 remaining (HTTP 429)"
                }
                Triple(
                    status,
                    errorNote?.takeIf { it.isNotBlank() } ?: defaultCooldownNote,
                    quotaText
                )
            }
            httpCode in 200..299 -> {
                if (remainingQuota != null && remainingQuota in 1..15 && provider == KickoffProviderId.API_FOOTBALL) {
                    Triple(
                        SourceHealthStatus.QUOTA_WARNING,
                        "Low daily quota ($remainingQuota / 100 remaining) • Reserved for Match Center dossiers",
                        baseQuotaLabel
                    )
                } else {
                    Triple(
                        SourceHealthStatus.HEALTHY,
                        errorNote?.takeIf { it.isNotBlank() } ?: "Verified live response (HTTP $httpCode)",
                        baseQuotaLabel
                    )
                }
            }
            httpCode in 500..599 -> {
                Triple(
                    SourceHealthStatus.TEMPORARY_OUTAGE,
                    errorNote?.takeIf { it.isNotBlank() }
                        ?: "${provider.displayName} is experiencing a temporary server outage (HTTP $httpCode). Multi-provider fallback is active.",
                    baseQuotaLabel
                )
            }
            httpCode <= 0 -> {
                Triple(
                    SourceHealthStatus.NETWORK_FAILURE,
                    errorNote?.takeIf { it.isNotBlank() }
                        ?: "${provider.displayName} network request failed or timed out. Multi-provider fallback is active.",
                    baseQuotaLabel
                )
            }
            else -> {
                Triple(
                    SourceHealthStatus.TEMPORARY_OUTAGE,
                    errorNote?.takeIf { it.isNotBlank() } ?: "Unexpected HTTP $httpCode response",
                    baseQuotaLabel
                )
            }
        }

        updateSingleProviderState(
            provider = provider,
            status = newStatus,
            statusDetail = detail,
            remainingQuotaLabel = finalQuotaLabel,
            lastCheckedEpochMs = now
        )
        refreshAlertBannerFromCurrentStates()
    }

    /**
     * Validates a candidate API key against the provider's lightweight status/competition endpoint
     * and saves it encrypted via [SecurityManager] when [saveIfValid] is true.
     */
    suspend fun validateAndSaveApiKey(
        provider: KickoffProviderId,
        candidateKey: String,
        saveIfValid: Boolean = true
    ): ApiKeyValidationResult = withContext(Dispatchers.IO) {
        val cleaned = candidateKey.trim()
        if (!provider.requiresApiKey) {
            return@withContext ApiKeyValidationResult(
                provider = provider,
                isValid = true,
                status = SourceHealthStatus.HEALTHY,
                message = "${provider.displayName} is a keyless public feed and does not require an API key."
            )
        }
        if (!isCleanedKeyUsable(cleaned) || cleaned.length < 8) {
            return@withContext ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                message = "Please enter a valid ${provider.displayName} key (at least 8 characters)."
            )
        }

        val result = executeLiveKeyValidationRequest(provider, cleaned)
        if (result.isValid && saveIfValid) {
            saveCustomApiKeyInternal(provider, cleaned)
        }
        updateSingleProviderState(
            provider = provider,
            status = result.status,
            statusDetail = result.message,
            remainingQuotaLabel = result.remainingQuotaLabel.ifBlank {
                defaultQuotaLabel(provider, true)
            },
            lastCheckedEpochMs = System.currentTimeMillis()
        )
        refreshAlertBannerFromCurrentStates()
        result
    }

    /**
     * Directly saves a custom API key encrypted via [SecurityManager] and updates the in-memory and flow states.
     */
    fun saveCustomApiKeyInternal(provider: KickoffProviderId, cleanedKey: String) {
        val trimmed = cleanedKey.trim()
        if (!isCleanedKeyUsable(trimmed)) return
        val encrypted = SecurityManager.encryptString(trimmed)
        prefs.edit().putString(prefKeyForProvider(provider), encrypted).apply()
        activeCustomKeyCache[provider] = trimmed
        resetCircuitBreaker(provider)
        updateSingleProviderState(
            provider = provider,
            status = SourceHealthStatus.HEALTHY,
            statusDetail = "Custom API key configured & encrypted",
            remainingQuotaLabel = defaultQuotaLabel(provider, true),
            lastCheckedEpochMs = System.currentTimeMillis()
        )
        refreshAlertBannerFromCurrentStates()
    }

    private fun executeLiveKeyValidationRequest(
        provider: KickoffProviderId,
        candidateKey: String
    ): ApiKeyValidationResult {
        return try {
            val request = when (provider) {
                KickoffProviderId.API_FOOTBALL -> {
                    Request.Builder()
                        .url("https://v3.football.api-sports.io/status")
                        .header("x-apisports-key", candidateKey)
                        .header("Accept", "application/json")
                        .build()
                }
                KickoffProviderId.FOOTBALL_DATA_ORG -> {
                    Request.Builder()
                        .url("https://api.football-data.org/v4/competitions/PL")
                        .header("X-Auth-Token", candidateKey)
                        .header("Accept", "application/json")
                        .build()
                }
                KickoffProviderId.SPORT_API_AI -> {
                    Request.Builder()
                        .url("https://sportapi.ai/api/v1/football/matches/live")
                        .header("X-Api-Key", candidateKey)
                        .header("Accept", "application/json")
                        .build()
                }
                else -> return ApiKeyValidationResult(
                    provider = provider,
                    isValid = true,
                    status = SourceHealthStatus.HEALTHY,
                    message = "${provider.displayName} active"
                )
            }

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val remainingHeader = response.header("x-ratelimit-requests-remaining")
                    ?: response.header("X-Requests-Available-Minute")
                parseValidationResponse(
                    provider = provider,
                    httpCode = response.code,
                    responseBody = body,
                    remainingHeader = remainingHeader
                )
            }
        } catch (e: org.json.JSONException) {
            ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.PARSE_ERROR,
                message = "${provider.displayName} returned malformed JSON: ${e.localizedMessage ?: "Parse error"}"
            )
        } catch (e: Exception) {
            ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.NETWORK_FAILURE,
                message = "Could not reach ${provider.endpointSummary}: ${e.localizedMessage ?: "Network timeout"}"
            )
        }
    }

    /**
     * Parses an HTTP status code, JSON body, and quota header from a provider validation call into an [ApiKeyValidationResult].
     */
    internal fun parseValidationResponse(
        provider: KickoffProviderId,
        httpCode: Int,
        responseBody: String,
        remainingHeader: String? = null
    ): ApiKeyValidationResult {
        val remainingInt = remainingHeader?.trim()?.toIntOrNull()
        if (!provider.requiresApiKey && (httpCode == 401 || httpCode == 403)) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = true,
                status = SourceHealthStatus.HEALTHY,
                message = "${provider.displayName} public feed active (multi-provider fallback ready)."
            )
        }
        if (httpCode == 401 || httpCode == 403) {
            if (responseBody.contains("suspended", ignoreCase = true) ||
                responseBody.contains("dashboard.api-football.com", ignoreCase = true)
            ) {
                return ApiKeyValidationResult(
                    provider = provider,
                    isValid = false,
                    status = SourceHealthStatus.ACCOUNT_SUSPENDED,
                    message = API_FOOTBALL_SUSPENDED_DETAIL,
                    remainingQuotaLabel = "Suspended"
                )
            }
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                message = "${provider.displayName} rejected the key (HTTP $httpCode: Unauthorized / Expired)."
            )
        }
        if (httpCode == 429) {
            val status = if (remainingInt != null && remainingInt > 0) {
                SourceHealthStatus.QUOTA_WARNING
            } else {
                SourceHealthStatus.QUOTA_EXHAUSTED
            }
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = status,
                message = "${provider.displayName} key is rate-limited or out of quota (HTTP 429).",
                remainingQuotaLabel = if (remainingInt != null) "$remainingInt remaining (HTTP 429)" else "0 remaining (HTTP 429)"
            )
        }
        if (httpCode in 500..599) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.TEMPORARY_OUTAGE,
                message = "${provider.displayName} returned server outage HTTP $httpCode."
            )
        }
        if (httpCode <= 0) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.NETWORK_FAILURE,
                message = "${provider.displayName} network request failed."
            )
        }
        if (httpCode !in 200..299) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.TEMPORARY_OUTAGE,
                message = "${provider.displayName} returned HTTP $httpCode."
            )
        }

        val trimmedBody = responseBody.trim()
        if (trimmedBody.isEmpty()) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.PARSE_ERROR,
                message = "${provider.displayName} returned an empty response payload."
            )
        }
        val root = runCatching { JSONObject(trimmedBody) }.getOrNull()
            ?: return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.PARSE_ERROR,
                message = "${provider.displayName} returned malformed JSON payload."
            )

        if (provider == KickoffProviderId.API_FOOTBALL) {
            val errorsObj = root.optJSONObject("errors")
            if (errorsObj != null && errorsObj.length() > 0) {
                val firstError = errorsObj.keys().asSequence().firstOrNull()?.let { k ->
                    errorsObj.optString(k, "")
                }.orEmpty()
                val lowerErr = firstError.lowercase(Locale.ROOT)
                return when {
                    lowerErr.contains("suspended") || lowerErr.contains("dashboard.api-football.com") -> {
                        ApiKeyValidationResult(
                            provider = provider,
                            isValid = false,
                            status = SourceHealthStatus.ACCOUNT_SUSPENDED,
                            message = API_FOOTBALL_SUSPENDED_DETAIL,
                            remainingQuotaLabel = "Suspended"
                        )
                    }
                    lowerErr.contains("free plans") || lowerErr.contains("do not have access to this date") -> {
                        ApiKeyValidationResult(
                            provider = provider,
                            isValid = true,
                            status = SourceHealthStatus.HEALTHY,
                            message = "Active & Healthy • Free tier 3-day window"
                        )
                    }
                    lowerErr.contains("limit") || lowerErr.contains("quota") || lowerErr.contains("request") -> {
                        ApiKeyValidationResult(
                            provider = provider,
                            isValid = false,
                            status = SourceHealthStatus.QUOTA_EXHAUSTED,
                            message = firstError.ifBlank { "API-Football daily quota reached." },
                            remainingQuotaLabel = "0 / 100 req today"
                        )
                    }
                    else -> {
                        ApiKeyValidationResult(
                            provider = provider,
                            isValid = false,
                            status = SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                            message = firstError.ifBlank { "Invalid or expired API-Football key." }
                        )
                    }
                }
            }

            val responseObj = root.optJSONObject("response")
            val requestsObj = responseObj?.optJSONObject("requests")
            val currentUsed = requestsObj?.optInt("current", -1) ?: -1
            val limitDay = requestsObj?.optInt("limit_day", 100) ?: 100
            val subActive = responseObj?.optJSONObject("subscription")?.optBoolean("active", true) ?: true
            if (!subActive) {
                return ApiKeyValidationResult(
                    provider = provider,
                    isValid = false,
                    status = SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                    message = "API-Football subscription is inactive or expired."
                )
            }
            val computedRemaining = when {
                remainingInt != null -> remainingInt
                currentUsed >= 0 && limitDay > 0 -> (limitDay - currentUsed).coerceAtLeast(0)
                else -> 100
            }
            val quotaStr = "$computedRemaining / $limitDay req today"
            if (computedRemaining <= 0) {
                return ApiKeyValidationResult(
                    provider = provider,
                    isValid = false,
                    status = SourceHealthStatus.QUOTA_EXHAUSTED,
                    message = "API-Football key is valid, but 0 / $limitDay daily requests remain today.",
                    remainingQuotaLabel = quotaStr
                )
            }
            return ApiKeyValidationResult(
                provider = provider,
                isValid = true,
                status = if (computedRemaining <= 15) SourceHealthStatus.QUOTA_WARNING else SourceHealthStatus.HEALTHY,
                message = "API-Football v3 key verified ($quotaStr).",
                remainingQuotaLabel = quotaStr
            )
        }

        val errorMsg = root.optString("message", root.optString("error", "")).trim()
        val errorCode = root.optInt("errorCode", 200)
        if (errorCode == 401 || errorCode == 403 ||
            errorMsg.contains("invalid", ignoreCase = true) ||
            errorMsg.contains("unauthorized", ignoreCase = true) ||
            (errorMsg.contains("token", ignoreCase = true) && errorMsg.contains("error", ignoreCase = true))
        ) {
            return ApiKeyValidationResult(
                provider = provider,
                isValid = false,
                status = SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
                message = errorMsg.ifBlank { "${provider.displayName} rejected the API key." }
            )
        }

        val quotaLabel = when {
            remainingInt != null && provider == KickoffProviderId.FOOTBALL_DATA_ORG ->
                "$remainingInt / 10 req/min"
            remainingInt != null ->
                "$remainingInt remaining"
            else -> defaultQuotaLabel(provider, true)
        }
        return ApiKeyValidationResult(
            provider = provider,
            isValid = true,
            status = SourceHealthStatus.HEALTHY,
            message = "${provider.displayName} key verified and active.",
            remainingQuotaLabel = quotaLabel
        )
    }

    /**
     * Pings all 6 Kickoff providers in parallel via `supervisorScope` and updates [sourceHealthFlow] and [activeSourceAlertFlow].
     */
    suspend fun checkAllSourcesHealth(): List<KickoffSourceHealthState> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updatedStates = supervisorScope {
            KickoffProviderId.entries.map { provider ->
                async {
                    checkSingleProviderHealth(provider, now)
                }
            }.awaitAll()
        }
        _sourceHealthFlow.value = updatedStates
        refreshAlertBannerFromCurrentStates()
        updatedStates
    }

    private fun checkSingleProviderHealth(
        provider: KickoffProviderId,
        nowEpochMs: Long
    ): KickoffSourceHealthState {
        // T-035: Sofascore is retired — never send HTTP probes to api.sofascore.com.
        if (provider == KickoffProviderId.SOFASCORE_LIVE) {
            return buildRetiredSofascoreState(lastCheckedEpochMs = nowEpochMs)
        }
        val customKey = readDecryptedCustomKey(provider)
        val activeKey = resolveActiveApiKey(provider)
        val isCustom = customKey.isNotBlank()
        val masked = maskApiKey(activeKey, provider.requiresApiKey)

        if (provider.requiresApiKey) {
            if (activeKey.isBlank()) {
                return KickoffSourceHealthState(
                    provider = provider,
                    status = SourceHealthStatus.UNCONFIGURED,
                    statusDetail = "No API key configured • Multi-provider fallback active",
                    remainingQuotaLabel = defaultQuotaLabel(provider, false),
                    isUsingCustomKey = false,
                    maskedKeyPreview = "Not Set (Optional)",
                    lastCheckedEpochMs = nowEpochMs
                )
            }
            val validation = executeLiveKeyValidationRequest(provider, activeKey)
            return KickoffSourceHealthState(
                provider = provider,
                status = validation.status,
                statusDetail = validation.message,
                remainingQuotaLabel = validation.remainingQuotaLabel.ifBlank {
                    defaultQuotaLabel(provider, true)
                },
                isUsingCustomKey = isCustom,
                maskedKeyPreview = masked,
                lastCheckedEpochMs = nowEpochMs
            )
        }

        // Keyless public feed probe (Sofascore excluded — retired)
        val probeRequest = when (provider) {
            KickoffProviderId.ESPN_SOCCER -> Request.Builder()
                .url("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard")
                .header("User-Agent", FootballRepository.SOFASCORE_BROWSER_USER_AGENT)
                .header("Accept", "application/json")
                .build()
            KickoffProviderId.THESPORTSDB -> Request.Builder()
                .url("${FootballRepository.THESPORTSDB_BASE_URL}/searchteams.php?t=Arsenal")
                .header("User-Agent", FootballRepository.SOFASCORE_BROWSER_USER_AGENT)
                .header("Accept", "application/json")
                .build()
            KickoffProviderId.SCORES_365 -> Request.Builder()
                .url("https://webws.365scores.com/web/games/allscores/?appTypeId=5&langId=1&sports=1")
                .header("User-Agent", FootballRepository.SOFASCORE_BROWSER_USER_AGENT)
                .header("Accept", "application/json")
                .build()
            else -> null
        }

        if (probeRequest == null) {
            return KickoffSourceHealthState(
                provider = provider,
                status = SourceHealthStatus.HEALTHY,
                statusDetail = "Public feed active",
                remainingQuotaLabel = defaultQuotaLabel(provider, true),
                isUsingCustomKey = false,
                maskedKeyPreview = "Keyless Public API",
                lastCheckedEpochMs = nowEpochMs
            )
        }

        return try {
            httpClient.newCall(probeRequest).execute().use { response ->
                val code = response.code
                val body = response.body?.string().orEmpty().trim()
                val (status, detail) = when {
                    code in 200..299 -> {
                        val root = runCatching { JSONObject(body) }.getOrNull()
                        when {
                            root == null -> {
                                SourceHealthStatus.PARSE_ERROR to
                                    "${provider.displayName} returned malformed or empty JSON (HTTP $code)"
                            }
                            provider == KickoffProviderId.ESPN_SOCCER &&
                                !root.has("events") &&
                                !root.has("leagues") -> {
                                SourceHealthStatus.PARSE_ERROR to
                                    "ESPN Soccer payload missing expected events/leagues schema"
                            }
                            else -> {
                                SourceHealthStatus.HEALTHY to
                                    "Public feed online & responding (HTTP $code)"
                            }
                        }
                    }
                    code == 429 -> {
                        SourceHealthStatus.QUOTA_EXHAUSTED to
                            "Rate-limited (HTTP 429) • Cooldown window active"
                    }
                    code in 500..599 -> {
                        SourceHealthStatus.TEMPORARY_OUTAGE to
                            "Temporary server outage (HTTP $code)"
                    }
                    else -> {
                        SourceHealthStatus.TEMPORARY_OUTAGE to
                            "Endpoint returned HTTP $code"
                    }
                }
                KickoffSourceHealthState(
                    provider = provider,
                    status = status,
                    statusDetail = detail,
                    remainingQuotaLabel = defaultQuotaLabel(provider, true),
                    isUsingCustomKey = false,
                    maskedKeyPreview = "Keyless Public API",
                    lastCheckedEpochMs = nowEpochMs
                )
            }
        } catch (e: org.json.JSONException) {
            KickoffSourceHealthState(
                provider = provider,
                status = SourceHealthStatus.PARSE_ERROR,
                statusDetail = "Parse error: ${e.localizedMessage ?: "Invalid JSON"}",
                remainingQuotaLabel = defaultQuotaLabel(provider, true),
                isUsingCustomKey = false,
                maskedKeyPreview = "Keyless Public API",
                lastCheckedEpochMs = nowEpochMs
            )
        } catch (e: Exception) {
            KickoffSourceHealthState(
                provider = provider,
                status = SourceHealthStatus.NETWORK_FAILURE,
                statusDetail = "Network failure: ${e.localizedMessage ?: "Connection timeout"}",
                remainingQuotaLabel = defaultQuotaLabel(provider, true),
                isUsingCustomKey = false,
                maskedKeyPreview = "Keyless Public API",
                lastCheckedEpochMs = nowEpochMs
            )
        }
    }

    private fun buildInitialHealthStates(): List<KickoffSourceHealthState> {
        return KickoffProviderId.entries.map { provider ->
            if (provider == KickoffProviderId.SOFASCORE_LIVE) {
                return@map buildRetiredSofascoreState(lastCheckedEpochMs = 0L)
            }
            val customKey = readDecryptedCustomKey(provider)
            val activeKey = resolveActiveApiKey(provider)
            val isConfigured = !provider.requiresApiKey || activeKey.isNotBlank()
            KickoffSourceHealthState(
                provider = provider,
                status = if (isConfigured) SourceHealthStatus.HEALTHY else SourceHealthStatus.UNCONFIGURED,
                statusDetail = when {
                    !provider.requiresApiKey -> "Public feed active • Zero API key required"
                    customKey.isNotBlank() -> "Custom API key active (AES-256 encrypted)"
                    isConfigured -> "Built-in API key active • Ready for live requests"
                    else -> "Optional key not set • Using multi-provider fallback"
                },
                remainingQuotaLabel = defaultQuotaLabel(provider, isConfigured),
                isUsingCustomKey = customKey.isNotBlank(),
                maskedKeyPreview = maskApiKey(activeKey, provider.requiresApiKey),
                lastCheckedEpochMs = 0L
            )
        }
    }

    private fun updateSingleProviderState(
        provider: KickoffProviderId,
        status: SourceHealthStatus,
        statusDetail: String,
        remainingQuotaLabel: String,
        lastCheckedEpochMs: Long
    ) {
        val customKey = readDecryptedCustomKey(provider)
        val activeKey = resolveActiveApiKey(provider)
        val masked = maskApiKey(activeKey, provider.requiresApiKey)
        _sourceHealthFlow.value = _sourceHealthFlow.value.map { existing ->
            if (existing.provider == provider) {
                existing.copy(
                    status = status,
                    statusDetail = statusDetail,
                    remainingQuotaLabel = remainingQuotaLabel,
                    isUsingCustomKey = customKey.isNotBlank(),
                    maskedKeyPreview = masked,
                    lastCheckedEpochMs = lastCheckedEpochMs
                )
            } else {
                existing
            }
        }
    }

    private fun refreshAlertBannerFromCurrentStates() {
        val states = _sourceHealthFlow.value
        val invalidCustomKeyState = states.firstOrNull {
            it.isUsingCustomKey &&
                (it.status == SourceHealthStatus.KEY_INVALID_OR_EXPIRED ||
                    it.status == SourceHealthStatus.ACCOUNT_SUSPENDED)
        }
        if (invalidCustomKeyState != null) {
            _activeSourceAlertFlow.value =
                "${invalidCustomKeyState.provider.displayName}: ${invalidCustomKeyState.statusDetail}"
            return
        }

        val hardErrorStatuses = setOf(
            SourceHealthStatus.KEY_INVALID_OR_EXPIRED,
            SourceHealthStatus.ACCOUNT_SUSPENDED,
            SourceHealthStatus.TEMPORARY_OUTAGE,
            SourceHealthStatus.NETWORK_FAILURE,
            SourceHealthStatus.PARSE_ERROR,
            @Suppress("DEPRECATION") SourceHealthStatus.UNREACHABLE
        )

        val apiFootballUnhealthy = states.firstOrNull { it.provider == KickoffProviderId.API_FOOTBALL }?.status in hardErrorStatuses
        val footballDataUnhealthy = states.firstOrNull { it.provider == KickoffProviderId.FOOTBALL_DATA_ORG }?.status in hardErrorStatuses
        if (apiFootballUnhealthy && footballDataUnhealthy) {
            val primaryFail = states.firstOrNull {
                it.provider == KickoffProviderId.API_FOOTBALL || it.provider == KickoffProviderId.FOOTBALL_DATA_ORG
            }
            _activeSourceAlertFlow.value = primaryFail?.let {
                "${it.provider.displayName}: ${it.statusDetail}"
            } ?: "Primary keyed schedule feeds are currently unavailable."
            return
        }

        val healthyCount = states.count { it.status == SourceHealthStatus.HEALTHY }
        if (healthyCount < 2) {
            val degradedState = states.firstOrNull { it.status in hardErrorStatuses }
            if (degradedState != null) {
                _activeSourceAlertFlow.value =
                    "${degradedState.provider.displayName}: ${degradedState.statusDetail}"
                return
            }
        }

        _activeSourceAlertFlow.value = null
    }

    companion object {
        const val PREFS_NAME = "setplay_kickoff_sources_v1"
        const val API_FOOTBALL_SUSPENDED_DETAIL =
            "Account suspended by provider — enter your own API-Football key or rely on active fallbacks"
        const val SOFASCORE_RETIRED_DETAIL =
            "Retired (provider terms — no public API)"
        private const val STATIC_INDEX_STALE_THRESHOLD_MS = 12L * 3_600_000L
        private const val KEY_PREFIX = "custom_api_key_"
        private const val QUOTA_DATE_PREFIX = "quota_utc_date_"
        private const val QUOTA_COUNT_PREFIX = "quota_utc_count_"
        private const val CIRCUIT_FAILURE_THRESHOLD = 3
        private const val CIRCUIT_BACKOFF_STEP1_MS = 60_000L
        private const val CIRCUIT_BACKOFF_STEP2_MS = 5L * 60_000L
        private const val CIRCUIT_BACKOFF_STEP3_MS = 15L * 60_000L
        private const val CIRCUIT_QUOTA_COOLDOWN_MS = 30L * 60_000L
        private const val CIRCUIT_KEYLESS_AUTH_COOLDOWN_MS = 6L * 60L * 60_000L

        internal val activeCustomKeyCache = ConcurrentHashMap<KickoffProviderId, String>()

        fun buildRetiredSofascoreState(lastCheckedEpochMs: Long = 0L): KickoffSourceHealthState =
            KickoffSourceHealthState(
                provider = KickoffProviderId.SOFASCORE_LIVE,
                status = SourceHealthStatus.UNCONFIGURED,
                statusDetail = SOFASCORE_RETIRED_DETAIL,
                remainingQuotaLabel = "Retired",
                isUsingCustomKey = false,
                maskedKeyPreview = "Disabled",
                lastCheckedEpochMs = lastCheckedEpochMs,
                isEnabled = false
            )

        fun buildPipelineDiagnosticsSummary(
            staticGeneratedAtMs: Long,
            coveredCount: Int,
            totalCount: Int,
            isEdgeConfigured: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): KickoffPipelineDiagnosticsSummary {
            val safeTotal = totalCount.coerceAtLeast(0)
            val safeCovered = if (safeTotal > 0) coveredCount.coerceIn(0, safeTotal) else coveredCount.coerceAtLeast(0)
            val ageHours = if (staticGeneratedAtMs > 0L) {
                (nowMs - staticGeneratedAtMs).coerceAtLeast(0L) / 3_600_000L
            } else {
                null
            }
            val isStale = staticGeneratedAtMs <= 0L || (nowMs - staticGeneratedAtMs) > STATIC_INDEX_STALE_THRESHOLD_MS
            return KickoffPipelineDiagnosticsSummary(
                staticIndexAgeHours = ageHours,
                isStaticIndexStale = isStale,
                coveredTournamentCount = safeCovered,
                totalTournamentCount = safeTotal,
                isEdgeWorkerConfigured = isEdgeConfigured,
                isDeviceTzDataStale = KickoffTimeEngine.isDeviceTzDataStale()
            )
        }

        private fun prefKeyForProvider(provider: KickoffProviderId): String =
            "$KEY_PREFIX${provider.id}"

        private fun quotaDatePrefKey(provider: KickoffProviderId): String =
            "$QUOTA_DATE_PREFIX${provider.id}"

        private fun quotaCountPrefKey(provider: KickoffProviderId): String =
            "$QUOTA_COUNT_PREFIX${provider.id}"

        fun formatUtcDateKey(nowMs: Long = System.currentTimeMillis()): String {
            val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            formatter.timeZone = TimeZone.getTimeZone("UTC")
            return formatter.format(Date(nowMs))
        }

        fun isCleanedKeyUsable(raw: String): Boolean {
            val trimmed = raw.trim()
            return trimmed.isNotBlank() &&
                !trimmed.startsWith("YOUR_", ignoreCase = true) &&
                !trimmed.startsWith("MY_", ignoreCase = true) &&
                !trimmed.equals("null", ignoreCase = true)
        }

        fun getDefaultBuildConfigKey(provider: KickoffProviderId): String {
            return when (provider) {
                KickoffProviderId.API_FOOTBALL -> {
                    val k = runCatching { BuildConfig.API_FOOTBALL_KEY.trim() }.getOrDefault("")
                    if (isCleanedKeyUsable(k)) k else ""
                }
                KickoffProviderId.FOOTBALL_DATA_ORG -> {
                    val k = runCatching { BuildConfig.FOOTBALL_DATA_KEY.trim() }.getOrDefault("")
                    if (isCleanedKeyUsable(k)) k else ""
                }
                KickoffProviderId.SPORT_API_AI -> {
                    val primary = runCatching { BuildConfig.SPORTAPI_AI_KEY.trim() }.getOrDefault("")
                    if (isCleanedKeyUsable(primary)) {
                        primary
                    } else {
                        val fallback = runCatching { BuildConfig.SPORT_API_KEY.trim() }.getOrDefault("")
                        if (isCleanedKeyUsable(fallback)) fallback else ""
                    }
                }
                else -> ""
            }
        }

        fun resolveCompanionActiveKey(provider: KickoffProviderId): String {
            val custom = activeCustomKeyCache[provider]?.trim().orEmpty()
            if (isCleanedKeyUsable(custom)) return custom
            return getDefaultBuildConfigKey(provider)
        }

        fun maskApiKey(key: String, requiresApiKey: Boolean): String {
            if (!requiresApiKey) return "Keyless Public API"
            val trimmed = key.trim()
            if (!isCleanedKeyUsable(trimmed)) return "Not Set (Optional)"
            if (trimmed.length <= 8) return "••••${trimmed.takeLast(2)}"
            return "${trimmed.take(4)}••••••••${trimmed.takeLast(4)}"
        }

        fun defaultQuotaLabel(provider: KickoffProviderId, isConfigured: Boolean): String {
            if (provider.requiresApiKey && !isConfigured) {
                return "Key not configured"
            }
            return when (provider) {
                KickoffProviderId.API_FOOTBALL -> "100 req/day (15 reserved for Dossiers)"
                KickoffProviderId.FOOTBALL_DATA_ORG -> "10 req/min sliding window"
                KickoffProviderId.SPORT_API_AI -> "2,000 req/day"
                KickoffProviderId.ESPN_SOCCER -> "Unlimited Public Scoreboard"
                KickoffProviderId.SOFASCORE_LIVE -> "Retired"
                KickoffProviderId.THESPORTSDB -> "30 req/min shared limiter"
                KickoffProviderId.SCORES_365 -> "Public Fallback Scoreboard"
            }
        }

        /**
         * Single source of truth for the count of ready schedule feeds (healthy active providers
         * plus optional unconfigured providers backed by multi-source fallback).
         */
        fun countReadySources(states: List<KickoffSourceHealthState>): Int {
            return states.count {
                it.status == SourceHealthStatus.HEALTHY || it.status == SourceHealthStatus.UNCONFIGURED
            }
        }

        /**
         * Single source of truth for actionable red-dot alerts. Transient per-minute QUOTA_WARNING
         * cooldowns never trigger red alerts while >= 2 healthy fallback feeds remain active.
         */
        fun countActionableAlerts(
            states: List<KickoffSourceHealthState>,
            activeAlertMessage: String? = null
        ): Int {
            if (states.isEmpty()) return if (!activeAlertMessage.isNullOrBlank()) 1 else 0
            val brokenCustomKeys = states.count {
                it.isUsingCustomKey &&
                    (it.status == SourceHealthStatus.KEY_INVALID_OR_EXPIRED ||
                        it.status == SourceHealthStatus.ACCOUNT_SUSPENDED)
            }
            if (brokenCustomKeys > 0) return brokenCustomKeys
            val healthyCount = states.count { it.status == SourceHealthStatus.HEALTHY }
            if (healthyCount < 2) {
                val hardDegraded = states.count {
                    it.status == SourceHealthStatus.KEY_INVALID_OR_EXPIRED ||
                        it.status == SourceHealthStatus.ACCOUNT_SUSPENDED ||
                        it.status == SourceHealthStatus.TEMPORARY_OUTAGE ||
                        it.status == SourceHealthStatus.NETWORK_FAILURE ||
                        it.status == SourceHealthStatus.PARSE_ERROR ||
                        it.status == @Suppress("DEPRECATION") SourceHealthStatus.UNREACHABLE
                }
                if (hardDegraded > 0) return hardDegraded
            }
            return if (!activeAlertMessage.isNullOrBlank()) 1 else 0
        }
    }
}
