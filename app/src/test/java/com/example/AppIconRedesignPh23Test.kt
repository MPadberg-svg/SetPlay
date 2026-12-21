package com.example

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-23 SetPlay "Sliced Solid Play Core" Adaptive Icon & Android TV Leanback Banner verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppIconRedesignPh23Test {

    private fun resolveResFile(relPath: String): File {
        val candidates = listOf(
            File("app/src/main/res/$relPath"),
            File("src/main/res/$relPath"),
            File("../app/src/main/res/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate res file: $relPath")
    }

    @Test
    fun adaptiveIconLayersAndTvBanner_inflateWithExpectedIntrinsicDimensions() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val background = ContextCompat.getDrawable(context, R.drawable.ic_launcher_background)
        val foreground = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
        val monochrome = ContextCompat.getDrawable(context, R.drawable.ic_launcher_monochrome)
        val tvBanner = ContextCompat.getDrawable(context, R.drawable.tv_banner)

        assertNotNull("ic_launcher_background must inflate cleanly", background)
        assertNotNull("ic_launcher_foreground must inflate cleanly", foreground)
        assertNotNull("ic_launcher_monochrome must inflate cleanly", monochrome)
        assertNotNull("tv_banner must inflate cleanly", tvBanner)

        assertEquals(108, background?.intrinsicWidth)
        assertEquals(108, background?.intrinsicHeight)
        assertEquals(108, foreground?.intrinsicWidth)
        assertEquals(108, foreground?.intrinsicHeight)
        assertEquals(108, monochrome?.intrinsicWidth)
        assertEquals(108, monochrome?.intrinsicHeight)
        assertEquals(320, tvBanner?.intrinsicWidth)
        assertEquals(180, tvBanner?.intrinsicHeight)
    }

    @Test
    fun vectorXmlResources_useErgonomicPaletteAndMonochromeAdaptiveWiring() {
        val bgXml = resolveResFile("drawable/ic_launcher_background.xml").readText()
        val fgXml = resolveResFile("drawable/ic_launcher_foreground.xml").readText()
        val monoXml = resolveResFile("drawable/ic_launcher_monochrome.xml").readText()
        val bannerXml = resolveResFile("drawable/tv_banner.xml").readText()
        val launcherXml = resolveResFile("mipmap-anydpi-v26/ic_launcher.xml").readText()
        val launcherRoundXml = resolveResFile("mipmap-anydpi-v26/ic_launcher_round.xml").readText()

        assertTrue("ic_launcher_background must use #17191F", bgXml.contains("#17191F"))
        assertTrue("ic_launcher_monochrome must use #FFFFFF", monoXml.contains("#FFFFFF"))

        listOf("ic_launcher_foreground.xml" to fgXml, "tv_banner.xml" to bannerXml).forEach { (name, xml) ->
            assertTrue("$name must use Warm Champagne #EEE9D6", xml.contains("#EEE9D6"))
            assertTrue("$name must use Calm Terracotta #D8632D", xml.contains("#D8632D"))
            assertFalse("$name must not contain legacy cyan #00E5FF", xml.contains("#00E5FF"))
            assertFalse("$name must not contain legacy gold #F5B041", xml.contains("#F5B041"))
        }

        assertTrue(
            "mipmap-anydpi-v26/ic_launcher.xml must reference @drawable/ic_launcher_monochrome",
            launcherXml.contains("@drawable/ic_launcher_monochrome")
        )
        assertTrue(
            "mipmap-anydpi-v26/ic_launcher_round.xml must reference @drawable/ic_launcher_monochrome",
            launcherRoundXml.contains("@drawable/ic_launcher_monochrome")
        )
    }
}
