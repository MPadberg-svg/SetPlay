package com.example

import com.example.data.sync.buildBrowserSyncLandingHtml
import com.example.ui.sync.SetPlayQrCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for PH-20 Phase 2 (T-072):
 * - Browser landing helper HTML for `GET /` on the SetPlay TV Sync LAN server
 * - Graceful null/blank `activeCode` handling and HTML escaping
 * - `SetPlayQrCodec.encodeToMatrix` / `decodeFromMatrix` round-trip regression check
 */
class TvSyncModalPh20Test {

    @Test
    fun buildBrowserSyncLandingHtml_rendersValidSetPlayLandingPageWithoutUnknownEndpoint() {
        val html = buildBrowserSyncLandingHtml(
            hostIp = "192.168.8.166",
            port = 8765,
            activeCode = "N7W-NJD"
        )

        assertTrue(html.contains("<!DOCTYPE html>"))
        assertTrue(html.contains("<title>SetPlay TV Sync</title>"))
        assertTrue(html.contains("SetPlay"))
        assertTrue(html.contains("192.168.8.166:8765"))
        assertTrue(html.contains("Open the <strong>SetPlay</strong> app on your phone"))
        assertTrue(html.contains("TV Sync"))
        assertFalse(html.contains("Unknown endpoint", ignoreCase = true))
        // Do not leak raw pairing secrets over unauthenticated HTTP
        assertFalse(html.contains("N7W-NJD"))
    }

    @Test
    fun buildBrowserSyncLandingHtml_handlesNullAndBlankActiveCodeGracefully() {
        val htmlNull = buildBrowserSyncLandingHtml("192.168.1.50", 8765, null)
        val htmlBlank = buildBrowserSyncLandingHtml("192.168.1.50", 8765, "   ")

        assertTrue(htmlNull.contains("<!DOCTYPE html>"))
        assertTrue(htmlNull.contains("192.168.1.50:8765"))
        assertTrue(htmlNull.contains("SetPlay TV"))
        assertFalse(htmlNull.contains("Unknown endpoint", ignoreCase = true))

        assertTrue(htmlBlank.contains("<!DOCTYPE html>"))
        assertTrue(htmlBlank.contains("192.168.1.50:8765"))
        assertFalse(htmlBlank.contains("Unknown endpoint", ignoreCase = true))
    }

    @Test
    fun buildBrowserSyncLandingHtml_escapesHtmlSpecialCharactersInHostIp() {
        val html = buildBrowserSyncLandingHtml("<script>alert(1)</script>", 8765, null)

        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;:8765"))
    }

    @Test
    fun setPlayQrCodec_encodeAndDecodeMatrixRoundTripsCleanly() {
        val ip = "192.168.8.166"
        val port = 8765
        val pin = "482913"

        val matrix = SetPlayQrCodec.encodeToMatrix(ip, port, pin)
        assertEquals(SetPlayQrCodec.GRID_SIZE, matrix.size)
        assertEquals(SetPlayQrCodec.GRID_SIZE, matrix[0].size)

        val decoded = SetPlayQrCodec.decodeFromMatrix(matrix)
        assertNotNull(decoded)
        assertEquals(ip, decoded!!.first)
        assertEquals(port, decoded.second)
        assertEquals(pin, decoded.third)
    }
}
