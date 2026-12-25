package com.example.data.sync

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Capability access level advertised by a SetPlay peer for a given [SyncDomainId].
 */
enum class SyncAccessMode(val wireValue: String) {
    NONE("none"),
    READ_ONLY("ro"),
    READ_WRITE("rw");

    companion object {
        fun fromWireValue(raw: String?): SyncAccessMode {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "ro", "read_only" -> READ_ONLY
                "rw", "read_write" -> READ_WRITE
                else -> NONE
            }
        }
    }
}

/**
 * Canonical allowlist domain identifiers for Sync v3 capability negotiation.
 */
object SyncDomainId {
    const val CATALOG_SOURCES = "catalog.sources"
    const val LIBRARY_FAVORITES = "library.favorites"
    const val LIBRARY_WATCH_STATE = "library.watch_state"
    const val PLAYER_PREFERENCES = "player.preferences"
    const val KICKOFF_REGION = "kickoff.region"
    const val KICKOFF_TEAMS = "kickoff.teams"

    private val CANONICAL_DOMAINS: Set<String> = setOf(
        CATALOG_SOURCES,
        LIBRARY_FAVORITES,
        LIBRARY_WATCH_STATE,
        PLAYER_PREFERENCES,
        KICKOFF_REGION,
        KICKOFF_TEAMS
    )

    /**
     * Maps legacy Room `SyncDeltaRecordEntity` `(domain, recordKey)` pairs (or canonical IDs)
     * to canonical [SyncDomainId] values. Returns `null` for unknown or future domains so
     * unrecognized data is safely ignored rather than misrouted.
     */
    fun fromLegacyDomainAndKey(domain: String, recordKey: String): String? {
        val rawDomain = domain.trim()
        val lowerDomain = rawDomain.lowercase(Locale.ROOT)
        if (lowerDomain in CANONICAL_DOMAINS) {
            return lowerDomain
        }
        val cleanKey = recordKey.trim().lowercase(Locale.ROOT)
        return when (rawDomain.uppercase(Locale.ROOT)) {
            SyncDeltaEngine.DOMAIN_PLAYLIST -> CATALOG_SOURCES
            SyncDeltaEngine.DOMAIN_FAVORITE -> LIBRARY_FAVORITES
            SyncDeltaEngine.DOMAIN_RESUME -> LIBRARY_WATCH_STATE
            SyncDeltaEngine.DOMAIN_TEAM -> KICKOFF_TEAMS
            SyncDeltaEngine.DOMAIN_PREFERENCE -> when {
                cleanKey == "pref:country_zone" -> KICKOFF_REGION
                cleanKey.startsWith("pref:subtitle_") -> PLAYER_PREFERENCES
                else -> null
            }
            else -> null
        }
    }
}

/**
 * Sync v3 capability negotiation handshake exchanged over the encrypted LAN WebSocket channel.
 */
data class SyncHelloFrame(
    val protocolVersion: Int = CURRENT_PROTOCOL_VERSION,
    val minSupportedProtocol: Int = MIN_SUPPORTED_PROTOCOL_VERSION,
    val appVersionCode: Int = 0,
    val deviceId: String,
    val deviceName: String,
    val edition: String,
    val installId: String,
    val isFreshInstall: Boolean = false,
    val capabilities: Map<String, SyncAccessMode>,
    val supportedMatchDays: List<String> = emptyList()
) {
    fun toJson(): JSONObject {
        val capObj = JSONObject()
        for ((domainId, mode) in capabilities) {
            capObj.put(domainId, mode.wireValue)
        }
        val daysArr = JSONArray()
        for (day in supportedMatchDays) {
            daysArr.put(day)
        }
        return JSONObject().apply {
            put("kind", FRAME_KIND_HELLO)
            put("protocolVersion", protocolVersion)
            put("minSupportedProtocol", minSupportedProtocol)
            put("appVersionCode", appVersionCode)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("edition", edition)
            put("installId", installId)
            put("isFreshInstall", isFreshInstall)
            put("capabilities", capObj)
            put("supportedMatchDays", daysArr)
        }
    }

    companion object {
        const val CURRENT_PROTOCOL_VERSION = 3
        const val MIN_SUPPORTED_PROTOCOL_VERSION = 2
        const val FRAME_KIND_HELLO = "SYNC_HELLO"

        fun fromJson(obj: JSONObject): SyncHelloFrame? {
            val deviceId = obj.optString("deviceId", "").trim()
            if (deviceId.isEmpty()) return null
            val protocolVersion = obj.optInt("protocolVersion", MIN_SUPPORTED_PROTOCOL_VERSION)
                .coerceAtLeast(MIN_SUPPORTED_PROTOCOL_VERSION)
            val minSupportedProtocol = obj.optInt("minSupportedProtocol", MIN_SUPPORTED_PROTOCOL_VERSION)
                .coerceAtLeast(1)
            val appVersionCode = obj.optInt("appVersionCode", 0).coerceAtLeast(0)
            val deviceName = obj.optString("deviceName", "").trim()
            val edition = obj.optString("edition", "").trim().uppercase(Locale.ROOT)
            val installId = obj.optString("installId", "").trim()
            val isFreshInstall = obj.optBoolean("isFreshInstall", false)

            val capMap = linkedMapOf<String, SyncAccessMode>()
            val capObj = obj.optJSONObject("capabilities")
            if (capObj != null) {
                val keys = capObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next().trim()
                    if (key.isNotEmpty()) {
                        capMap[key] = SyncAccessMode.fromWireValue(capObj.optString(key, "none"))
                    }
                }
            }

            val days = mutableListOf<String>()
            val daysArr = obj.optJSONArray("supportedMatchDays")
            if (daysArr != null) {
                for (i in 0 until daysArr.length()) {
                    val day = daysArr.optString(i, "").trim().uppercase(Locale.ROOT)
                    if (day.isNotEmpty()) {
                        days.add(day)
                    }
                }
            }

            return SyncHelloFrame(
                protocolVersion = protocolVersion,
                minSupportedProtocol = minSupportedProtocol,
                appVersionCode = appVersionCode,
                deviceId = deviceId,
                deviceName = deviceName,
                edition = edition,
                installId = installId,
                isFreshInstall = isFreshInstall,
                capabilities = capMap,
                supportedMatchDays = days
            )
        }
    }
}

