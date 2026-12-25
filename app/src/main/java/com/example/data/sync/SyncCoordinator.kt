package com.example.data.sync

import com.example.data.model.SyncDeltaRecordEntity

/**
 * Pluggable domain handler invoked by [SyncCoordinator] to apply merged delta records locally.
 */
interface SyncDomainHandler {
    val domainId: String
    fun matchesRecord(record: SyncDeltaRecordEntity): Boolean
    suspend fun applyRecord(record: SyncDeltaRecordEntity)
}

/**
 * Summary returned by [SyncCoordinator.applyIncomingRecords] after allowlist filtering and dispatch.
 */
data class SyncApplySummary(
    val appliedCount: Int,
    val ignoredUnsupportedCount: Int,
    val ignoredDeniedCount: Int
)

/**
 * Capability-aware domain registry and delta router decoupling sync dispatch from `MainViewModel`.
 */
class SyncCoordinator(
    private val handlers: List<SyncDomainHandler>
) {
    /**
     * Filters outgoing records against the ADR-004 device-local denylist and, when a
     * [NegotiatedSyncSession] is present, enforces strict allowlist domain negotiation.
     */
    fun filterOutgoingEntries(
        entries: List<SyncDeltaRecordEntity>,
        session: NegotiatedSyncSession?
    ): List<SyncDeltaRecordEntity> {
        return entries.filter { entry ->
            if (SyncDeltaEngine.isDeviceLocalDeniedKey(entry.recordKey)) {
                false
            } else if (session != null) {
                session.canSendRecord(entry.domain, entry.recordKey)
            } else {
                true
            }
        }
    }

    /**
     * Applies incoming merged records through registered [SyncDomainHandler]s.
     * Unknown future domains and non-negotiated domains are ignored safely without crashing
     * or emitting destructive tombstones.
     */
    suspend fun applyIncomingRecords(
        records: List<SyncDeltaRecordEntity>,
        session: NegotiatedSyncSession?
    ): SyncApplySummary {
        var applied = 0
        var ignoredUnsupported = 0
        var ignoredDenied = 0

        for (record in records) {
            if (SyncDeltaEngine.isDeviceLocalDeniedKey(record.recordKey)) {
                ignoredDenied += 1
            } else if (session != null && !session.canApplyIncomingRecord(record.domain, record.recordKey)) {
                ignoredUnsupported += 1
            } else {
                val handler = handlers.firstOrNull { it.matchesRecord(record) }
                if (handler == null) {
                    ignoredUnsupported += 1
                } else {
                    handler.applyRecord(record)
                    applied += 1
                }
            }
        }

        return SyncApplySummary(
            appliedCount = applied,
            ignoredUnsupportedCount = ignoredUnsupported,
            ignoredDeniedCount = ignoredDenied
        )
    }

    /**
     * Returns `true` when a freshly reinstalled device should hydrate from its peer first
     * (`sinceRevision = 0L`, no outgoing push) before emitting local records.
     */
    fun shouldDeferOutgoingPushForFreshInstall(
        localIsFreshInstall: Boolean,
        localMaxRevision: Long
    ): Boolean {
        return localIsFreshInstall && localMaxRevision == 0L
    }
}
