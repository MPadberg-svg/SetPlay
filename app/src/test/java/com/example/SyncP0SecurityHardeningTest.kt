package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.sync.RemotePlayCommand
import com.example.data.sync.SyncRole
import com.example.data.sync.TvSyncManager
import com.example.data.sync.TvSyncSessionState
import com.example.data.sync.VaultSyncPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncP0SecurityHardeningTest {

    private lateinit var app: Application
    private lateinit var httpClient: OkHttpClient

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("setplay_tv_sync_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        httpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    private suspend fun awaitTvHostListening(
        stateFlow: StateFlow<TvSyncSessionState>,
        timeoutMs: Long = 5_000L
    ): TvSyncSessionState {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = stateFlow.value
            if (s.role == SyncRole.TV_HOST &&
                s.localIpAddress.isNotBlank() &&
                s.lastSyncStatusMessage.startsWith("TV Host listening")
            ) {
                return s
            }
            delay(20L)
        }
        return stateFlow.value
    }

    @Test
    fun t016_nonAsciiArabicAndFrenchHttpPayloadsCompleteWithoutHangOrCorruption() = runBlocking {
        val tvHost = TvSyncManager(app, httpClient = httpClient)
        var receivedVault: VaultSyncPayload? = null
        var receivedPlayCmd: RemotePlayCommand? = null
        tvHost.onVaultPayloadReceived = { incoming ->
            receivedVault = incoming
            incoming
        }
        tvHost.onPlayCommandReceived = { cmd ->
            receivedPlayCmd = cmd
        }

        try {
            tvHost.startTvHostServer(preferredPort = 19_810)
            val hostState = awaitTvHostListening(tvHost.sessionState)
            val port = hostState.serverPort
            val pin = hostState.pairingPin
            assertTrue("Expected bound port > 0", port > 0)
            assertEquals(6, pin.length)

            val arabicAndFrenchPlaylistName = "قناة الرياضية العربية — Équipe Français"
            val arabicAndFrenchPeerName = "Téléphone Été العربية"
            val pairPayload = JSONObject().apply {
                put("pin", pin)
                put("peerName", arabicAndFrenchPeerName)
                put(
                    "vault",
                    VaultSyncPayload(
                        playlistName = arabicAndFrenchPlaylistName,
                        serverUrl = "https://iptv.example.com",
                        username = "utilisateur_éà",
                        password = "secret_initial_password",
                        favoriteStreamIds = listOf("live:101", "movie:202"),
                        countryZoneCode = "MA",
                        preferredSubtitleLang = "ar"
                    ).toJson()
                )
            }
            val pairRequest = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/pair")
                .header("X-SetPlay-Pin", pin)
                .post(pairPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(pairRequest).execute().use { response ->
                assertEquals(200, response.code)
                val respJson = JSONObject(response.body?.string().orEmpty())
                assertEquals("paired", respJson.optString("status"))
            }

            assertNotNull(receivedVault)
            assertEquals(arabicAndFrenchPlaylistName, receivedVault!!.playlistName)
            assertEquals("utilisateur_éà", receivedVault!!.username)

            val arabicAndFrenchStreamName = "قناة الرياضية العربية • Équipe Français"
            val playPayload = RemotePlayCommand(
                streamId = "777",
                streamName = arabicAndFrenchStreamName,
                streamType = "live",
                categoryId = "رياضة_français",
                preferredSubtitleLang = "fr"
            ).toJson().apply {
                put("pin", pin)
            }
            val playRequest = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/play")
                .header("X-SetPlay-Pin", pin)
                .post(playPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(playRequest).execute().use { response ->
                assertEquals(200, response.code)
                val respJson = JSONObject(response.body?.string().orEmpty())
                assertEquals("playing_on_tv", respJson.optString("status"))
                assertEquals(arabicAndFrenchStreamName, respJson.optString("tvNowPlayingTitle"))
            }

            assertNotNull(receivedPlayCmd)
            assertEquals(arabicAndFrenchStreamName, receivedPlayCmd!!.streamName)
            assertEquals("رياضة_français", receivedPlayCmd!!.categoryId)
            assertEquals(arabicAndFrenchStreamName, tvHost.sessionState.value.tvNowPlayingTitle)
        } finally {
            tvHost.shutdown()
        }
    }

    @Test
    fun t016_pairResponseNeverExposesDecryptedTvPassword() = runBlocking {
        val tvHost = TvSyncManager(app, httpClient = httpClient)
        val tvSecretPassword = "ultra_secret_tv_xtream_password_98765"
        tvHost.onVaultPayloadReceived = {
            VaultSyncPayload(
                playlistName = "Living Room 4K",
                serverUrl = "https://tv.setplay.local",
                username = "living_room_vip",
                password = tvSecretPassword,
                favoriteStreamIds = listOf("live:11", "series:22"),
                countryZoneCode = "FR",
                preferredSubtitleLang = "fr",
                episodeResumeMap = mapOf("1_ep_500" to 310_000L)
            )
        }

        try {
            tvHost.startTvHostServer(preferredPort = 19_830)
            val hostState = awaitTvHostListening(tvHost.sessionState)
            val port = hostState.serverPort
            val pin = hostState.pairingPin

            val pairBody = JSONObject().apply {
                put("pin", pin)
                put("peerName", "Audit Phone")
                put(
                    "vault",
                    VaultSyncPayload(
                        playlistName = "Phone Vault",
                        serverUrl = "https://phone.setplay.local",
                        username = "phone_user",
                        password = "phone_secret_password"
                    ).toJson()
                )
            }
            val request = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/pair")
                .header("X-SetPlay-Pin", pin)
                .post(pairBody.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                assertEquals(200, response.code)
                val rawBody = response.body?.string().orEmpty()
                assertFalse(
                    "Raw HTTP /api/sync/pair reply must never contain TV Xtream password",
                    rawBody.contains(tvSecretPassword)
                )
                val respJson = JSONObject(rawBody)
                val returnedVault = VaultSyncPayload.fromJson(respJson.optJSONObject("vault"))
                assertEquals("", returnedVault.password)
                assertEquals("Living Room 4K", returnedVault.playlistName)
                assertEquals("https://tv.setplay.local", returnedVault.serverUrl)
                assertEquals("living_room_vip", returnedVault.username)
                assertEquals(listOf("live:11", "series:22"), returnedVault.favoriteStreamIds)
                assertEquals("FR", returnedVault.countryZoneCode)
                assertEquals("fr", returnedVault.preferredSubtitleLang)
                assertEquals(310_000L, returnedVault.episodeResumeMap["1_ep_500"])
            }
        } finally {
            tvHost.shutdown()
        }
    }

    @Test
    fun t016_invalidPinAttemptsTrigger60SecondLockoutAndRejectQueryStringPin() = runBlocking {
        val fakeClockMs = AtomicLong(1_000_000L)
        val tvHost = TvSyncManager(
            context = app,
            httpClient = httpClient,
            clockMs = { fakeClockMs.get() }
        )

        try {
            tvHost.startTvHostServer(preferredPort = 19_850)
            val hostState = awaitTvHostListening(tvHost.sessionState)
            val port = hostState.serverPort
            val validPin = hostState.pairingPin
            val wrongPin = if (validPin == "000000") "999999" else "000000"

            // Attempt 1: valid PIN supplied ONLY in URL query string must be rejected with 403
            val queryPinRequest = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status?pin=$validPin")
                .get()
                .build()
            httpClient.newCall(queryPinRequest).execute().use { response ->
                assertEquals(403, response.code)
            }

            // Attempts 2, 3, 4: invalid PIN via header returns 403
            repeat(3) {
                val badRequest = Request.Builder()
                    .url("http://127.0.0.1:$port/api/sync/status")
                    .header("X-SetPlay-Pin", wrongPin)
                    .get()
                    .build()
                httpClient.newCall(badRequest).execute().use { response ->
                    assertEquals(403, response.code)
                }
            }

            // Attempt 5: 5th consecutive invalid attempt locks LAN auth for 60 seconds with HTTP 429
            val fifthBadRequest = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", wrongPin)
                .get()
                .build()
            httpClient.newCall(fifthBadRequest).execute().use { response ->
                assertEquals(429, response.code)
                val errJson = JSONObject(response.body?.string().orEmpty())
                assertEquals(
                    "Too many failed PIN attempts. Try again later.",
                    errJson.optString("error")
                )
            }

            // During the 60-second lockout window, even the VALID PIN is rejected with HTTP 429
            fakeClockMs.addAndGet(30_000L)
            val validDuringLockout = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", validPin)
                .get()
                .build()
            httpClient.newCall(validDuringLockout).execute().use { response ->
                assertEquals(429, response.code)
                val errJson = JSONObject(response.body?.string().orEmpty())
                assertEquals(
                    "Too many failed PIN attempts. Try again later.",
                    errJson.optString("error")
                )
            }

            // After 60 seconds have elapsed, lockout clears and valid PIN succeeds
            fakeClockMs.addAndGet(30_001L)
            val validAfterLockout = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", validPin)
                .get()
                .build()
            httpClient.newCall(validAfterLockout).execute().use { response ->
                assertEquals(200, response.code)
            }
        } finally {
            tvHost.shutdown()
        }
    }

    @Test
    fun t016_rotateTvHostPinInvalidatesOldPinAndAcceptsNewPin() = runBlocking {
        val tvHost = TvSyncManager(app, httpClient = httpClient)

        try {
            tvHost.startTvHostServer(preferredPort = 19_870)
            val hostState = awaitTvHostListening(tvHost.sessionState)
            val port = hostState.serverPort
            val oldPin = hostState.pairingPin
            assertEquals(6, oldPin.length)

            // Confirm old PIN works before rotation
            val beforeRotateReq = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", oldPin)
                .get()
                .build()
            httpClient.newCall(beforeRotateReq).execute().use { response ->
                assertEquals(200, response.code)
            }

            // Rotate PIN on demand
            val newPin = tvHost.rotateTvHostPin()
            assertEquals(6, newPin.length)
            assertTrue(newPin.all(Char::isDigit))
            assertNotEquals(oldPin, newPin)
            assertEquals(newPin, tvHost.sessionState.value.pairingPin)

            // Old PIN is immediately invalidated (403)
            val oldPinReq = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", oldPin)
                .get()
                .build()
            httpClient.newCall(oldPinReq).execute().use { response ->
                assertEquals(403, response.code)
            }

            // New PIN is immediately accepted (200)
            val newPinReq = Request.Builder()
                .url("http://127.0.0.1:$port/api/sync/status")
                .header("X-SetPlay-Pin", newPin)
                .get()
                .build()
            httpClient.newCall(newPinReq).execute().use { response ->
                assertEquals(200, response.code)
            }
        } finally {
            tvHost.shutdown()
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