/**
 * Effective session capabilities negotiated between the local device and its connected peer.
 */
data class NegotiatedSyncSession(
    val protocolVersion: Int,
    val peerDeviceId: String,
    val peerEdition: String,
    val peerInstallId: String,
    val peerIsFreshInstall: Boolean,
    val readableDomainsFromPeer: Set<String>,
    val writableDomainsToPeer: Set<String>,
    val peerSupportedMatchDays: Set<String>
) {
    fun canSendRecord(domain: String, recordKey: String): Boolean {
        val canonical = SyncDomainId.fromLegacyDomainAndKey(domain, recordKey) ?: return false
        return canonical in writableDomainsToPeer
    }

    fun canApplyIncomingRecord(domain: String, recordKey: String): Boolean {
        val canonical = SyncDomainId.fromLegacyDomainAndKey(domain, recordKey) ?: return false
        return canonical in readableDomainsFromPeer
    }

    fun isPeerMatchDaySupported(dayName: String): Boolean {
        if (peerSupportedMatchDays.isEmpty()) return true
        val normalized = dayName.trim().uppercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        return normalized in peerSupportedMatchDays
    }
}

/**
 * Edition-aware default capability profiles and intersection negotiator for Phone <-> TV sync.
 */
object SyncCapabilityRegistry {

    private val TV_FORWARD_SEVEN_DAYS: List<String> = listOf(
        "TODAY",
        "TOMORROW",
        "DAY_PLUS_2",
        "DAY_PLUS_3",
        "DAY_PLUS_4",
        "DAY_PLUS_5",
        "DAY_PLUS_6"
    )

    private val PHONE_ALL_EIGHT_DAYS: List<String> = listOf(
        "YESTERDAY",
        "TODAY",
        "TOMORROW",
        "DAY_PLUS_2",
        "DAY_PLUS_3",
        "DAY_PLUS_4",
        "DAY_PLUS_5",
        "DAY_PLUS_6"
    )

    fun defaultCapabilitiesForEdition(edition: String): Map<String, SyncAccessMode> {
        val isTv = edition.trim().equals("TV", ignoreCase = true)
        return linkedMapOf(
            SyncDomainId.CATALOG_SOURCES to SyncAccessMode.READ_WRITE,
            SyncDomainId.LIBRARY_FAVORITES to SyncAccessMode.READ_WRITE,
            SyncDomainId.LIBRARY_WATCH_STATE to SyncAccessMode.READ_WRITE,
            SyncDomainId.PLAYER_PREFERENCES to SyncAccessMode.READ_WRITE,
            SyncDomainId.KICKOFF_REGION to SyncAccessMode.READ_WRITE,
            SyncDomainId.KICKOFF_TEAMS to if (isTv) SyncAccessMode.READ_ONLY else SyncAccessMode.READ_WRITE
        )
    }

    fun defaultSupportedMatchDaysForEdition(edition: String): List<String> {
        return if (edition.trim().equals("TV", ignoreCase = true)) {
            TV_FORWARD_SEVEN_DAYS
        } else {
            PHONE_ALL_EIGHT_DAYS
        }
    }

