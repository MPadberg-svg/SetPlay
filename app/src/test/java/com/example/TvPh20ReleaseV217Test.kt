package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM release verification for PH-20 Phase 6 (updated for AND v2.19.0 / versionCode 45):
 * - Confirms `gradle.properties` declares `SETPLAY_VERSION_CODE >= 49` and a valid semver `SETPLAY_VERSION_NAME`.
 * - Confirms `TvPlayerScreen.kt` wires `restoreFocusRequester` to all 5 `TvRightSideDrawer`
 *   instances and groups the bottom player action row with `.tvFocusRegion(...)`.
 * - Confirms `TvSyncCompanionSheet.kt` hosts TV Sync in `tv_sync_modal_host` without the
 *   temporary `testTag("tv_right_side_drawer")` pass-through wrapper.
 */
class TvPh20ReleaseV217Test {

    private fun readProjectFile(relativeFromApp: String, relativeFromRoot: String): String {
        val candidates = listOf(File(relativeFromApp), File(relativeFromRoot))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativeFromRoot from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun gradleProperties_declaresAndV2190ReleaseCut() {
        val gradleProps = readProjectFile("../gradle.properties", "gradle.properties")
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }

    @Test
    fun tvPlayerScreen_wiresDrawerRestoreFocusRequesterAndActionRowTvFocusRegion() {
        val playerSrc = readProjectFile(
            "src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt"
        )
        val restoreCount = Regex("""restoreFocusRequester\s*=\s*drawerRestoreFocusRequester""")
            .findAll(playerSrc)
            .count()

        assertTrue(
            "Expected restoreFocusRequester wired on all 5 TvRightSideDrawer calls (found $restoreCount)",
            restoreCount >= 5
        )
        assertTrue(
            "Expected .tvFocusRegion(...) on TV player action row",
            playerSrc.contains(".tvFocusRegion(") &&
                playerSrc.contains("testTag(\"tv_player_action_row\")")
        )
        assertTrue(
            "Expected executeThreeStepTvBack preserved in TvPlayerScreen.kt",
            playerSrc.contains("fun executeThreeStepTvBack()")
        )
    }

    @Test
    fun tvSyncCompanionSheet_usesTvSyncModalHostWithoutLegacyRightDrawerWrapper() {
        val syncSrc = readProjectFile(
            "src/main/java/com/example/ui/sync/TvSyncCompanionSheet.kt",
            "app/src/main/java/com/example/ui/sync/TvSyncCompanionSheet.kt"
        )

        assertTrue(
            "Expected TvSyncCompanionSheet to host TV Sync in TvModalHost(modalTestTag = \"tv_sync_modal_host\")",
            syncSrc.contains("TvModalHost(") &&
                syncSrc.contains("modalTestTag = \"tv_sync_modal_host\"")
        )
        assertFalse(
            "Expected temporary testTag(\"tv_right_side_drawer\") pass-through wrapper removed",
            syncSrc.contains("testTag(\"tv_right_side_drawer\")")
        )
    }
}
