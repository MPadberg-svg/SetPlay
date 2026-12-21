package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.source.IptvSourceType
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.VaultSyncPayload
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uSyncV2AndViewModelPh28Test {

    private lateinit var app: Application
    private lateinit var db: StreamVaultDatabase
    private var viewModel: MainViewModel? = null

    @Before
    fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        db = StreamVaultDatabase.getInstance(app)
        clearPlaylists()
    }

    @After
    fun tearDown() = runBlocking {
        runCatching { viewModel?.tvSyncManager?.shutdown() }
        viewModel = null
        clearPlaylists()
    }

    private suspend fun clearPlaylists() {
        db.playlistDao().getAllPlaylists().first().forEach { playlist ->
            runCatching { CatalogTaskOrchestrator.cancelPlaylistTasks(app, playlist.id) }
            db.playlistDao().deletePlaylist(playlist.id)
        }
    }

    private fun createViewModel(): MainViewModel = MainViewModel(app).also { vm ->
        vm.seedMatchesByDayForTesting(emptyMap())
        viewModel = vm
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for async condition", predicate())
    }

    @Test
    fun vaultSyncPayload_roundTripsM3uMetadataAndPreservesLegacyDefaults() {
        val payload = VaultSyncPayload(
            playlistName = "World M3U", serverUrl = "https://iptv.example/channels.m3u8",
            username = "", password = "", playlistType = IptvSourceType.M3U_URL.wireValue,
            epgUrl = "https://epg.example/guide.xml.gz", customUserAgent = "SetPlayM3U/2.19",
            autoRefreshHours = 12
        )
        val parsed = VaultSyncPayload.fromJson(payload.toJson())
        assertEquals("M3U_URL", parsed.playlistType)
        assertEquals("https://epg.example/guide.xml.gz", parsed.epgUrl)
        assertEquals("SetPlayM3U/2.19", parsed.customUserAgent)
        assertEquals(12, parsed.autoRefreshHours)

        val legacy = VaultSyncPayload.fromJson(
            JSONObject()
                .put("playlistName", "Legacy Xtream")
                .put("serverUrl", "https://xtream.example")
                .put("username", "user1")
                .put("password", "pass1")
        )
        assertEquals("XTREAM", legacy.playlistType)
        assertEquals("", legacy.epgUrl)
        assertEquals("", legacy.customUserAgent)
        assertEquals(24, legacy.autoRefreshHours)
    }

    @Test
    fun buildCurrentVaultSyncPayload_emitsM3uMetadataWhenM3uPlaylistActive() = runBlocking {
        val id = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Sports M3U", serverUrl = "https://sports.example/live.m3u8",
                username = "", password = "", isActive = true,
                sourceType = IptvSourceType.M3U_URL.wireValue,
                epgUrl = "https://sports.example/epg.xml",
                customUserAgent = "SportsAgent/1.0", autoRefreshHours = 6
            )
        )
        db.playlistDao().setActivePlaylist(id)

        val payload = createViewModel().buildCurrentVaultSyncPayload()
        assertEquals("M3U_URL", payload.playlistType)
        assertEquals("https://sports.example/live.m3u8", payload.serverUrl)
        assertEquals("https://sports.example/epg.xml", payload.epgUrl)
        assertEquals("SportsAgent/1.0", payload.customUserAgent)
        assertEquals(6, payload.autoRefreshHours)
    }

    @Test
    fun applyIncomingVaultPayload_foreignM3uQueuesPendingAndConfirmPersistsPlaylist() = runBlocking {
        val vm = createViewModel()
        val incoming = VaultSyncPayload(
            playlistName = "Phone M3U", serverUrl = "https://phone.example/foreign.m3u8",
            username = "", password = "", playlistType = IptvSourceType.M3U_URL.wireValue,
            epgUrl = "https://phone.example/guide.xml.gz", customUserAgent = "PhoneUA/3.0",
            autoRefreshHours = 12
        )

        vm.applyIncomingVaultPayload(incoming)
        val pending = vm.pendingIncomingAccountImport.value
        assertNotNull("Expected foreign M3U payload to queue confirmation gate", pending)
        assertEquals("https://phone.example/foreign.m3u8", pending?.serverUrl)

        vm.confirmIncomingAccountImport()
        awaitCondition {
            db.playlistDao().getAllPlaylists().first().any { it.serverUrl == "https://phone.example/foreign.m3u8" }
        }
        assertNull(vm.pendingIncomingAccountImport.value)

        val saved = db.playlistDao().getAllPlaylists().first()
            .first { it.serverUrl == "https://phone.example/foreign.m3u8" }
        assertEquals("M3U_URL", saved.sourceType)
        assertEquals("https://phone.example/guide.xml.gz", saved.epgUrl)
        assertEquals("PhoneUA/3.0", saved.customUserAgent)
        assertEquals(12, saved.autoRefreshHours)
        assertEquals("", saved.username)
    }

    @Test
    fun addM3uPlaylist_localFile_persistsM3uLocalWithBlankCredentials() = runBlocking {
        val vm = createViewModel()
        vm.addM3uPlaylist(
            name = "Offline Channels", playlistUrl = "",
            epgUrl = "https://epg.example/local.xml", customUserAgent = "LocalUA/1.0",
            localFilePath = "/tmp/offline_channels.m3u", autoRefreshHours = 48
        )

        awaitCondition {
            db.playlistDao().getAllPlaylists().first().any { it.localFilePath == "/tmp/offline_channels.m3u" }
        }

        val saved = db.playlistDao().getAllPlaylists().first()
            .first { it.localFilePath == "/tmp/offline_channels.m3u" }
        assertEquals("M3U_LOCAL", saved.sourceType)
        assertEquals("Offline Channels", saved.name)
        assertEquals("", saved.username)
        assertEquals("", saved.password)
        assertEquals("https://epg.example/local.xml", saved.epgUrl)
        assertEquals("LocalUA/1.0", saved.customUserAgent)
        assertEquals(48, saved.autoRefreshHours)
    }
}
