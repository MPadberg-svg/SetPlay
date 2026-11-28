package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.sync.RemotePlayCommand
import com.example.data.sync.SyncCommandEnvelope
import com.example.data.sync.SyncCommandGate
import com.example.data.sync.SyncCommandType
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncPlaybackErrorCode
import com.example.data.sync.SyncSessionLifecycleState
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvPlaybackSwitchCoordinator
import com.example.data.sync.TvSyncManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncV2CommandGateTest {

    @Test
    fun t002_commandGateRejectsDuplicatesOutOfOrderAndExpiredTtlCommands() {
        var fakeNow = 50_000L
        val gate = SyncCommandGate(nowMs = { fakeNow })

        // 1. Fresh valid seq=1 accepted
        val firstAck = gate.validate(
            SyncCommandEnvelope(
                cmdId = "cmd-001",
                seq = 1L,
                deviceId = "phone-alpha",
                issuedAtMs = fakeNow - 500L,
                ttlMs = 8_000L,
                type = SyncCommandType.CMD_PLAY
            ),
            currentStateVersion = 1L
        )
        assertTrue(firstAck.accepted)
        assertEquals(SyncPlaybackErrorCode.NONE, firstAck.errorCode)

        // 2. Duplicate cmdId rejected with STALE_COMMAND even with higher seq
        val dupAck = gate.validate(
            SyncCommandEnvelope(
                cmdId = "cmd-001",
                seq = 2L,
                deviceId = "phone-alpha",
                issuedAtMs = fakeNow,
                ttlMs = 8_000L,
                type = SyncCommandType.CMD_PAUSE
            )
        )
        assertFalse(dupAck.accepted)
        assertEquals(SyncPlaybackErrorCode.STALE_COMMAND, dupAck.errorCode)

        // 3. Out-of-order seq <= lastAppliedSeq rejected with STALE_COMMAND
        val outOfOrderAck = gate.validate(
            SyncCommandEnvelope(
                cmdId = "cmd-002",
                seq = 1L,
                deviceId = "phone-alpha",
                issuedAtMs = fakeNow,
                ttlMs = 8_000L,
                type = SyncCommandType.CMD_ZAP_NEXT
            )
        )
        assertFalse(outOfOrderAck.accepted)
        assertEquals(SyncPlaybackErrorCode.STALE_COMMAND, outOfOrderAck.errorCode)

        // 4. Expired TTL ((now - issuedAtMs) > ttlMs) rejected with STALE_COMMAND
        val expiredAck = gate.validate(
            SyncCommandEnvelope(
                cmdId = "cmd-003",
                seq = 2L,
                deviceId = "phone-alpha",
                issuedAtMs = fakeNow - 8_001L,
                ttlMs = 8_000L,
                type = SyncCommandType.CMD_STOP
            )
        )
        assertFalse(expiredAck.accepted)
        assertEquals(SyncPlaybackErrorCode.STALE_COMMAND, expiredAck.errorCode)

        // 5. Next in-order non-expired command succeeds
        val validNextAck = gate.validate(
            SyncCommandEnvelope(
                cmdId = "cmd-004",
                seq = 2L,
                deviceId = "phone-alpha",
                issuedAtMs = fakeNow - 8_000L,
                ttlMs = 8_000L,
                type = SyncCommandType.CMD_RESUME
            ),
            currentStateVersion = 2L
        )
        assertTrue(validNextAck.accepted)
        assertEquals(SyncPlaybackErrorCode.NONE, validNextAck.errorCode)
        assertEquals(2L, gate.getLastAppliedSeq("phone-alpha"))
    }

    @Test
    fun t002_commandGateEnforcesSinglePhoneLeaseAndAllowsTakeControlHandoff() {
        var fakeNow = 100_000L
        val gate = SyncCommandGate(nowMs = { fakeNow })

        // Phone A acquires lease on first mutating command
        val aPlay = gate.validate(
            SyncCommandEnvelope(
                cmdId = "a-1",
                seq = 1L,
                deviceId = "phone-A",
                issuedAtMs = fakeNow,
                type = SyncCommandType.CMD_PLAY
            )
        )
        assertTrue(aPlay.accepted)
        assertEquals("phone-A", gate.getActiveLeaseDeviceId())

        // Phone B attempts mutating command -> rejected with UNAUTHORIZED_LEASE
        val bRejected = gate.validate(
            SyncCommandEnvelope(
                cmdId = "b-1",
                seq = 1L,
                deviceId = "phone-B",
                issuedAtMs = fakeNow,
                type = SyncCommandType.CMD_PAUSE
            )
        )
        assertFalse(bRejected.accepted)
        assertEquals(SyncPlaybackErrorCode.UNAUTHORIZED_LEASE, bRejected.errorCode)
        assertEquals("phone-A", gate.getActiveLeaseDeviceId())

        // Phone B explicitly takes control -> lease transfers cleanly
        val bTakeControl = gate.validate(
            SyncCommandEnvelope(
                cmdId = "b-2",
                seq = 2L,
                deviceId = "phone-B",
                issuedAtMs = fakeNow,
                type = SyncCommandType.CMD_TAKE_CONTROL
            )
        )
        assertTrue(bTakeControl.accepted)
        assertEquals(SyncPlaybackErrorCode.NONE, bTakeControl.errorCode)
        assertEquals("phone-B", gate.getActiveLeaseDeviceId())

        // Phone A is now blocked with UNAUTHORIZED_LEASE
        val aBlocked = gate.validate(
            SyncCommandEnvelope(
                cmdId = "a-2",
                seq = 2L,
                deviceId = "phone-A",
                issuedAtMs = fakeNow,
                type = SyncCommandType.CMD_ZAP_NEXT
            )
        )
        assertFalse(aBlocked.accepted)
        assertEquals(SyncPlaybackErrorCode.UNAUTHORIZED_LEASE, aBlocked.errorCode)

        // Phone B mutating command succeeds
        val bZap = gate.validate(
            SyncCommandEnvelope(
                cmdId = "b-3",
                seq = 3L,
                deviceId = "phone-B",
                issuedAtMs = fakeNow,
                type = SyncCommandType.CMD_ZAP_NEXT
            )
        )
        assertTrue(bZap.accepted)
        assertEquals(SyncPlaybackErrorCode.NONE, bZap.errorCode)
    }

    @Test
    fun t002_conflatedPlaybackCoordinatorCancelsIntermediateRapidTapsAndReleasesPriorStream() = runBlocking {
        val events = Collections.synchronizedList(mutableListOf<String>())
        val stopCount = AtomicInteger(0)
        val stream1Started = CompletableDeferred<Unit>()

        val coordinator = TvPlaybackSwitchCoordinator(
            scope = this,
            stopAndReleaseCurrent = {
                stopCount.incrementAndGet()
                events.add("STOP")
            },
            startStream = { cmd ->
                events.add("START:${cmd.streamId}")
                if (cmd.streamId == "S1") {
                    stream1Started.complete(Unit)
                    delay(500L) // Long load that will be cancelled by rapid taps
                } else if (cmd.streamId == "S2") {
                    delay(500L)
                }
                events.add("DONE:${cmd.streamId}")
                SyncPlaybackErrorCode.NONE
            }
        )

        val initial = RemotePlayCommand(streamId = "S0", streamName = "Initial Channel", streamType = "live")
        coordinator.seedActiveStream(initial)

        val req1 = async(Dispatchers.Default) {
            coordinator.switchToStream(RemotePlayCommand("S1", "Channel 1", "live"))
        }
        withTimeout(2_000L) { stream1Started.await() }

        val req2 = async(Dispatchers.Default) {
            coordinator.switchToStream(RemotePlayCommand("S2", "Channel 2", "live"))
        }
        delay(20L)
        val req3 = async(Dispatchers.Default) {
            coordinator.switchToStream(RemotePlayCommand("S3", "Channel 3", "live"))
        }

        val out1 = req1.await()
        val out2 = req2.await()
        val out3 = req3.await()

        assertTrue("First rapid tap should be superseded", out1.superseded)
        assertTrue("Intermediate rapid tap should be superseded", out2.superseded)
        assertTrue("Latest rapid tap S3 must succeed", out3.success)
        assertEquals("S3", coordinator.getActiveStream()?.streamId)
        assertEquals("S0", coordinator.getRollbackStream()?.streamId)
        assertTrue("stopAndReleaseCurrent must run before opening next stream", stopCount.get() >= 2)
        assertFalse("Cancelled S1 must never finish", events.contains("DONE:S1"))
        assertFalse("Superseded S2 must never finish", events.contains("DONE:S2"))
        assertTrue("Latest S3 must finish", events.contains("DONE:S3"))

        val stopBeforeS3 = events.lastIndexOf("STOP")
        val startS3 = events.indexOf("START:S3")
        assertTrue("Prior stream release must occur strictly before START:S3", stopBeforeS3 in 0 until startS3)
    }

    @Test
    fun t002_playbackFailurePreservesRollbackStreamAndRestoresOnRollbackCommand() = runBlocking {
        val startedIds = Collections.synchronizedList(mutableListOf<String>())
        val stopCalls = AtomicInteger(0)

        val coordinator = TvPlaybackSwitchCoordinator(
            scope = this,
            stopAndReleaseCurrent = { stopCalls.incrementAndGet() },
            startStream = { cmd ->
                startedIds.add(cmd.streamId)
                if (cmd.streamId == "BROKEN_B") {
                    SyncPlaybackErrorCode.PROVIDER_REJECTED
                } else {
                    SyncPlaybackErrorCode.NONE
                }
            }
        )

        val streamA = RemotePlayCommand(streamId = "GOOD_A", streamName = "beIN Sports 1 HD", streamType = "live")
        val streamB = RemotePlayCommand(streamId = "BROKEN_B", streamName = "Broken PPV", streamType = "live")

        val openA = coordinator.switchToStream(streamA)
        assertTrue(openA.success)
        assertEquals("GOOD_A", coordinator.getActiveStream()?.streamId)

        // Switching to broken Stream B fails with PROVIDER_REJECTED and preserves Stream A for rollback
        val openB = coordinator.switchToStream(streamB)
        assertFalse(openB.success)
        assertEquals(SyncPlaybackErrorCode.PROVIDER_REJECTED, openB.errorCode)
        assertNotNull(coordinator.getRollbackStream())
        assertEquals("GOOD_A", coordinator.getRollbackStream()?.streamId)

        // Rollback restores Stream A cleanly after releasing failed slot
        val rollbackOutcome = coordinator.rollbackToPrevious()
        assertTrue(rollbackOutcome.success)
        assertEquals(SyncPlaybackErrorCode.NONE, rollbackOutcome.errorCode)
        assertEquals("GOOD_A", coordinator.getActiveStream()?.streamId)
        assertEquals(listOf("GOOD_A", "BROKEN_B", "GOOD_A"), startedIds)
        assertTrue(stopCalls.get() >= 3)
    }

    @Test
    fun t002_disconnectedPhoneRejectsCommandsImmediatelyWithoutStaleQueueReplay() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tvManager = TvSyncManager(context)
        val phoneManager = TvSyncManager(context)

        val tvPair = SyncCryptoEngine.generateEcdhKeyPair()
        val phonePair = SyncCryptoEngine.generateEcdhKeyPair()
        val sharedKey = SyncCryptoEngine.deriveSharedAesKey(
            tvPair.private,
            phonePair.public,
            "T002KEY".toByteArray(Charsets.UTF_8)
        )

        val executedCommandsOnTv = Collections.synchronizedList(mutableListOf<SyncCommandType>())

        try {
            // 1. While Phone WebSocket is DISCONNECTED, commands must fail immediately and never queue
            val disconnectedResult = phoneManager.sendSequencedCommand(
                type = SyncCommandType.CMD_PAUSE,
                payloadJson = "{}"
            )
            assertTrue("Disconnected phone must fail immediately", disconnectedResult.isFailure)

            // 2. Start TV v2 WebSocket server & publish live state
            tvManager.onV2NonPlayCommand = { envelope ->
                executedCommandsOnTv.add(envelope.type)
                SyncPlaybackErrorCode.NONE
            }
            val bindResult = tvManager.bindV2WebSocketEndpoint(
                sharedKeyProvider = { sharedKey },
                preferredPort = 0,
                bindAddress = "127.0.0.1"
            )
            assertTrue(bindResult.isSuccess)
            val port = bindResult.getOrThrow()

            tvManager.publishTvStateSnapshot(
                activeScreen = "PLAYER",
                isPlaying = true,
                streamId = "777",
                streamName = "Arryadia HD",
                streamType = "live",
                positionMs = 12_000L,
                durationMs = 0L,
                activeSubtitleLang = "ar"
            )

            // 3. Connect Phone -> automatically pulls fresh TvStateSnapshot with ZERO replayed stale commands
            val client = phoneManager.connectV2WebSocketClient(
                wsUrl = "ws://127.0.0.1:$port/ws/sync/v2",
                sharedKeyProvider = { sharedKey },
                reconnectInitialDelayMs = 200L,
                maxReconnectAttempts = 1
            )
            withTimeout(5_000L) {
                client.connectionState.first { it == TransportConnectionState.CONNECTED }
            }
            val syncedSnapshot = withTimeout(5_000L) {
                phoneManager.tvStateSnapshot.first { it.streamId == "777" && it.isPlaying }
            }
            assertEquals("Arryadia HD", syncedSnapshot.streamName)
            assertEquals(SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE, syncedSnapshot.lifecycleState)
            assertTrue("Stale CMD_PAUSE from disconnected state must NEVER replay", executedCommandsOnTv.isEmpty())

            // 4. Fresh live command while connected succeeds with accepted SyncCommandAck
            val liveAckResult = phoneManager.sendSequencedCommand(
                type = SyncCommandType.CMD_ZAP_NEXT,
                payloadJson = "{}"
            )
            assertTrue("Connected sequenced command must succeed", liveAckResult.isSuccess)
            val ack = liveAckResult.getOrThrow()
            assertTrue(ack.accepted)
            assertEquals(SyncPlaybackErrorCode.NONE, ack.errorCode)
            withTimeout(3_000L) {
                while (executedCommandsOnTv.isEmpty()) {
                    delay(20L)
                }
            }
            assertEquals(listOf(SyncCommandType.CMD_ZAP_NEXT), executedCommandsOnTv)
        } finally {
            phoneManager.shutdown()
            tvManager.shutdown()
        }
    }
}