    fun negotiate(local: SyncHelloFrame, remote: SyncHelloFrame): NegotiatedSyncSession {
        val protocolVersion = minOf(local.protocolVersion, remote.protocolVersion)
            .coerceAtLeast(SyncHelloFrame.MIN_SUPPORTED_PROTOCOL_VERSION)

        val allDomains = local.capabilities.keys + remote.capabilities.keys
        val readableFromPeer = linkedSetOf<String>()
        val writableToPeer = linkedSetOf<String>()

        for (domainId in allDomains) {
            val localMode = local.capabilities[domainId] ?: SyncAccessMode.NONE
            val remoteMode = remote.capabilities[domainId] ?: SyncAccessMode.NONE
            if ((localMode == SyncAccessMode.READ_ONLY || localMode == SyncAccessMode.READ_WRITE) &&
                remoteMode == SyncAccessMode.READ_WRITE
            ) {
                readableFromPeer.add(domainId)
            }
            if (localMode == SyncAccessMode.READ_WRITE &&
                (remoteMode == SyncAccessMode.READ_ONLY || remoteMode == SyncAccessMode.READ_WRITE)
            ) {
                writableToPeer.add(domainId)
            }
        }

        val peerDays = remote.supportedMatchDays
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        return NegotiatedSyncSession(
            protocolVersion = protocolVersion,
            peerDeviceId = remote.deviceId,
            peerEdition = remote.edition,
            peerInstallId = remote.installId,
            peerIsFreshInstall = remote.isFreshInstall,
            readableDomainsFromPeer = readableFromPeer,
            writableDomainsToPeer = writableToPeer,
            peerSupportedMatchDays = peerDays
        )
    }

    fun legacyV2Fallback(local: SyncHelloFrame, peerDeviceId: String): NegotiatedSyncSession {
        val readable = local.capabilities
            .filterValues { it == SyncAccessMode.READ_ONLY || it == SyncAccessMode.READ_WRITE }
            .keys
            .toSet()
        val writable = local.capabilities
            .filterValues { it == SyncAccessMode.READ_WRITE }
            .keys
            .toSet()
        return NegotiatedSyncSession(
            protocolVersion = SyncHelloFrame.MIN_SUPPORTED_PROTOCOL_VERSION,
            peerDeviceId = peerDeviceId.trim(),
            peerEdition = "",
            peerInstallId = "",
            peerIsFreshInstall = false,
            readableDomainsFromPeer = readable,
            writableDomainsToPeer = writable,
            peerSupportedMatchDays = emptySet()
        )
    }
}

/**
 * Lightweight, UI-facing diagnostics snapshot for Sync v3 status rendering on Phone and TV.
 */
data class SyncDiagnosticsState(
    val protocolVersion: Int = 0,
    val isConnected: Boolean = false,
    val isSyncingNow: Boolean = false,
    val pendingLocalChangesCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
    val syncedDomainLabels: List<String> = emptyList(),
    val peerEdition: String = ""
)

/**
 * Formats negotiated Sync v3 domain identifiers into human-readable pill labels in deterministic order.
 */
fun formatSyncedDomainLabels(session: NegotiatedSyncSession?): List<String> {
    if (session == null) return emptyList()
    val readable = session.readableDomainsFromPeer
    val writable = session.writableDomainsToPeer
    val active = readable + writable
    val labels = mutableListOf<String>()

    if (SyncDomainId.CATALOG_SOURCES in active) labels.add("Sources")
    if (SyncDomainId.LIBRARY_FAVORITES in active) labels.add("Favorites")
    if (SyncDomainId.LIBRARY_WATCH_STATE in active) labels.add("Watch History")
    if (SyncDomainId.PLAYER_PREFERENCES in active) labels.add("Subtitles")
    if (SyncDomainId.KICKOFF_REGION in active) labels.add("Kickoff Region")
    if (SyncDomainId.KICKOFF_TEAMS in active) {
        val isBidirectional = SyncDomainId.KICKOFF_TEAMS in readable &&
            SyncDomainId.KICKOFF_TEAMS in writable
        labels.add(if (isBidirectional) "Kickoff Teams" else "Kickoff Teams (1-Way)")
    }
    return labels
}

/**
 * Formats a last-synced epoch timestamp into a concise relative human-readable label.
 */
fun formatLastSyncedRelativeLabel(
    lastSyncedAtMs: Long,
    nowMs: Long = System.currentTimeMillis()
): String {
    if (lastSyncedAtMs <= 0L) return "Not synced yet"
    val diff = (nowMs - lastSyncedAtMs).coerceAtLeast(0L)
    return when {
        diff < 60_000L -> "Just now"
        diff < 3_600_000L -> "${diff / 60_000L}m ago"
        diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
        else -> "${diff / 86_400_000L}d ago"
    }
}

