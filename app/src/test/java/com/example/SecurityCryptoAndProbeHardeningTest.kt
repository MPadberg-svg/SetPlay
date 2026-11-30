package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.ui.home.buildHonestStreamQualityLabel
import com.example.util.CredentialDecryptOutcome
import com.example.util.SecurityManager
import com.example.util.SetPlayLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityCryptoAndProbeHardeningTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        SecurityManager.initPersistence(app)
        SecurityManager.resetPinRateLimiter()
        SecurityManager.allowTestJvmFallback = true
    }

    @After
    fun tearDown() {
        SecurityManager.resetPinRateLimiter()
        SecurityManager.allowTestJvmFallback = true
    }

    @Test
    fun t021_redactSensitiveTextScrubsXtreamPathCredentialsAndPinLockoutPersistsAcrossReset() {
        // 1. Generic Xtream path scrubbing across /live/, /movie/, and /series/ without needing explicit secrets
        val liveUrl = "HTTP 403 fetching http://panel.example.net:8080/live/alice_vip/P@ssW0rd99/54321.ts"
        val movieUrl = "ExoPlayer failed https://vod.example.net/movie/bob_user/secret123/9988.mp4?token=abc"
        val seriesUrl = "Timeout on http://vod.example.net/series/charlie/topSecretPass/7711.mkv"

        val redactedLive = SecurityManager.redactSensitiveText(liveUrl)
        val redactedMovie = SecurityManager.redactSensitiveText(movieUrl)
        val redactedSeries = SecurityManager.redactSensitiveText(seriesUrl)

        assertTrue(
            "Live Xtream path credentials must be replaced with /***:***/",
            redactedLive.contains("/live/***:***/54321.ts")
        )
        assertFalse(redactedLive.contains("alice_vip"))
        assertFalse(redactedLive.contains("P@ssW0rd99"))

        assertTrue(
            "Movie Xtream path credentials must be replaced with /***:***/",
            redactedMovie.contains("/movie/***:***/9988.mp4")
        )
        assertFalse(redactedMovie.contains("bob_user"))
        assertFalse(redactedMovie.contains("secret123"))

        assertTrue(
            "Series Xtream path credentials must be replaced with /***:***/",
            redactedSeries.contains("/series/***:***/7711.mkv")
        )
        assertFalse(redactedSeries.contains("charlie"))
        assertFalse(redactedSeries.contains("topSecretPass"))

        // Verify SetPlayLog facade executes cleanly without throwing on sensitive messages
        SetPlayLog.d("T021Test", liveUrl)
        SetPlayLog.w("T021Test", movieUrl, IllegalStateException(seriesUrl))
        SetPlayLog.e("T021Test", seriesUrl)

        // 2. Persisted Parental PIN lockout survives simulated app force-stop / in-memory reset
        val storedPinHash = SecurityManager.hashPin("4826")
        val baseTimeMs = 2_000_000L
        repeat(5) {
            assertFalse(SecurityManager.verifyPin("1111", storedPinHash, nowMs = baseTimeMs))
        }
        assertTrue(
            "Lockout should be active immediately after 5 failed attempts",
            SecurityManager.getPinLockoutRemainingSeconds(nowMs = baseTimeMs + 5_000L) > 0
        )

        // Simulate app process death (in-memory state cleared, SharedPreferences preserved)
        SecurityManager.clearInMemoryPinLockoutStateForTest()
        assertEquals(0, SecurityManager.getPinLockoutRemainingSeconds(nowMs = baseTimeMs + 5_000L))

        // Cold-start persistence hydration restores the persisted lockout window
        SecurityManager.initPersistence(app)
        assertTrue(
            "Persisted lockout window must survive process restart after initPersistence()",
            SecurityManager.getPinLockoutRemainingSeconds(nowMs = baseTimeMs + 5_000L) > 0
        )
        assertFalse(
            "Even the correct PIN must remain rejected while persisted lockout is active",
            SecurityManager.verifyPin("4826", storedPinHash, nowMs = baseTimeMs + 5_000L)
        )
        // Once lockout window expires, the correct PIN succeeds and clears lockout
        assertTrue(SecurityManager.verifyPin("4826", storedPinHash, nowMs = baseTimeMs + 35_000L))
    }

    @Test
    fun t021_decryptCredentialOutcomeReturnsRequiresReauthOnCorruptedCiphertext() {
        val rawSecret = "XtreamVault!2026"
        val validEncrypted = SecurityManager.encryptCredential(rawSecret)
        assertTrue(validEncrypted.startsWith(SecurityManager.ENCRYPTED_PREFIX))

        // Valid ciphertext returns Success with exact plaintext
        val validOutcome = SecurityManager.decryptCredentialOutcome(validEncrypted)
        assertEquals(CredentialDecryptOutcome.Success(rawSecret), validOutcome)

        // Corrupted Base64 ciphertext returns RequiresReauth
        val badBase64Outcome = SecurityManager.decryptCredentialOutcome("${SecurityManager.ENCRYPTED_PREFIX}!!!not-valid-base64!!!")
        assertEquals(CredentialDecryptOutcome.RequiresReauth, badBase64Outcome)

        // Truncated payload (too short for 12-byte GCM IV + tag) returns RequiresReauth
        val shortOutcome = SecurityManager.decryptCredentialOutcome("${SecurityManager.ENCRYPTED_PREFIX}AAAA")
        assertEquals(CredentialDecryptOutcome.RequiresReauth, shortOutcome)

        // Tampered GCM ciphertext (valid Base64, corrupted auth tag) returns RequiresReauth
        val tamperedChars = validEncrypted.toCharArray()
        val lastIdx = tamperedChars.lastIndex
        tamperedChars[lastIdx] = if (tamperedChars[lastIdx] == 'A') 'B' else 'A'
        val tamperedOutcome = SecurityManager.decryptCredentialOutcome(String(tamperedChars))
        assertEquals(CredentialDecryptOutcome.RequiresReauth, tamperedOutcome)

        // In production mode (allowTestJvmFallback = false) without AndroidKeyStore hardware,
        // encryptCredential must NEVER silently stamp ENC:v1: using hardcoded jvmFallbackKey
        SecurityManager.allowTestJvmFallback = false
        val prodNoKeystoreEncrypted = SecurityManager.encryptCredential("ProdSecret99")
        assertFalse(
            "Production mode must never masquerade jvmFallbackKey under ENC:v1:",
            prodNoKeystoreEncrypted.startsWith(SecurityManager.ENCRYPTED_PREFIX)
        )
        assertEquals(
            CredentialDecryptOutcome.Success("ProdSecret99"),
            SecurityManager.decryptCredentialOutcome(prodNoKeystoreEncrypted)
        )
    }

    @Test
    fun t021_kickoffChannelBadgeShowsHonestMetadataWithoutFakePingOrHeadProbe() {
        val label4k = buildHonestStreamQualityLabel("AR | beIN Sports 1 4K UHD")
        val labelFhd = buildHonestStreamQualityLabel("FR | Canal+ Foot FHD")
        val label1080 = buildHonestStreamQualityLabel("UK | Sky Sports Main Event 1080p")
        val labelHd = buildHonestStreamQualityLabel("EN | TNT Sports 2 HD")
        val labelHevc = buildHonestStreamQualityLabel("AR | beIN Sports 3 HEVC")
        val labelPlain = buildHonestStreamQualityLabel("beIN Sports News")

        assertEquals("4K UHD", label4k)
        assertEquals("FHD 1080p", labelFhd)
        assertEquals("FHD 1080p", label1080)
        assertEquals("HD", labelHd)
        assertEquals("HEVC", labelHevc)
        assertEquals("Live Stream", labelPlain)

        val allLabels = listOf(label4k, labelFhd, label1080, labelHd, labelHevc, labelPlain)
        allLabels.forEach { badge ->
            assertFalse("Badge must never contain fabricated millisecond latency: $badge", badge.contains("ms", ignoreCase = true))
            assertFalse("Badge must never contain fabricated Online status: $badge", badge.contains("Online", ignoreCase = true))
        }
    }
}
