package com.example

import com.example.data.local.SyncDeltaDao
import com.example.data.model.SyncDeltaRecordEntity
import com.example.data.sync.HybridLogicalClock
import com.example.data.sync.SyncDeltaAck
import com.example.data.sync.SyncDeltaEngine
import com.example.data.sync.SyncDeltaPacket
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit & source-contract tests for PH-40 (Sync v3 Phase A — Core Integrity & Delta Hardening).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncIntegrityPh40Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    private class FakeSyncDeltaDao(initial: List<SyncDeltaRecordEntity>) : SyncDeltaDao {
        private val rows = initial.associateBy { it.recordKey }.toMutableMap()
        override suspend fun getByKey(recordKey: String): SyncDeltaRecordEntity? = rows[recordKey]
        override suspend fun getDeltasSince(sinceRevision: Long, limit: Int): List<SyncDeltaRecordEntity> =
            rows.values.filter { it.revision > sinceRevision }.sortedBy { it.revision }.take(limit)
        override suspend fun getMaxRevision(): Long? = rows.values.maxOfOrNull { it.revision }
        override suspend fun upsert(record: SyncDeltaRecordEntity) { rows[record.recordKey] = record }
        override suspend fun upsertAll(records: List<SyncDeltaRecordEntity>) { records.forEach { rows[it.recordKey] = it } }
        override suspend fun pruneOldTombstones(cutoffTimestampMs: Long): Int = 0
    }

    @Test
    fun hybridLogicalClockReceive_advancesAheadOfFutureRemoteAndMonotonicallyOnTies() {
        val local = HybridLogicalClock(hlcTimestampMs = 1_000L, hlcCounter = 2, originDeviceId = "phone-1")
        val futureRemote = HybridLogicalClock(hlcTimestampMs = 5_000L, hlcCounter = 4, originDeviceId = "tv-1")

        // Remote wall clock ahead of local physical clock -> adopt remoteTs and bump counter
        val received = HybridLogicalClock.receive(1_200L, local, futureRemote, "phone-1")
        assertEquals(5_000L, received.hlcTimestampMs)
        assertEquals(5, received.hlcCounter)
        assertEquals("phone-1", received.originDeviceId)

        // Timestamp tie between local and remote -> maxOf(localCounter, remoteCounter) + 1
        val tiedRemote = HybridLogicalClock(hlcTimestampMs = 5_000L, hlcCounter = 7, originDeviceId = "tv-1")
        val tied = HybridLogicalClock.receive(4_000L, received, tiedRemote, "phone-1")
        assertEquals(5_000L, tied.hlcTimestampMs)
        assertEquals(8, tied.hlcCounter)

        // Physical clock strictly ahead of both -> adopt physicalNow and reset counter to 0
        val advanced = HybridLogicalClock.receive(9_000L, tied, tiedRemote, "phone-1")
        assertEquals(9_000L, advanced.hlcTimestampMs)
        assertEquals(0, advanced.hlcCounter)
    }

    @Test
    fun buildOutgoingPacket_suppressesEchoesAdvancesCursorAndSetsHasMore() = runBlocking {
        val dao = FakeSyncDeltaDao(
            listOf(
                SyncDeltaRecordEntity("fav:1", "FAVORITE", """{"fav":true}""", false, 100L, 0, "phone-A", 1L),
                SyncDeltaRecordEntity("fav:2", "FAVORITE", """{"fav":true}""", false, 200L, 0, "tv-B", 2L),
                SyncDeltaRecordEntity("fav:3", "FAVORITE", """{"fav":true}""", false, 300L, 0, "phone-A", 3L),
                SyncDeltaRecordEntity("fav:4", "FAVORITE", """{"fav":true}""", false, 400L, 0, "tv-B", 4L)
            )
        )

        // Page 1 (limit=2) excluding phone-A: scans revisions 1 & 2, filters out rev 1, sets hasMore=true
        val page1 = SyncDeltaEngine.buildOutgoingPacket(
            dao = dao,
            localDeviceId = "tv-B",
            sinceRevision = 0L,
            limit = 2,
            excludeOriginDeviceId = "phone-A"
        )
        assertTrue(page1.hasMore)
        assertEquals(2L, page1.latestRevision)
        assertEquals(listOf("fav:2"), page1.entries.map { it.recordKey })

        // Page 2 (limit=2) from revision 2: scans revisions 3 & 4, filters out rev 3, hasMore=false
        val page2 = SyncDeltaEngine.buildOutgoingPacket(
            dao = dao,
            localDeviceId = "tv-B",
            sinceRevision = page1.latestRevision,
            limit = 2,
            excludeOriginDeviceId = "phone-A"
        )
        assertFalse(page2.hasMore)
        assertEquals(4L, page2.latestRevision)
        assertEquals(listOf("fav:4"), page2.entries.map { it.recordKey })
    }

    @Test
    fun syncDeltaPacketAndAck_roundTripJsonIncludingHasMoreAndAckKind() {
        val packet = SyncDeltaPacket(
            fromDeviceId = "tv-uuid-1",
            sinceRevision = 10L,
            latestRevision = 25L,
            entries = listOf(
                SyncDeltaRecordEntity("fav:99", "FAVORITE", """{"isFavorite":true}""", false, 1234L, 1, "tv-uuid-1", 25L)
            ),
            hasMore = true
        )
        val parsedPacket = SyncDeltaPacket.fromJson(packet.toJson())
        assertNotNull(parsedPacket)
        assertTrue(parsedPacket!!.hasMore)
        assertEquals(25L, parsedPacket.latestRevision)
        assertEquals(1, parsedPacket.entries.size)

        val ack = SyncDeltaAck(fromDeviceId = "phone-uuid-2", ackedRevision = 25L, appliedCount = 1, skippedCount = 0)
        val ackJson = ack.toJson()
        assertEquals(SyncDeltaPacket.FRAME_KIND_ACK, ackJson.getString("kind"))
        val parsedAck = SyncDeltaAck.fromJson(ackJson)
        assertNotNull(parsedAck)
        assertEquals("phone-uuid-2", parsedAck!!.fromDeviceId)
        assertEquals(25L, parsedAck.ackedRevision)
        assertEquals(1, parsedAck.appliedCount)
        assertEquals(0, parsedAck.skippedCount)
    }

    @Test
    fun sourceContracts_enforceDeviceIdWatermarksAckRejoinV2AndAdr004PlaylistIndependence() {
        val mainVm = resolveProjectFile("app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        assertTrue(mainVm.contains("tvSyncState.value.connectedPeerDeviceId"))
        assertFalse(mainVm.contains("val peerId = tvSyncState.value.connectedPeerName"))
        assertTrue(mainVm.contains("excludeOriginDeviceId = fromDeviceId"))
        assertTrue(mainVm.contains("HybridLogicalClock.receive("))

        val vaultMethodStart = mainVm.indexOf("suspend fun applyIncomingVaultPayload")
        val vaultMethodEnd = mainVm.indexOf("fun confirmIncomingAccountImport")
        assertTrue(vaultMethodStart > 0 && vaultMethodEnd > vaultMethodStart)
        val vaultBody = mainVm.substring(vaultMethodStart, vaultMethodEnd)
        assertTrue(vaultBody.contains("if (previousActiveId == null)"))
        assertTrue(vaultBody.contains("repository.setActivePlaylist(updatedPlaylist.id)"))
        assertTrue(vaultBody.contains("repository.setActivePlaylist(existing.id)"))

        val syncMgr = resolveProjectFile("app/src/main/java/com/example/data/sync/TvSyncManager.kt").readText()
        assertTrue(syncMgr.contains("SyncDeltaPacket.FRAME_KIND_ACK"))
        assertTrue(syncMgr.contains("fun getSavedTvV2Target()"))
        assertTrue(syncMgr.contains("val connectedPeerDeviceId: String = \"\""))
        val rejoinStart = syncMgr.indexOf("suspend fun rejoinLastTvHost")
        val rejoinEnd = syncMgr.indexOf("private fun saveLastPairedTvHost")
        assertTrue(rejoinStart > 0 && rejoinEnd > rejoinStart)
        val rejoinBody = syncMgr.substring(rejoinStart, rejoinEnd)
        assertTrue(rejoinBody.contains("getSavedTvV2Target()"))
        assertTrue(rejoinBody.contains("pairingController.getPairedDevice(tvDeviceId)"))
    }
}
