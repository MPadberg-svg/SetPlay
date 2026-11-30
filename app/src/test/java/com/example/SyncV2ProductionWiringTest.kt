package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.sync.SyncCommandType
import com.example.data.sync.SyncDeltaEngine
import com.example.data.sync.SyncPlaybackErrorCode
import com.example.data.sync.SyncRole
import com.example.data.sync.SyncSessionLifecycleState
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvSyncManager
import com.example.data.sync.TvSyncSessionState
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncV2ProductionWiringTest {

    private lateinit var app: Application
    private lateinit var httpClient: OkHttpClient

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("setplay_tv_sync_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        app.getSharedPreferences("setplay_sync_v2_trust_store", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        httpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    private suspend fun awaitTvHostV2Ready(
        stateFlow: StateFlow<TvSyncSessionState>,
        timeoutMs: Long = 5_000L
    ): TvSyncSessionState {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = stateFlow.value
            if (s.role == SyncRole.TV_HOST &&
                s.localIpAddress.isNotBlank() &&
                s.serverPort > 0 &&
                s.v2WsPort > 0 &&
                s.lastSyncStatusMessage.startsWith("TV Host listening")
            ) {
                return s
            }
            delay(20L)
        }
        return stateFlow.value
    }

    @Test
    fun t022_productionTvHostAutoBindsV2WebSocketAndCompletesEcdhPairingEndToEnd() = runBlocking {
        val tvHost = TvSyncManager(app, httpClient = httpClient)
        val phoneController = TvSyncManager(app, httpClient = httpClient)
        var receivedPauseCommand = false
        tvHost.onV2NonPlayCommand = { envelope ->
            if (envelope.type == SyncCommandType.CMD_PAUSE) {
                receivedPauseCommand = true
            }
            SyncPlaybackErrorCode.NONE
        }

        try {
            assertTrue("Sync v2 should be enabled by default in production", tvHost.syncV2Enabled)
            tvHost.startTvHostServer(preferredPort = 19_910)
            val hostState = awaitTvHostV2Ready(tvHost.sessionState)

            assertTrue("HTTP bootstrap port should be bound", hostState.serverPort > 0)
            assertTrue("Sync v2 WebSocket port should auto-bind on TV Host start", hostState.v2WsPort > 0)
            assertNotNull("TV Host must expose an active v2 WebSocket server", tvHost.getV2WebSocketServer())

            val activeSession = tvHost.pairingController.getActivePairingSession()
            assertNotNull("TV Host must auto-create an active EphemeralPairingSession", activeSession)
            val qrUri = tvHost.buildQrPairingPayloadV2(hostIp = "127.0.0.1")
            assertTrue(
                "QR payload should use v2 URI pointing to HTTP bootstrap port",
                qrUri.startsWith("setplay://pair?v=2&") && qrUri.contains("port=${hostState.serverPort}&")
            )

            val pairResult = phoneController.pairAndConnectV2(
                hostIp = "127.0.0.1",
                bootstrapPort = hostState.serverPort,
                pairingCode = activeSession!!.formattedCode,
                deviceName = "Pixel Test Phone"
            )
            assertTrue(
                "pairAndConnectV2 should succeed end-to-end: ${pairResult.exceptionOrNull()?.message}",
                pairResult.isSuccess
            )
            val phoneState = pairResult.getOrThrow()
            assertEquals(SyncRole.PHONE_CONTROLLER, phoneState.role)
            assertTrue(phoneState.isSyncActive)
            assertEquals(hostState.v2WsPort, phoneState.v2WsPort)
            assertEquals(
                TransportConnectionState.CONNECTED,
                phoneController.getV2WebSocketClient()?.connectionState?.value
            )
            assertTrue(
                "Phone lifecycle should be CONNECTED or TV_PLAYBACK_ACTIVE",
                phoneController.lifecycleState.value == SyncSessionLifecycleState.CONNECTED ||
                    phoneController.lifecycleState.value == SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
            )

            // Verify encrypted WebSocket channel works end-to-end with derived ECDH AES-256-GCM key
            val ackResult = phoneController.sendSequencedCommand(
                type = SyncCommandType.CMD_PAUSE,
                payloadJson = "{}"
            )
            assertTrue("Encrypted CMD_PAUSE over v2 WS should succeed", ackResult.isSuccess)
            assertEquals(SyncPlaybackErrorCode.NONE, ackResult.getOrThrow().errorCode)
            assertTrue("TV Host should have decrypted and executed CMD_PAUSE", receivedPauseCommand)
        } finally {
            phoneController.shutdown()
            tvHost.shutdown()
        }
    }

    @Test
    fun t022_remotePlayBlockedWhenStreamOrCategoryIsParentallyLocked() {
        // Locked stream while parental lock is still engaged -> MUST block
        assertTrue(
            isRemotePlayBlockedByParentalLock(
                streamIsLocked = true,
                categoryIsLocked = false,
                isParentalUnlocked = false
            )
        )
        // Locked category while parental lock is still engaged -> MUST block
        assertTrue(
            isRemotePlayBlockedByParentalLock(
                streamIsLocked = false,
                categoryIsLocked = true,
                isParentalUnlocked = false
            )
        )
        // Both locked while parental lock is still engaged -> MUST block
        assertTrue(
            isRemotePlayBlockedByParentalLock(
                streamIsLocked = true,
                categoryIsLocked = true,
                isParentalUnlocked = false
            )
        )
        // Parental session unlocked -> allowed
        assertFalse(
            isRemotePlayBlockedByParentalLock(
                streamIsLocked = true,
                categoryIsLocked = true,
                isParentalUnlocked = true
            )
        )
        // Unlocked stream & category -> allowed
        assertFalse(
            isRemotePlayBlockedByParentalLock(
                streamIsLocked = false,
                categoryIsLocked = false,
                isParentalUnlocked = false
            )
        )
    }

    @Test
    fun t022_localMutationPopulatesSyncDeltaRecordsTableForIncrementalSync() = runBlocking {
        val db = StreamVaultDatabase.getInstance(app)
        val baselineRev = db.syncDeltaDao().getMaxRevision() ?: 0L

        val viewModel = MainViewModel(app)
        try {
            val teamDelta = viewModel.recordSyncDeltaMutation(
                domain = SyncDeltaEngine.DOMAIN_TEAM,
                recordKey = "team:rma_001",
                payloadJson = JSONObject()
                    .put("teamId", "rma_001")
                    .put("teamName", "Real Madrid")
                    .toString(),
                isDeleted = false
            )
            val prefDelta = viewModel.recordSyncDeltaMutation(
                domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                recordKey = "pref:country_zone",
                payloadJson = JSONObject()
                    .put("value", "ES")
                    .put("countryCode", "ES")
                    .toString(),
                isDeleted = false
            )

            assertNotNull("Team mutation must persist a SyncDeltaRecordEntity", teamDelta)
            assertNotNull("Preference mutation must persist a SyncDeltaRecordEntity", prefDelta)
            assertTrue(
                "Monotonic revision must advance across mutations",
                prefDelta!!.revision > teamDelta!!.revision
            )

            val outgoingPacket = SyncDeltaEngine.buildOutgoingPacket(
                dao = db.syncDeltaDao(),
                localDeviceId = viewModel.tvSyncManager.getLocalSyncDeviceId(),
                sinceRevision = baselineRev
            )
            assertTrue(outgoingPacket.entries.size >= 2)
            assertTrue(outgoingPacket.entries.any { it.recordKey == "team:rma_001" && it.domain == SyncDeltaEngine.DOMAIN_TEAM })
            assertTrue(outgoingPacket.entries.any { it.recordKey == "pref:country_zone" && it.domain == SyncDeltaEngine.DOMAIN_PREFERENCE })
        } finally {
            viewModel.tvSyncManager.shutdown()
        }
    }
}
