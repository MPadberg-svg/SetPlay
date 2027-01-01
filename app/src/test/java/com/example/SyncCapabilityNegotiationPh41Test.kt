package com.example

import com.example.data.model.SyncDeltaRecordEntity
import com.example.data.sync.SyncAccessMode
import com.example.data.sync.SyncCapabilityRegistry
import com.example.data.sync.SyncCoordinator
import com.example.data.sync.SyncDomainHandler
import com.example.data.sync.SyncDomainId
import com.example.data.sync.SyncHelloFrame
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
 * Unit & source-contract tests for PH-41 (Sync v3 Phase B — Capability Negotiation & Pluggable Domain Registry).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncCapabilityNegotiationPh41Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun syncHelloFrame_roundTripsJsonCleanly() {
        val hello = SyncHelloFrame(
            protocolVersion = 3,
            minSupportedProtocol = 2,
            appVersionCode = 48,
            deviceId = "phone-uuid-1",
            deviceName = "Pixel 9",
            edition = "PHONE",
            installId = "install-abc-123",
            isFreshInstall = true,
            capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("PHONE"),
            supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition("PHONE")
        )
        val json = hello.toJson()
        assertEquals(SyncHelloFrame.FRAME_KIND_HELLO, json.getString("kind"))

        val parsed = SyncHelloFrame.fromJson(json)
        assertNotNull(parsed)
        assertEquals(3, parsed!!.protocolVersion)
        assertEquals("PHONE", parsed.edition)
        assertEquals("install-abc-123", parsed.installId)
        assertTrue(parsed.isFreshInstall)
        assertEquals(SyncAccessMode.READ_WRITE, parsed.capabilities[SyncDomainId.KICKOFF_TEAMS])
        assertEquals(8, parsed.supportedMatchDays.size)
        assertTrue("YESTERDAY" in parsed.supportedMatchDays)
    }

    @Test
    fun negotiatePhoneAndTv_enforcesReadOnlyKickoffTeamsOnTvAndForwardSevenDays() {
        val phoneHello = SyncHelloFrame(
            deviceId = "phone-1",
            deviceName = "Pixel",
            edition = "PHONE",
            installId = "inst-phone",
            capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("PHONE"),
            supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition("PHONE")
        )
        val tvHello = SyncHelloFrame(
            deviceId = "tv-1",
            deviceName = "Living Room TV",
            edition = "TV",
            installId = "inst-tv",
            capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("TV"),
            supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition("TV")
        )

        val phoneSession = SyncCapabilityRegistry.negotiate(local = phoneHello, remote = tvHello)
        assertEquals(3, phoneSession.protocolVersion)
        assertTrue(phoneSession.canSendRecord("TEAM", "team:real_madrid"))
        assertFalse(phoneSession.canApplyIncomingRecord("TEAM", "team:real_madrid"))
        assertTrue(phoneSession.isPeerMatchDaySupported("TODAY"))
        assertTrue(phoneSession.isPeerMatchDaySupported("DAY_PLUS_6"))
        assertFalse(phoneSession.isPeerMatchDaySupported("YESTERDAY"))

        val tvSession = SyncCapabilityRegistry.negotiate(local = tvHello, remote = phoneHello)
        assertEquals(3, tvSession.protocolVersion)
        assertTrue(tvSession.canApplyIncomingRecord("TEAM", "team:real_madrid"))
        assertFalse(tvSession.canSendRecord("TEAM", "team:real_madrid"))
    }

    @Test
    fun syncCoordinator_ignoresUnknownAndUnsupportedDomainsSafelyAndDefersFreshInstallPush() = runBlocking {
        val appliedKeys = mutableListOf<String>()
        val favHandler = object : SyncDomainHandler {
            override val domainId: String = SyncDomainId.LIBRARY_FAVORITES
            override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
            override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                appliedKeys.add(record.recordKey)
            }
        }
        val coordinator = SyncCoordinator(listOf(favHandler))

        val phoneSession = SyncCapabilityRegistry.negotiate(
            local = SyncHelloFrame(
                deviceId = "phone-1", deviceName = "Phone", edition = "PHONE", installId = "i1",
                capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("PHONE")
            ),
            remote = SyncHelloFrame(
                deviceId = "tv-1", deviceName = "TV", edition = "TV", installId = "i2",
                capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("TV")
            )
        )

        val incoming = listOf(
            SyncDeltaRecordEntity("fav:live:10", "FAVORITE", """{"streamId":10}""", false, 100L, 0, "tv-1", 1L),
            SyncDeltaRecordEntity("future:x:1", "future.feature_x", """{"v":1}""", false, 101L, 0, "tv-1", 2L),
            SyncDeltaRecordEntity("team:arsenal", "TEAM", """{"teamId":"arsenal"}""", true, 102L, 0, "tv-1", 3L),
            SyncDeltaRecordEntity("device_active_playlist_id", "PREFERENCE", """{"v":9}""", false, 103L, 0, "tv-1", 4L)
        )
        val summary = coordinator.applyIncomingRecords(incoming, phoneSession)
        assertEquals(1, summary.appliedCount)
        assertEquals(2, summary.ignoredUnsupportedCount)
        assertEquals(1, summary.ignoredDeniedCount)
        assertEquals(listOf("fav:live:10"), appliedKeys)

        assertTrue(coordinator.shouldDeferOutgoingPushForFreshInstall(localIsFreshInstall = true, localMaxRevision = 0L))
        assertFalse(coordinator.shouldDeferOutgoingPushForFreshInstall(localIsFreshInstall = true, localMaxRevision = 5L))
        assertFalse(coordinator.shouldDeferOutgoingPushForFreshInstall(localIsFreshInstall = false, localMaxRevision = 0L))
    }

    @Test
    fun sourceContracts_wireHelloAndCoordinatorAndKeepGradleVersion48() {
        val syncMgr = resolveProjectFile("app/src/main/java/com/example/data/sync/TvSyncManager.kt").readText()
        assertTrue(syncMgr.contains("SyncHelloFrame.FRAME_KIND_HELLO"))
        assertTrue(syncMgr.contains("fun getLocalInstallId()"))
        assertTrue(syncMgr.contains("fun isMatchDayAllowedByPeer("))

        val mainVm = resolveProjectFile("app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        assertTrue(mainVm.contains("tvSyncManager.localHelloProvider"))
        assertTrue(mainVm.contains("syncCoordinator.applyIncomingRecords("))
        assertTrue(mainVm.contains("syncCoordinator.filterOutgoingEntries("))
        assertTrue(mainVm.contains("syncCoordinator.shouldDeferOutgoingPushForFreshInstall("))

        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
