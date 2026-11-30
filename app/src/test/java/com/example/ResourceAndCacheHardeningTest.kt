package com.example

import android.content.ComponentCallbacks2
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.remote.WyzieSubtitleService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ResourceAndCacheHardeningTest {

    private lateinit var app: SetPlayApplication
    private lateinit var subtitleService: WyzieSubtitleService

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WyzieSubtitleService.clearInMemoryCaches()
        WyzieSubtitleService.allowedLocalCacheDir = app.cacheDir
        subtitleService = WyzieSubtitleService()
    }

    @After
    fun tearDown() {
        WyzieSubtitleService.clearInMemoryCaches()
        WyzieSubtitleService.allowedLocalCacheDir = app.cacheDir
    }

    @Test
    fun t024_boundedZipInflateRejectsPayloadsExceeding5MbCapAndAcceptsValidText() {
        // 1. Valid subtitle payload under 5 MB inflates and extracts cleanly
        val validSrt = """
            1
            00:00:01,000 --> 00:00:04,000
            SetPlay Bounded ZIP Test
        """.trimIndent()

        val validZipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("movie.en.srt"))
                zos.write(validSrt.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val extracted = subtitleService.extractSubtitleTextFromBytes(validZipBytes)
        assertTrue("Valid zipped SRT should extract cleanly", extracted.contains("SetPlay Bounded ZIP Test"))

        // 2. Direct inflateBoundedBytes accepts exact boundary and rejects > 5 MB
        val exactLimitPayload = ByteArray(1024) { 'A'.code.toByte() }
        val exactInflated = WyzieSubtitleService.inflateBoundedBytes(
            ByteArrayInputStream(exactLimitPayload),
            maxBytes = 1024
        )
        assertEquals(1024, exactInflated.size)

        // 3. Highly compressible ZIP bomb (> 5 MB inflated from tiny compressed payload) is rejected
        val oversizedBytes = ByteArray(WyzieSubtitleService.MAX_SUBTITLE_INFLATE_BYTES + 16_384) {
            'A'.code.toByte()
        }
        val zipBombBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("bomb.srt"))
                zos.write(oversizedBytes)
                zos.closeEntry()
            }
            baos.toByteArray()
        }
        assertTrue(
            "Compressed ZIP bomb should be tiny compared to 5 MB cap",
            zipBombBytes.size < 100_000
        )

        try {
            subtitleService.extractSubtitleTextFromBytes(zipBombBytes)
            fail("Expected IOException when inflating ZIP entry exceeding 5 MB cap")
        } catch (expected: IOException) {
            assertTrue(
                "Exception message should mention max size cap",
                expected.message?.contains("maximum", ignoreCase = true) == true
            )
        }
    }

    @Test
    fun t024_subtitleLruCacheEvictsOldestEntriesAbove64LimitAndClearsOnTrim() {
        WyzieSubtitleService.clearInMemoryCaches()
        assertEquals(0, WyzieSubtitleService.subtitleTextCache.size)

        // Insert 70 entries into the 64-entry LRU cache
        for (i in 1..70) {
            WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_$i.srt"] = "cue-$i"
        }

        assertEquals(
            "Subtitle LRU cache must be capped at 64 entries",
            WyzieSubtitleService.MAX_SUBTITLE_CACHE_ENTRIES,
            WyzieSubtitleService.subtitleTextCache.size
        )

        // Oldest 6 entries (1..6) must have been evicted; entries 7..70 must remain
        for (i in 1..6) {
            assertNull("Oldest entry #$i should be evicted", WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_$i.srt"])
        }
        for (i in 7..70) {
            assertNotNull("Recent entry #$i should remain cached", WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_$i.srt"])
        }

        // Access entry #7 to promote it as most-recently-used, then add one new entry -> #8 should be evicted instead of #7
        assertEquals("cue-7", WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_7.srt"])
        WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_71.srt"] = "cue-71"
        assertNotNull("Recently accessed entry #7 should remain in LRU cache", WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_7.srt"])
        assertNull("Least-recently-used entry #8 should be evicted", WyzieSubtitleService.subtitleTextCache["https://subs.test/sub_8.srt"])

        // Verify SetPlayApplication.onTrimMemory clears caches at TRIM_MEMORY_RUNNING_LOW or higher
        WyzieSubtitleService.resolvedMediaIdCache["movie:inception"] = Pair("tt1375666", "27205")
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals("subtitleTextCache must clear on TRIM_MEMORY_RUNNING_LOW", 0, WyzieSubtitleService.subtitleTextCache.size)
        assertEquals("resolvedMediaIdCache must clear on TRIM_MEMORY_RUNNING_LOW", 0, WyzieSubtitleService.resolvedMediaIdCache.size)
    }

    @Test
    fun t024_localSubtitleFileCheckRejectsPathsOutsideAllowedCacheDir() = runBlocking {
        val sandboxDir = File(app.cacheDir, "sub_sandbox_test").apply { mkdirs() }
        val siblingEvilDir = File(app.cacheDir, "sub_sandbox_test_evil").apply { mkdirs() }
        val insideFile = File(sandboxDir, "allowed.srt").apply {
            writeText("1\n00:00:01,000 --> 00:00:03,000\nInside Sandbox\n")
        }
        val siblingFile = File(siblingEvilDir, "prefix_bypass.srt").apply {
            writeText("1\n00:00:01,000 --> 00:00:03,000\nSibling Dir\n")
        }
        val traversalFile = File(sandboxDir, "../sub_sandbox_test_evil/prefix_bypass.srt")
        val etcPasswd = File("/etc/passwd")

        try {
            assertTrue(
                "File inside allowedCacheDir must be permitted",
                WyzieSubtitleService.isAllowedLocalSubtitleFile(insideFile, sandboxDir)
            )
            assertFalse(
                "Prefix-collision sibling directory must be rejected",
                WyzieSubtitleService.isAllowedLocalSubtitleFile(siblingFile, sandboxDir)
            )
            assertFalse(
                "Parent directory traversal (..) outside cacheDir must be rejected",
                WyzieSubtitleService.isAllowedLocalSubtitleFile(traversalFile, sandboxDir)
            )
            assertFalse(
                "Arbitrary system path /etc/passwd must be rejected",
                WyzieSubtitleService.isAllowedLocalSubtitleFile(etcPasswd, sandboxDir)
            )

            // Verify end-to-end enforcement in downloadSubtitleToCache()
            val blockedOption = WyzieSubtitleOption(
                id = "blocked_local",
                url = "file://${siblingFile.absolutePath}",
                languageCode = "en",
                languageDisplay = "English",
                flagEmoji = "🇬🇧",
                mediaName = "Test",
                format = "srt",
                source = "Local",
                encoding = "UTF-8",
                isHearingImpaired = false
            )
            val blockedResult = subtitleService.downloadSubtitleToCache(blockedOption, allowedCacheDir = sandboxDir)
            assertTrue("Blocked file:// outside sandbox must fail", blockedResult.isFailure)
            assertTrue(
                "Failure should be a SecurityException",
                blockedResult.exceptionOrNull() is SecurityException
            )

            val allowedOption = blockedOption.copy(
                id = "allowed_local",
                url = "file://${insideFile.absolutePath}"
            )
            val allowedResult = subtitleService.downloadSubtitleToCache(allowedOption, allowedCacheDir = sandboxDir)
            assertTrue("Allowed file:// inside sandbox must succeed", allowedResult.isSuccess)
            assertTrue(allowedResult.getOrThrow().contains("Inside Sandbox"))
        } finally {
            insideFile.delete()
            siblingFile.delete()
            sandboxDir.deleteRecursively()
            siblingEvilDir.deleteRecursively()
        }
    }
}
