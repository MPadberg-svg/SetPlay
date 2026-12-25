package com.example

import com.example.data.sync.LanWebSocketClient
import com.example.data.sync.LanWebSocketServer
import com.example.data.sync.TransportConnectionState
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit & source-contract tests for PH-42 (Sync v3 Phase C — Live Delta Producers,
 * Per-Device Multi-Key Transport & NSD Auto-IP).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncLiveDeltaAndMultiDevicePh42Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun lanWebSocketServer_resolvesDistinctKeysPerDeviceIdAndBroadcastsEncryptedPerClient() = runBlocking {
        val keyA = ByteArray(32) { (it + 11).toByte() }
        val keyB = ByteArray(32) { (it + 97).toByte() }
        val fallbackKey = ByteArray(32) { 0x55.toByte() }
        val keyMap = mapOf("phone-A" to keyA, "phone-B" to keyB)

        val server = LanWebSocketServer(
            sharedKeyProvider = { fallbackKey },
            clientKeyResolver = { headers ->
                val did = headers[LanWebSocketServer.HEADER_DEVICE_ID.lowercase(Locale.ROOT)].orEmpty().trim()
                keyMap[did]
            }
        )
        val clientA = LanWebSocketClient(
            sharedKeyProvider = { keyA },
            clientDeviceIdProvider = { "phone-A" },
            maxReconnectAttempts = 0
        )
        val clientB = LanWebSocketClient(
            sharedKeyProvider = { keyB },
            clientDeviceIdProvider = { "phone-B" },
            maxReconnectAttempts = 0
        )

        val receivedOnServerA = CompletableDeferred<String>()
        val receivedOnServerB = CompletableDeferred<String>()
        server.onClientDecryptedFrame = { _, plaintext ->
            when {
                plaintext.contains("from-phone-A") && !receivedOnServerA.isCompleted -> receivedOnServerA.complete(plaintext)
                plaintext.contains("from-phone-B") && !receivedOnServerB.isCompleted -> receivedOnServerB.complete(plaintext)
            }
        }

        try {
            val port = server.start(port = 0, bindAddress = "127.0.0.1")
            assertTrue("Expected ephemeral port > 0", port > 0)
            val wsUrl = "ws://127.0.0.1:$port/ws/sync/v2"

            clientA.connect(wsUrl)
            clientB.connect(wsUrl)
            withTimeout(5_000L) {
                clientA.connectionState.first { it == TransportConnectionState.CONNECTED }
                clientB.connectionState.first { it == TransportConnectionState.CONNECTED }
            }

            // Both phones send frames encrypted with their own distinct AES-256-GCM keys
            val msgA = """{"kind":"PING","msg":"from-phone-A"}"""
            val msgB = """{"kind":"PING","msg":"from-phone-B"}"""
            assertTrue(clientA.sendEncryptedFrame(msgA).isSuccess)
            assertTrue(clientB.sendEncryptedFrame(msgB).isSuccess)
            assertEquals(msgA, withTimeout(5_000L) { receivedOnServerA.await() })
            assertEquals(msgB, withTimeout(5_000L) { receivedOnServerB.await() })

            // Server broadcast re-encrypts per client so both phone-A and phone-B decrypt cleanly
            val broadcastReceivedA = CompletableDeferred<String>()
            val broadcastReceivedB = CompletableDeferred<String>()
            val jobA = launch(Dispatchers.IO) {
                broadcastReceivedA.complete(clientA.incomingFrames.first { it.contains("broadcast-v3") })
            }
            val jobB = launch(Dispatchers.IO) {
                broadcastReceivedB.complete(clientB.incomingFrames.first { it.contains("broadcast-v3") })
            }
            val broadcastPayload = """{"kind":"SYNC_NOTE","msg":"broadcast-v3"}"""
            assertTrue(server.sendEncryptedFrame(broadcastPayload).isSuccess)
            assertEquals(broadcastPayload, withTimeout(5_000L) { broadcastReceivedA.await() })
            assertEquals(broadcastPayload, withTimeout(5_000L) { broadcastReceivedB.await() })
            jobA.cancel()
            jobB.cancel()
        } finally {
            clientA.disconnect()
            clientB.disconnect()
            server.disconnect()
        }
    }

    @Test
    fun sourceContracts_wireNsdTxtAutoIpRejoinDebouncedPushAndDecoupledRepositoryProducers() {
        val syncMgr = resolveProjectFile("app/src/main/java/com/example/data/sync/TvSyncManager.kt").readText()
        assertTrue(syncMgr.contains("""setAttribute("did", localDeviceId)"""))
        assertTrue(syncMgr.contains("""setAttribute("pv", SyncHelloFrame.CURRENT_PROTOCOL_VERSION.toString())"""))
        assertTrue(syncMgr.contains("fun scheduleDebouncedDeltaPush("))
        val rejoinStart = syncMgr.indexOf("suspend fun rejoinLastTvHost")
        val rejoinEnd = syncMgr.indexOf("private fun saveLastPairedTvHost")
        assertTrue(rejoinStart > 0 && rejoinEnd > rejoinStart)
        val rejoinBody = syncMgr.substring(rejoinStart, rejoinEnd)
        assertTrue(rejoinBody.contains("discoveredTvHosts.firstOrNull"))

        val repo = resolveProjectFile("app/src/main/java/com/example/data/repository/IptvRepository.kt").readText()
        assertTrue(repo.contains("var onLocalSyncDeltaEvent:"))
        assertTrue(repo.contains("lastWatchDeltaEmitMsByKey"))
        assertTrue(repo.contains("30_000L"))
        val toggleStart = repo.indexOf("suspend fun toggleFavorite")
        val toggleEnd = repo.indexOf("suspend fun updateWatchHistory")
        assertTrue(repo.substring(toggleStart, toggleEnd).contains("onLocalSyncDeltaEvent?.invoke"))
        val removeStart = repo.indexOf("suspend fun removeFromContinueWatching")
        val removeEnd = repo.indexOf("suspend fun removeFromRecentlyWatched")
        assertTrue(repo.substring(removeStart, removeEnd).contains("onLocalSyncDeltaEvent?.invoke"))
        val tickStart = repo.indexOf("suspend fun savePlaybackProgressTick")
        val tickEnd = repo.indexOf("suspend fun getSavedPlaybackProgressMs")
        assertTrue(repo.substring(tickStart, tickEnd).contains("onLocalSyncDeltaEvent?.invoke"))

        val mainVm = resolveProjectFile("app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        assertTrue(mainVm.contains("repository.onLocalSyncDeltaEvent ="))
        val recordStart = mainVm.indexOf("suspend fun recordSyncDeltaMutation")
        val recordEnd = mainVm.indexOf("private suspend fun applyMergedDeltaRecordsLocally")
        assertTrue(recordStart > 0 && recordEnd > recordStart)
        assertTrue(mainVm.substring(recordStart, recordEnd).contains("tvSyncManager.scheduleDebouncedDeltaPush("))
    }
}
