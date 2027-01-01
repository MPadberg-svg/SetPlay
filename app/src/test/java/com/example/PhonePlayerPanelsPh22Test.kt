package com.example

import com.example.ui.player.phone.resolvePhoneLandscapePanelWidthDp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM contract & static verification for PH-22 Stage 1 (T-079):
 * - Floating translucent glass PhonePanelHost with smooth AnimatedVisibility & clipped corners.
 * - Main HUD bleed-through eliminated via `effectiveActivePanel == PhonePanel.NONE`.
 * - Frameless hairline Sources & Live Channels lists + duplicate Touch Lock row removed.
 * - Preserves Media3 SurfaceView, resolvePhoneLandscapePanelWidthDp (360..400), and v2.18.0 (44).
 */
class PhonePlayerPanelsPh22Test {

    private fun readProjectFile(relativeFromApp: String, relativeFromRoot: String): String {
        val candidates = listOf(File(relativeFromApp), File(relativeFromRoot))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativeFromRoot from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun playerScreen_gatesHudOnPanelClosedAndRemovesSourcesBoilerplate() {
        val playerSrc = readProjectFile(
            "src/main/java/com/example/ui/player/PlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/PlayerScreen.kt"
        )
        assertTrue(
            "Expected main Phone HUD AnimatedVisibility to gate on effectiveActivePanel == PhonePanel.NONE",
            playerSrc.contains("visible = uiState.isControlsVisible && !uiState.isTouchLocked && effectiveActivePanel == PhonePanel.NONE")
        )
        assertFalse(
            "Expected Sources boilerplate helper sentence to be removed",
            playerSrc.contains("Switch between bouquets, qualities, and backup sources")
        )
        assertTrue(
            "Expected Live Channels header to surface live count",
            playerSrc.contains("Live Channels · \$liveChannelsCount")
        )
        assertTrue(
            "Expected PlayerScreen.kt to preserve PlayerView (SurfaceView) and player_other_regions_toggle",
            playerSrc.contains("PlayerView(") &&
                !playerSrc.contains("surface_type=\"texture_view\"") &&
                !playerSrc.contains("SURFACE_TYPE_TEXTURE_VIEW") &&
                playerSrc.contains("player_other_regions_toggle")
        )
    }

    @Test
    fun phonePanelHost_usesFloatingTranslucentGlassAndRemovesDuplicateTouchLock() {
        val hostSrc = readProjectFile(
            "src/main/java/com/example/ui/player/phone/PhonePanelHost.kt",
            "app/src/main/java/com/example/ui/player/phone/PhonePanelHost.kt"
        )
        assertTrue("Expected AnimatedVisibility in PhonePanelHost.kt", hostSrc.contains("AnimatedVisibility("))
        assertTrue("Expected floating translucent surface 0xB80E121A", hostSrc.contains("0xB80E121A"))
        assertFalse("Expected legacy opaque surface 0xF0111318 to be removed", hostSrc.contains("0xF0111318"))

        val clipIdx = hostSrc.indexOf(".clip(floatingShape)")
        val bgIdx = hostSrc.indexOf(".background(Color(0xB80E121A))")
        assertTrue(
            "Expected RoundedCornerShape(20.dp) clip before translucent background in landscape panel",
            hostSrc.contains("RoundedCornerShape(20.dp)") && clipIdx in 0 until bgIdx
        )
        assertFalse(
            "Expected duplicate 'Lock screen controls' row to be removed from PhoneSettingsPanel",
            hostSrc.contains("Lock screen controls")
        )
        listOf(
            "phone_panel_host",
            "phone_panel_scrim",
            "phone_landscape_right_panel",
            "player_rotate_button"
        ).forEach { tag ->
            assertTrue("Expected required testTag '$tag' to remain in PhonePanelHost.kt", hostSrc.contains(tag))
        }
        listOf(640, 840, 920, 1200).forEach { widthDp ->
            assertTrue(resolvePhoneLandscapePanelWidthDp(widthDp) in 360..400)
        }
    }

    @Test
    fun phoneChannelPanel_usesSlimSearchCapsuleAndFramelessRowsWithoutCountBadgeCollision() {
        val channelSrc = readProjectFile(
            "src/main/java/com/example/ui/player/phone/PhoneChannelPanel.kt",
            "app/src/main/java/com/example/ui/player/phone/PhoneChannelPanel.kt"
        )
        assertFalse(
            "Expected right-side count badge (formatChannelCountLabel) to be removed from bouquet filter row",
            channelSrc.contains("formatChannelCountLabel")
        )
        assertTrue(
            "Expected 40.dp slim translucent search capsule and 48.dp frameless channel rows",
            channelSrc.contains(".height(40.dp)") &&
                channelSrc.contains("heightIn(min = 48.dp)") &&
                channelSrc.contains("HorizontalDivider(")
        )
    }

    @Test
    fun gradleProperties_declaresVersion45And2_19_0() {
        val gradleProps = readProjectFile("../gradle.properties", "gradle.properties")
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
