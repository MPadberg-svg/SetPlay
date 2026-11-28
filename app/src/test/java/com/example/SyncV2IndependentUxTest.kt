package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.repository.MatchDayTab
import com.example.data.sync.RemoteNavMirrorCommand
import com.example.data.sync.RemotePlayCommand
import com.example.data.sync.SyncCommandEnvelope
import com.example.data.sync.SyncCommandType
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncPlaybackErrorCode
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvSyncManager
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncV2IndependentUxTest {

    private lateinit var application: Application
    private var phoneVm: MainViewModel? = null
    private var tvHost: TvSyncManager? = null

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
    }

    @After
    fun tearDown() {
        runCatching { phoneVm?.tvSyncManager?.shutdown() }
        runCatching { tvHost?.shutdown() }
        phoneVm = null
        tvHost = null
        EditionResolver.runtimeEditionOverride = null
    }

    private fun deriveTestSharedKey(): ByteArray {
        val kpA = SyncCryptoEngine.generateEcdhKeyPair()
        val kpB = SyncCryptoEngine.generateEcdhKeyPair()
        return SyncCryptoEngine.deriveSharedAesKey(
            localPrivate = kpA.private,
            remotePublic = kpB.public,
            salt = "T004UX".toByteArray(Charsets.UTF_8)
        )
    }

    private suspend fun createPairedPhoneVmAndTvHost(): Pair<MainViewModel, TvSyncManager> {
        val sharedKey = deriveTestSharedKey()
        val host = TvSyncManager(application)
        val boundPort = host.bindV2WebSocketEndpoint(
            sharedKeyProvider = { sharedKey },
            preferredPort = 0,
            bindAddress = "127.0.0.1"
        ).getOrThrow()

        val vm = MainViewModel(application)
        // Cancel background football network bootstrap so tests stay fast and deterministic
        vm.seedMatchesByDayForTesting(emptyMap())

        val client = vm.tvSyncManager.connectV2WebSocketClient(
            wsUrl = "ws://127.0.0.1:$boundPort/ws/sync/v2",
            sharedKeyProvider = { sharedKey },
            reconnectInitialDelayMs = 200L,
            maxReconnectAttempts = 3
        )
        withTimeout(5_000L) {
            client.connectionState.first { it == TransportConnectionState.CONNECTED }
        }
        // Let initial STATE_REQUEST/DELTA_SYNC_REQ settle
        delay(100L)

        phoneVm = vm
        tvHost = host
        return vm to host
    }

    @Test
    fun t004_phoneNavigationWhilePairedEmitsZeroAutoMirrorCommands() = runBlocking {
        val (vm, host) = createPairedPhoneVmAndTvHost()
        val receivedV2Commands = CopyOnWriteArrayList<SyncCommandEnvelope>()
        val receivedLegacyNavMirrors = CopyOnWriteArrayList<RemoteNavMirrorCommand>()

        host.onV2NonPlayCommand = { envelope ->
            receivedV2Commands.add(envelope)
            SyncPlaybackErrorCode.NONE
        }
        host.onNavMirrorReceived = { navCmd ->
            receivedLegacyNavMirrors.add(navCmd)
        }

        // Ordinary independent phone browsing across tabs, matchdays, and tournament filters
        vm.setScreen(AppScreen.LIVE_TV)
        vm.setScreen(AppScreen.MOVIES)
        vm.setScreen(AppScreen.SERIES)
        vm.setScreen(AppScreen.FAVORITES)
        vm.selectMatchDay(MatchDayTab.TOMORROW)
        vm.selectTournamentFilter("UCL")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        delay(300L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(AppScreen.FAVORITES, vm.currentScreen.value)
        assertEquals(MatchDayTab.TOMORROW, vm.selectedMatchDay.value)
        assertTrue(
            "Expected zero auto-mirror Sync v2 commands during independent phone browsing, got: $receivedV2Commands",
            receivedV2Commands.isEmpty()
        )
        assertTrue(
            "Expected zero legacy nav mirror commands during independent phone browsing, got: $receivedLegacyNavMirrors",
            receivedLegacyNavMirrors.isEmpty()
        )
    }

    @Test
    fun t004_explicitSendPageToTvAndRollbackDispatchSequencedCommands() = runBlocking {
        val (vm, host) = createPairedPhoneVmAndTvHost()
        val navEnvelopeDeferred = CompletableDeferred<SyncCommandEnvelope>()
        val restoredStreamDeferred = CompletableDeferred<RemotePlayCommand>()

        host.onV2NonPlayCommand = { envelope ->
            if (envelope.type == SyncCommandType.CMD_NAVIGATE_EXPLICIT && !navEnvelopeDeferred.isCompleted) {
                navEnvelopeDeferred.complete(envelope)
            }
            SyncPlaybackErrorCode.NONE
        }

        // 1. Explicit "Send Current Page to TV" dispatches sequenced CMD_NAVIGATE_EXPLICIT
        vm.setScreen(AppScreen.MOVIES)
        vm.sendCurrentPageToTvExplicitly(categoryId = "cinema_4k", searchQuery = "inception")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val receivedNav = withTimeout(5_000L) { navEnvelopeDeferred.await() }
        assertEquals(SyncCommandType.CMD_NAVIGATE_EXPLICIT, receivedNav.type)
        assertTrue("Command sequence must be positive", receivedNav.seq > 0L)
        val navJson = JSONObject(receivedNav.payloadJson)
        assertEquals("MOVIES", navJson.optString("screenName"))
        assertEquals("cinema_4k", navJson.optString("categoryId"))
        assertEquals("inception", navJson.optString("searchQuery"))

        // 2. Explicit "Resume Previous" dispatches sequenced CMD_ROLLBACK_PREVIOUS
        val previousStream = RemotePlayCommand(
            streamId = "101",
            streamName = "beIN Sports 1 HD",
            streamType = "live"
        )
        host.playbackSwitchCoordinator.seedActiveStream(previousStream)
        host.onV2StopAndReleaseCurrent = {}
        host.onV2StartStream = { cmd ->
            if (cmd.streamId == "202") {
                SyncPlaybackErrorCode.STREAM_UNAVAILABLE
            } else {
                if (!restoredStreamDeferred.isCompleted) {
                    restoredStreamDeferred.complete(cmd)
                }
                SyncPlaybackErrorCode.NONE
            }
        }

        val failedOutcome = host.playbackSwitchCoordinator.switchToStream(
            RemotePlayCommand(streamId = "202", streamName = "Broken Feed", streamType = "live")
        )
        assertEquals(SyncPlaybackErrorCode.STREAM_UNAVAILABLE, failedOutcome.errorCode)
        assertEquals("101", host.playbackSwitchCoordinator.getRollbackStream()?.streamId)

        vm.requestTvRollbackPreviousStream()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val restored = withTimeout(5_000L) { restoredStreamDeferred.await() }
        assertEquals("101", restored.streamId)
        assertEquals("beIN Sports 1 HD", restored.streamName)
    }

    @Test
    fun t004_localProfileSwitchDoesNotInterruptTvPlaybackWithoutExplicitCommand() = runBlocking {
        val (vm, host) = createPairedPhoneVmAndTvHost()
        val receivedCommands = CopyOnWriteArrayList<SyncCommandEnvelope>()
        val explicitProfileSwitchDeferred = CompletableDeferred<SyncCommandEnvelope>()

        host.onV2NonPlayCommand = { envelope ->
            receivedCommands.add(envelope)
            if (envelope.type == SyncCommandType.CMD_SWITCH_PROFILE && !explicitProfileSwitchDeferred.isCompleted) {
                explicitProfileSwitchDeferred.complete(envelope)
            }
            SyncPlaybackErrorCode.NONE
        }

        // TV is actively playing a live match
        host.publishTvStateSnapshot(
            activeScreen = "LIVE_TV",
            isPlaying = true,
            streamId = "777",
            streamName = "beIN Sports 1 HD",
            streamType = "live",
            positionMs = 15_000L,
            durationMs = 0L,
            activeSubtitleLang = ""
        )

        val playlistAId = vm.repository.addOrUpdatePlaylist(
            PlaylistEntity(
                name = "Vault Alpha",
                serverUrl = "http://alpha.example.test:8080",
                username = "userA",
                password = "secretA",
                isActive = true
            )
        )
        val playlistBId = vm.repository.addOrUpdatePlaylist(
            PlaylistEntity(
                name = "Vault Beta",
                serverUrl = "http://beta.example.test:8080",
                username = "userB",
                password = "secretB",
                isActive = false
            )
        )
        vm.repository.setActivePlaylist(playlistAId)

        // Normal local playlist switch on Phone (ADR-004: must NOT send CMD_SWITCH_PROFILE or interrupt TV)
        vm.switchPlaylist(playlistBId)
        withTimeout(4_000L) {
            while (vm.repository.getActivePlaylistOnce()?.id != playlistBId) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(25L)
            }
        }
        delay(250L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(playlistBId, vm.repository.getActivePlaylistOnce()?.id)
        assertTrue(
            "Local Phone playlist switch must NEVER emit CMD_SWITCH_PROFILE or interrupt TV",
            receivedCommands.none { it.type == SyncCommandType.CMD_SWITCH_PROFILE || it.type == SyncCommandType.CMD_STOP }
        )
        assertTrue("TV playback must remain active", host.tvStateSnapshot.value.isPlaying)
        assertEquals("beIN Sports 1 HD", host.tvStateSnapshot.value.streamName)

        // Now trigger explicit user-confirmed TV profile switch
        vm.requestTvProfileSwitchExplicitly(playlistBId)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val explicitCmd = withTimeout(5_000L) { explicitProfileSwitchDeferred.await() }
        assertEquals(SyncCommandType.CMD_SWITCH_PROFILE, explicitCmd.type)
        val payloadObj = JSONObject(explicitCmd.payloadJson)
        assertEquals(playlistBId, payloadObj.optLong("playlistId"))
        assertEquals("Vault Beta", payloadObj.optString("playlistName"))
    }
}
