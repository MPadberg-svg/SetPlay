package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.local.SyncDeltaDao
import com.example.data.model.SyncDeltaRecordEntity
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncDeltaEngine
import com.example.data.sync.SyncDeltaPacket
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvSyncManager
import com.example.util.SecurityManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncV2DeltaEngineTest {

    private lateinit var database: StreamVaultDatabase
    private lateinit var dao: SyncDeltaDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.syncDeltaDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun t003_favoriteTombstoneWinsOverOlderLiveItemPreventingResurrection() = runBlocking {
        // 1. Live favorite recorded on TV at t = 1_000
        val initialLive = SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "fav:live:123",
            domain = SyncDeltaEngine.DOMAIN_FAVORITE,
            payloadJson = """{"streamId":123,"name":"beIN Sports 1 HD"}""",
            isDeleted = false,
            hlcTimestampMs = 1_000L,
            hlcCounter = 0,
            originDeviceId = "tv-living-room"
        )
        assertNotNull(initialLive)
        assertFalse(dao.getByKey("fav:live:123")!!.isDeleted)

        // 2. Phone un-favorites (tombstone) at newer HLC t = 2_000 -> overrides live item
        val deletePacket = SyncDeltaPacket(
            fromDeviceId = "phone-owner",
            sinceRevision = 0L,
            latestRevision = 1L,
            entries = listOf(
                SyncDeltaRecordEntity(
                    recordKey = "fav:live:123",
                    domain = SyncDeltaEngine.DOMAIN_FAVORITE,
                    payloadJson = "{}",
                    isDeleted = true,
                    hlcTimestampMs = 2_000L,
                    hlcCounter = 0,
                    originDeviceId = "phone-owner",
                    revision = 1L
                )
            )
        )
        val deleteMerge = SyncDeltaEngine.applyIncomingPacket(dao, deletePacket)
        assertEquals(1, deleteMerge.appliedCount)
        assertEquals(0, deleteMerge.skippedStaleCount)
        assertTrue("Tombstone must mark record deleted", dao.getByKey("fav:live:123")!!.isDeleted)

        // 3. Stale older live favorite arrives later (t = 1_500 < 2_000) -> MUST NOT resurrect
        val staleLivePacket = SyncDeltaPacket(
            fromDeviceId = "tablet-old",
            sinceRevision = 0L,
            latestRevision = 1L,
            entries = listOf(
                SyncDeltaRecordEntity(
                    recordKey = "fav:live:123",
                    domain = SyncDeltaEngine.DOMAIN_FAVORITE,
                    payloadJson = """{"streamId":123,"name":"beIN Sports 1 HD"}""",
                    isDeleted = false,
                    hlcTimestampMs = 1_500L,
                    hlcCounter = 5,
                    originDeviceId = "tablet-old",
                    revision = 1L
                )
            )
        )
        val staleMerge = SyncDeltaEngine.applyIncomingPacket(dao, staleLivePacket)
        assertEquals(0, staleMerge.appliedCount)
        assertEquals(1, staleMerge.skippedStaleCount)
        assertTrue("Stale live item must never resurrect deleted favorite", dao.getByKey("fav:live:123")!!.isDeleted)
    }

    @Test
    fun t003_resumeConflictPicksFarthestProgressWithinTenMinutesAndHonorsIntentionalRestart() = runBlocking {
        val baseTime = 10_000_000L
        val recordKey = "resume:movie:456"

        // Local device watched to 20:00 (1_200_000ms) at baseTime
        val local = SyncDeltaRecordEntity(
            recordKey = recordKey,
            domain = SyncDeltaEngine.DOMAIN_RESUME,
            payloadJson = """{"positionMs":1200000,"durationMs":7200000}""",
            isDeleted = false,
            hlcTimestampMs = baseTime,
            hlcCounter = 0,
            originDeviceId = "tv-1",
            revision = 1L
        )
        dao.upsert(local)

        // 1. Incoming slightly newer (+5 min, within 10-min window) but behind at 15:00 -> keep farthest (20:00)
        val behindIncoming = SyncDeltaRecordEntity(
            recordKey = recordKey,
            domain = SyncDeltaEngine.DOMAIN_RESUME,
            payloadJson = """{"positionMs":900000,"durationMs":7200000}""",
            isDeleted = false,
            hlcTimestampMs = baseTime + 300_000L,
            hlcCounter = 0,
            originDeviceId = "phone-1",
            revision = 2L
        )
        assertNull(
            "Shorter progress within 10-minute window must not regress farther local progress",
            SyncDeltaEngine.mergeIncomingEntry(local, behindIncoming)
        )

        // 2. Incoming within 10-min window (-2 min) but farther at 25:00 -> keep farthest (25:00)
        val fartherIncoming = SyncDeltaRecordEntity(
            recordKey = recordKey,
            domain = SyncDeltaEngine.DOMAIN_RESUME,
            payloadJson = """{"positionMs":1500000,"durationMs":7200000}""",
            isDeleted = false,
            hlcTimestampMs = baseTime - 120_000L,
            hlcCounter = 0,
            originDeviceId = "phone-1",
            revision = 3L
        )
        val mergedFarther = SyncDeltaEngine.mergeIncomingEntry(local, fartherIncoming)
        assertNotNull(mergedFarther)
        assertEquals(1_500_000L, JSONObject(mergedFarther!!.payloadJson).getLong("positionMs"))
        dao.upsert(mergedFarther)

        // 3. Intentional restart from 00:00 (positionMs == 0L with newer HLC, even within 10 min) -> wins!
        val restartIncoming = SyncDeltaRecordEntity(
            recordKey = recordKey,
            domain = SyncDeltaEngine.DOMAIN_RESUME,
            payloadJson = """{"positionMs":0,"durationMs":7200000}""",
            isDeleted = false,
            hlcTimestampMs = baseTime + 120_000L,
            hlcCounter = 0,
            originDeviceId = "phone-1",
            revision = 4L
        )
        val mergedRestart = SyncDeltaEngine.mergeIncomingEntry(mergedFarther, restartIncoming)
        assertNotNull("Intentional restart to 00:00 with newer HLC must win", mergedRestart)
        assertEquals(0L, JSONObject(mergedRestart!!.payloadJson).getLong("positionMs"))

        // 4. Outside 10-minute window (+15 min) with shorter position -> newest HLC wins
        val laterRewatch = SyncDeltaRecordEntity(
            recordKey = recordKey,
            domain = SyncDeltaEngine.DOMAIN_RESUME,
            payloadJson = """{"positionMs":300000,"durationMs":7200000}""",
            isDeleted = false,
            hlcTimestampMs = baseTime + 900_000L,
            hlcCounter = 0,
            originDeviceId = "tv-1",
            revision = 5L
        )
        val mergedOutsideWindow = SyncDeltaEngine.mergeIncomingEntry(mergedFarther, laterRewatch)
        assertNotNull("Updates beyond 10-minute window follow newest HLC", mergedOutsideWindow)
        assertEquals(300_000L, JSONObject(mergedOutsideWindow!!.payloadJson).getLong("positionMs"))
    }

    @Test
    fun t003_deviceLocalActivePlaylistAndHardwareKeysAreRejectedFromSync() = runBlocking {
        val deniedKeys = listOf(
            "device_buffer_cap",
            "device_pip_enabled",
            "device_active_screen",
            "device_active_playlist_id",
            "pref:device_active_playlist_id"
        )

        val entries = deniedKeys.mapIndexed { idx, key ->
            SyncDeltaRecordEntity(
                recordKey = key,
                domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                payloadJson = """{"value":"override_$idx"}""",
                isDeleted = false,
                hlcTimestampMs = 50_000L + idx,
                hlcCounter = 0,
                originDeviceId = "phone-remote",
                revision = idx.toLong() + 1L
            )
        } + listOf(
            SyncDeltaRecordEntity(
                recordKey = "pref:subtitle_lang",
                domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                payloadJson = """{"lang":"ar"}""",
                isDeleted = false,
                hlcTimestampMs = 50_100L,
                hlcCounter = 0,
                originDeviceId = "phone-remote",
                revision = 10L
            ),
            SyncDeltaRecordEntity(
                recordKey = "playlist:fp_abc123",
                domain = SyncDeltaEngine.DOMAIN_PLAYLIST,
                payloadJson = """{"name":"Main IPTV","serverUrl":"https://iptv.example.com","username":"alice","password":"super-secret-password"}""",
                isDeleted = false,
                hlcTimestampMs = 50_200L,
                hlcCounter = 0,
                originDeviceId = "phone-remote",
                revision = 11L
            )
        )

        // Every denylisted key is rejected by recordLocalMutation as well
        for (denied in deniedKeys) {
            assertNull(
                "recordLocalMutation must reject $denied",
                SyncDeltaEngine.recordLocalMutation(
                    dao = dao,
                    recordKey = denied,
                    domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                    payloadJson = """{"v":1}""",
                    hlcTimestampMs = 60_000L,
                    originDeviceId = "tv-local"
                )
            )
        }

        val packet = SyncDeltaPacket(
            fromDeviceId = "phone-remote",
            sinceRevision = 0L,
            latestRevision = 11L,
            entries = entries
        )
        val result = SyncDeltaEngine.applyIncomingPacket(dao, packet)

        assertEquals(2, result.appliedCount)
        assertEquals(deniedKeys.size, result.skippedStaleCount)
        for (denied in deniedKeys) {
            assertNull("Denylisted key $denied must never be stored in Room", dao.getByKey(denied))
        }

        // Allowed preference synced cleanly
        assertNotNull(dao.getByKey("pref:subtitle_lang"))

        // PLAYLIST credentials must be encrypted via SecurityManager (never plaintext)
        val storedPlaylist = dao.getByKey("playlist:fp_abc123")
        assertNotNull(storedPlaylist)
        assertFalse(
            "PLAYLIST delta payload must never store plaintext password",
            storedPlaylist!!.payloadJson.contains("super-secret-password")
        )
        val storedPassword = JSONObject(storedPlaylist.payloadJson).getString("password")
        assertTrue(
            storedPassword.startsWith(SecurityManager.ENCRYPTED_PREFIX) ||
                storedPassword.startsWith(SecurityManager.FALLBACK_PREFIX)
        )
        assertEquals("super-secret-password", SecurityManager.decryptSecret(storedPassword))
    }

    @Test
    fun t003_incrementalSinceRevisionPacketOnlyEmitsNewDeltasAndPrunesExpiredTombstones() = runBlocking {
        val nowMs = 200_000_000_000L
        val thirtyOneDaysAgo = nowMs - (31L * 24L * 60L * 60L * 1_000L)
        val fiveDaysAgo = nowMs - (5L * 24L * 60L * 60L * 1_000L)

        // Revisions 1..3 (including an expired 31-day tombstone and a fresh 5-day tombstone)
        SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "fav:live:old_deleted",
            domain = SyncDeltaEngine.DOMAIN_FAVORITE,
            payloadJson = "{}",
            isDeleted = true,
            hlcTimestampMs = thirtyOneDaysAgo,
            originDeviceId = "tv-host"
        )
        SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "fav:live:recent_deleted",
            domain = SyncDeltaEngine.DOMAIN_FAVORITE,
            payloadJson = "{}",
            isDeleted = true,
            hlcTimestampMs = fiveDaysAgo,
            originDeviceId = "tv-host"
        )
        SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "team:real_madrid",
            domain = SyncDeltaEngine.DOMAIN_TEAM,
            payloadJson = """{"name":"Real Madrid"}""",
            isDeleted = false,
            hlcTimestampMs = nowMs - 10_000L,
            originDeviceId = "tv-host"
        )

        val initialPacket = SyncDeltaEngine.buildOutgoingPacket(dao, "tv-host", sinceRevision = 0L)
        assertEquals(3, initialPacket.entries.size)
        assertEquals(3L, initialPacket.latestRevision)

        // JSON round-trip check
        val roundTripped = SyncDeltaPacket.fromJson(initialPacket.toJson())
        assertNotNull(roundTripped)
        assertEquals(initialPacket, roundTripped)

        // Revisions 4 & 5 added while peer was offline
        SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "team:barcelona",
            domain = SyncDeltaEngine.DOMAIN_TEAM,
            payloadJson = """{"name":"FC Barcelona"}""",
            isDeleted = false,
            hlcTimestampMs = nowMs - 5_000L,
            originDeviceId = "tv-host"
        )
        SyncDeltaEngine.recordLocalMutation(
            dao = dao,
            recordKey = "pref:subtitle_lang",
            domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
            payloadJson = """{"lang":"en"}""",
            isDeleted = false,
            hlcTimestampMs = nowMs - 1_000L,
            originDeviceId = "tv-host"
        )

        // Incremental packet since revision 3 MUST contain ONLY revisions 4 and 5
        val deltaOnly = SyncDeltaEngine.buildOutgoingPacket(dao, "tv-host", sinceRevision = 3L)
        assertEquals(2, deltaOnly.entries.size)
        assertEquals(listOf(4L, 5L), deltaOnly.entries.map { it.revision })
        assertEquals(5L, deltaOnly.latestRevision)

        // Verify TvSyncManager wires DELTA_SYNC_REQ / DELTA_SYNC_BATCH over loopback & persists peer revision watermark
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tvManager = TvSyncManager(context)
        val phoneManager = TvSyncManager(context)
        tvManager.clearLastAckedRevisionsByPeer()
        phoneManager.clearLastAckedRevisionsByPeer()

        val tvPair = SyncCryptoEngine.generateEcdhKeyPair()
        val phonePair = SyncCryptoEngine.generateEcdhKeyPair()
        val sharedKey = SyncCryptoEngine.deriveSharedAesKey(
            tvPair.private,
            phonePair.public,
            "T003DLT".toByteArray(Charsets.UTF_8)
        )
        try {
            val phoneReceivedBatch = CompletableDeferred<SyncDeltaPacket>()
            tvManager.onDeltaSyncRequestReceived = { _, sinceRev ->
                SyncDeltaEngine.buildOutgoingPacket(dao, "tv-host", sinceRevision = sinceRev)
            }
            phoneManager.onDeltaPacketReceived = { incoming ->
                phoneReceivedBatch.complete(incoming)
                null
            }
            phoneManager.updateLastAckedRevisionForPeer("tv-host", 3L)
            assertEquals(3L, phoneManager.getLastAckedRevisionForPeer("tv-host"))

            val port = tvManager.bindV2WebSocketEndpoint(
                sharedKeyProvider = { sharedKey },
                preferredPort = 0,
                bindAddress = "127.0.0.1"
            ).getOrThrow()
            val client = phoneManager.connectV2WebSocketClient(
                wsUrl = "ws://127.0.0.1:$port/ws/sync/v2",
                sharedKeyProvider = { sharedKey },
                reconnectInitialDelayMs = 200L,
                maxReconnectAttempts = 1
            )
            withTimeout(5_000L) {
                client.connectionState.first { it == TransportConnectionState.CONNECTED }
            }

            val reqRes = phoneManager.requestDeltaSyncWithPeer(peerDeviceId = "tv-host")
            assertTrue("requestDeltaSyncWithPeer must succeed over connected WS", reqRes.isSuccess)
            val receivedPacket = withTimeout(5_000L) { phoneReceivedBatch.await() }
            assertEquals(2, receivedPacket.entries.size)
            assertEquals(listOf(4L, 5L), receivedPacket.entries.map { it.revision })
            assertEquals(5L, receivedPacket.latestRevision)
        } finally {
            phoneManager.shutdown()
            tvManager.shutdown()
        }

        // Prune tombstones older than 30 days -> removes ONLY 31-day-old tombstone
        val prunedCount = SyncDeltaEngine.pruneExpiredTombstones(dao, nowMs = nowMs)
        assertEquals(1, prunedCount)
        assertNull("31-day-old tombstone must be pruned", dao.getByKey("fav:live:old_deleted"))
        assertNotNull("5-day-old tombstone must be retained", dao.getByKey("fav:live:recent_deleted"))
        assertNotNull("Live records must never be pruned", dao.getByKey("team:real_madrid"))
    }
}
