package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.source.IptvSourceType
import com.example.ui.playlists.ExpirationUrgency
import com.example.ui.playlists.formatExpirationDate
import com.example.ui.playlists.formatExpirationDisplay
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-35 verification for Xtream expiration persistence/formatting, provider account info stream
 * lookup, IPTV Sources title unification, and PhonePanelHost scrim contrast.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XtreamExpirationAndInfoChannelPh35Test {

    private lateinit var db: StreamVaultDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun formatExpirationDisplay_classifiesUrgencyAndPreservesLegacyHelper() {
        val nowMs = 1_750_000_000_000L
        val daySec = 86_400L
        val nowSec = nowMs / 1000L

        assertEquals("Unlimited", formatExpirationDate(""))

        val blank = formatExpirationDisplay("", nowMs)
        assertEquals("Not provided", blank.label)
        assertEquals(ExpirationUrgency.UNKNOWN, blank.urgency)

        val nullStr = formatExpirationDisplay("null", nowMs)
        assertEquals("Not provided", nullStr.label)
        assertEquals(ExpirationUrgency.UNKNOWN, nullStr.urgency)

        val normal = formatExpirationDisplay((nowSec + 30L * daySec).toString(), nowMs)
        assertEquals(ExpirationUrgency.NORMAL, normal.urgency)
        assertTrue(normal.label.contains("(30d left)"))

        val warning = formatExpirationDisplay((nowSec + 10L * daySec).toString(), nowMs)
        assertEquals(ExpirationUrgency.WARNING, warning.urgency)
        assertTrue(warning.label.contains("(10d left)"))

        val critical = formatExpirationDisplay((nowSec + 2L * daySec).toString(), nowMs)
        assertEquals(ExpirationUrgency.CRITICAL, critical.urgency)
        assertTrue(critical.label.contains("(2d left)"))

        val expired = formatExpirationDisplay((nowSec - 5L * daySec).toString(), nowMs)
        assertEquals(ExpirationUrgency.CRITICAL, expired.urgency)
        assertTrue(expired.label.startsWith("Expired ("))
    }

    @Test
    fun dao_updateXtreamAccountMetaAndFindProviderAccountInfoStream() = runBlocking {
        val id = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Primary Xtream", serverUrl = "https://xtream.example.invalid",
                username = "demo", password = "secret", sourceType = IptvSourceType.XTREAM.wireValue,
                channelCount = 1234, isActive = true
            )
        )
        db.playlistDao().updateXtreamAccountMeta(id = id, status = "Active", expDate = "1800000000", maxConnections = "3")
        val updated = db.playlistDao().getPlaylistById(id)!!
        assertEquals("Primary Xtream", updated.name)
        assertEquals(1234, updated.channelCount)
        assertEquals("Active", updated.status)
        assertEquals("1800000000", updated.expDate)
        assertEquals("3", updated.maxConnections)

        db.streamDao().insertStreamsBatch(listOf(
            StreamEntity(playlistId = id, streamId = 101L, categoryId = "1", name = "beIN Sports 1 HD", streamType = "live"),
            StreamEntity(playlistId = id, streamId = 102L, categoryId = "1", name = "Sky Sports Main Event", streamType = "live")
        ))
        assertNull(db.streamDao().findProviderAccountInfoStream(id))

        db.streamDao().insertStreamsBatch(listOf(
            StreamEntity(playlistId = id, streamId = 103L, categoryId = "1", name = "Account Information", streamType = "live")
        ))
        val matched = db.streamDao().findProviderAccountInfoStream(id)
        assertNotNull(matched)
        assertEquals("Account Information", matched?.name)

        db.streamDao().clearStreamsForPlaylist(id)
        db.streamDao().insertStreamsBatch(listOf(
            StreamEntity(playlistId = id, streamId = 104L, categoryId = "1", name = "Accout Information", streamType = "live")
        ))
        val matchedTypo = db.streamDao().findProviderAccountInfoStream(id)
        assertNotNull(matchedTypo)
        assertEquals("Accout Information", matchedTypo?.name)
    }

    @Test
    fun ph35Contracts_uiTitlesScrimAndVersionUnchanged() {
        val mainActivitySrc = resolveProjectFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainActivitySrc.contains("AppScreen.PLAYLISTS -> \"IPTV Sources\""))

        val playlistsSrc = resolveProjectFile("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt").readText()
        assertTrue(playlistsSrc.contains("active_account_info_stream_btn"))

        val panelHostSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/phone/PhonePanelHost.kt").readText()
        assertTrue(panelHostSrc.contains("Color(0xB80E121A)"))
        assertTrue(panelHostSrc.contains("Color.Black.copy(alpha = 0.58f)"))

        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
