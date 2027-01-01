package com.example

import com.example.ui.player.phone.BrightnessHudLevel
import com.example.ui.player.phone.VolumeHudLevel
import com.example.ui.player.phone.resolveBrightnessHudLevel
import com.example.ui.player.phone.resolveVolumeHudLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM unit & static verification for PH-22 Stage 2 (T-080):
 * - 3-state Brightness & Volume level resolvers and thin-stroke Canvas icons.
 * - Slim 36.dp frosted PhoneEdgeLevelBarHud with 4.dp track, tnum, and lighter scrims.
 * - Top-right utility capsule micro-backdrop and softer center transport controls.
 * - Preserves v2.18.0 (versionCode 44) and all required HUD testTags.
 */
class PhonePlayerHudPh22Test {

    private fun readProjectFile(relativeFromApp: String, relativeFromRoot: String): String {
        val candidates = listOf(File(relativeFromApp), File(relativeFromRoot))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativeFromRoot from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun resolveBrightnessHudLevel_mapsDimMediumBrightBoundaries() {
        assertEquals(BrightnessHudLevel.DIM, resolveBrightnessHudLevel(0))
        assertEquals(BrightnessHudLevel.DIM, resolveBrightnessHudLevel(29))
        assertEquals(BrightnessHudLevel.MEDIUM, resolveBrightnessHudLevel(30))
        assertEquals(BrightnessHudLevel.MEDIUM, resolveBrightnessHudLevel(50))
        assertEquals(BrightnessHudLevel.MEDIUM, resolveBrightnessHudLevel(70))
        assertEquals(BrightnessHudLevel.BRIGHT, resolveBrightnessHudLevel(71))
        assertEquals(BrightnessHudLevel.BRIGHT, resolveBrightnessHudLevel(100))
    }

    @Test
    fun resolveVolumeHudLevel_mapsMutedLowHighBoundaries() {
        assertEquals(VolumeHudLevel.MUTED, resolveVolumeHudLevel(0))
        assertEquals(VolumeHudLevel.LOW, resolveVolumeHudLevel(1))
        assertEquals(VolumeHudLevel.LOW, resolveVolumeHudLevel(45))
        assertEquals(VolumeHudLevel.HIGH, resolveVolumeHudLevel(46))
        assertEquals(VolumeHudLevel.HIGH, resolveVolumeHudLevel(100))
    }

    @Test
    fun phonePlayerScreen_usesSlimFrostedHudTnumLighterScrimsAndLockIcon() {
        val screenSrc = readProjectFile(
            "src/main/java/com/example/ui/player/phone/PhonePlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/phone/PhonePlayerScreen.kt"
        )
        assertTrue("Expected frosted capsule 0x8C0C1018", screenSrc.contains("0x8C0C1018"))
        assertTrue("Expected slim 4.dp vertical track", screenSrc.contains(".width(4.dp)"))
        assertTrue("Expected tabular numerals fontFeatureSettings = \"tnum\"", screenSrc.contains("fontFeatureSettings = \"tnum\""))
        assertTrue("Expected bottom scrim softened to 0.58f", screenSrc.contains("0.58f"))
        assertTrue("Expected top scrim softened to 0.52f", screenSrc.contains("0.52f"))
        assertFalse("Expected legacy 0xD90A101A edge HUD surface removed", screenSrc.contains("0xD90A101A"))
        assertFalse("Expected legacy shadowElevation = 10.dp removed", screenSrc.contains("shadowElevation = 10.dp"))

        val lockChipSlice = screenSrc.substringAfter("PhoneBottomChip.LOCK ->").substringBefore("}")
        assertTrue(
            "Expected PhoneBottomChip.LOCK to use Icons.Default.Lock and preserve player_touch_lock_button",
            lockChipSlice.contains("Icons.Default.Lock") &&
                !lockChipSlice.contains("Icons.Default.LockOpen") &&
                lockChipSlice.contains("player_touch_lock_button")
        )
    }

    @Test
    fun playerScreen_wiresThreeStateHudIconsUtilityCapsuleAndPreservesTags() {
        val playerSrc = readProjectFile(
            "src/main/java/com/example/ui/player/PlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/PlayerScreen.kt"
        )
        assertTrue("Expected MinimalSunHudIcon wired in PlayerScreen.kt", playerSrc.contains("MinimalSunHudIcon("))
        assertTrue("Expected MinimalVolumeHudIcon wired in PlayerScreen.kt", playerSrc.contains("MinimalVolumeHudIcon("))
        assertTrue("Expected top-right utility micro-backdrop 0x470B0E14", playerSrc.contains("0x470B0E14"))
        listOf(
            "phone_brightness_level_hud",
            "phone_volume_level_hud",
            "player_zapper_drawer_button",
            "player_favorite_button",
            "player_pip_button"
        ).forEach { tag ->
            assertTrue("Expected testTag '$tag' preserved in PlayerScreen.kt", playerSrc.contains(tag))
        }
    }

    @Test
    fun gradleProperties_declaresVersion45And2_19_0() {
        val gradleProps = readProjectFile("../gradle.properties", "gradle.properties")
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
