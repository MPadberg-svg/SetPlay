package com.example.data.remote

import android.content.Intent
import android.net.Uri
import com.squareup.moshi.JsonReader
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

/**
 * Parsed metadata for a published SetPlay GitHub Release matched to the running edition.
 */
data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val publishedAt: String
)

/**
 * UI-observable state machine for in-app GitHub Release update checks.
 */
sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : AppUpdateState()
    data class UpdateAvailable(val release: AppReleaseInfo, val isDismissed: Boolean = false) : AppUpdateState()
    data class Error(val message: String) : AppUpdateState()
}

/**
 * Lightweight, edition-aware GitHub Releases update checker for SetPlay Phone & Android TV.
 *
 * Uses Moshi's streaming [JsonReader] so parsing and SemVer comparisons stay 100% pure-JVM
 * testable, and opens the official GitHub Release page via zero-permission `Intent.ACTION_VIEW`
 * to maintain Google Play Creator Program compliance (no `REQUEST_INSTALL_PACKAGES`).
 */
object GitHubUpdateChecker {

    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/MPadberg-svg/SetPlay/releases/latest"
    const val RELEASES_FALLBACK_WEB_URL =
        "https://github.com/MPadberg-svg/SetPlay/releases/latest"
    const val PHONE_APK_NAME = "SetPlay-Phone.apk"
    const val TV_APK_NAME = "SetPlay-TV.apk"
    const val CHECK_THROTTLE_MS = 24L * 60L * 60L * 1_000L

    private val LEADING_VERSION_PREFIX_REGEX =
        Regex("^(?:and\\s+)?v+", RegexOption.IGNORE_CASE)

    /**
     * Strips leading `v`/`V`/`AND v` prefixes and pre-release/build suffixes cleanly.
     * Example: `"AND v2.20.1-rc1"` -> `"2.20.1"`.
     */
    fun normalizeSemVer(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val withoutPrefix = LEADING_VERSION_PREFIX_REGEX.replaceFirst(trimmed, "").trim()
        val core = withoutPrefix
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        return core
    }

    /**
     * Compares numeric `major.minor.patch` tuples cleanly (`2.21.0 > 2.20.9`, `2.10.0 > 2.9.9`).
     */
    fun compareSemVer(left: String, right: String): Int {
        val leftParts = parseVersionParts(left)
        val rightParts = parseVersionParts(right)
        val count = maxOf(leftParts.size, rightParts.size, 3)
        for (i in 0 until count) {
            val l = leftParts.getOrElse(i) { 0 }
            val r = rightParts.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    fun isNewerVersion(candidate: String, current: String): Boolean =
        compareSemVer(candidate, current) > 0

    fun expectedApkNameForEdition(isTv: Boolean): String =
        if (isTv) TV_APK_NAME else PHONE_APK_NAME

    /**
     * Parses GitHub's `/releases/latest` JSON payload, rejecting drafts and prereleases and
     * matching the exact edition APK asset (`SetPlay-TV.apk` vs. `SetPlay-Phone.apk`).
     */
    fun parseLatestReleaseJson(jsonText: String, isTv: Boolean): AppReleaseInfo? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val buffer = Buffer().writeUtf8(jsonText)
            val reader = JsonReader.of(buffer)
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) return null

            var tagName = ""
            var body = ""
            var htmlUrl = ""
            var draft = false
            var prerelease = false
            var publishedAt = ""

            val expectedApk = expectedApkNameForEdition(isTv)
            var matchedApkUrl = ""
            var matchedApkName = expectedApk
            var matchedApkSize = 0L

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "tag_name" -> tagName = readNullableString(reader)
                    "body" -> body = readNullableString(reader)
                    "html_url" -> htmlUrl = readNullableString(reader)
                    "draft" -> draft = readNullableBoolean(reader)
                    "prerelease" -> prerelease = readNullableBoolean(reader)
                    "published_at" -> publishedAt = readNullableString(reader)
                    "assets" -> {
                        if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                    var assetName = ""
                                    var assetUrl = ""
                                    var assetSize = 0L
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "name" -> assetName = readNullableString(reader)
                                            "browser_download_url" -> assetUrl = readNullableString(reader)
                                            "size" -> assetSize = readNullableLong(reader)
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                    if (assetName.equals(expectedApk, ignoreCase = true) && assetUrl.isNotBlank()) {
                                        matchedApkName = assetName
                                        matchedApkUrl = assetUrl
                                        matchedApkSize = assetSize.coerceAtLeast(0L)
                                    }
                                } else {
                                    reader.skipValue()
                                }
                            }
                            reader.endArray()
                        } else {
                            reader.skipValue()
                        }
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (draft || prerelease) return null
            val normalizedVersion = normalizeSemVer(tagName)
            if (normalizedVersion.isEmpty()) return null

            AppReleaseInfo(
                versionName = normalizedVersion,
                tagName = tagName.trim(),
                releaseNotes = body.trim(),
                htmlUrl = htmlUrl.trim().ifEmpty { RELEASES_FALLBACK_WEB_URL },
                apkDownloadUrl = matchedApkUrl.trim(),
                apkFileName = matchedApkName,
                apkSizeBytes = matchedApkSize,
                publishedAt = publishedAt.trim()
            )
        }.getOrNull()
    }

    /**
     * Fetches the latest published GitHub release metadata on [Dispatchers.IO].
     */
    suspend fun fetchLatestRelease(
        client: OkHttpClient,
        isTv: Boolean,
        url: String = LATEST_RELEASE_API_URL
    ): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "SetPlay-Android")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("GitHub release check failed (HTTP ${response.code})")
                }
                val rawBody = response.body?.string().orEmpty()
                parseLatestReleaseJson(rawBody, isTv)
                    ?: throw IOException("No published SetPlay release found")
            }
        }
    }

    /**
     * Builds a zero-permission browser intent to open the official GitHub Release page so the user
     * can review release notes and obtain the edition-appropriate build outside the app.
     */
    fun buildOpenReleasePageIntent(release: AppReleaseInfo?): Intent {
        val targetUrl = release?.htmlUrl
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            ?: RELEASES_FALLBACK_WEB_URL
        return Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val normalized = normalizeSemVer(raw)
        if (normalized.isEmpty()) return listOf(0, 0, 0)
        return normalized.split('.').map { segment ->
            val digits = segment.trim().takeWhile { it.isDigit() }
            digits.toIntOrNull() ?: 0
        }
    }

    private fun readNullableString(reader: JsonReader): String {
        return if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<Unit>()
            ""
        } else {
            reader.nextString()
        }
    }

    private fun readNullableBoolean(reader: JsonReader): Boolean {
        return if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<Unit>()
            false
        } else {
            reader.nextBoolean()
        }
    }

    private fun readNullableLong(reader: JsonReader): Long {
        return if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<Unit>()
            0L
        } else {
            reader.nextLong()
        }
    }
}
