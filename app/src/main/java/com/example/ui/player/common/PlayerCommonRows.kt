package com.example.ui.player.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StreamEntity
import com.example.ui.theme.AmberGold
import com.example.util.StreamMetadataParser
import java.util.Locale

private val TRAILING_DECORATIVE_SYMBOLS_REGEX = Regex(
    """[\s|┃¦✦●★◆♦▪►•❖✪☆▪▫✧❖♦♥♠♣]+$"""
)

private val SEASON_EPISODE_TOKEN_REGEX = Regex(
    """(?i)(?:\[\s*|\(\s*)?\bS0*\d{1,3}\s*[•\-_.\s]?\s*E0*\d{1,4}\b(?:\s*]|\s*\))?"""
)

private val VERBOSE_SEASON_EPISODE_TOKEN_REGEX = Regex(
    """(?i)\b(?:Season\s+0*\d{1,3}\s*[,•\-_.\s]*)?(?:Episode|Ep\.?)\s+0*\d{1,4}\b"""
)

private val STANDALONE_EPISODE_TOKEN_REGEX = Regex(
    """(?i)^\s*E0*\d{1,4}\b"""
)

private val EMOJI_OR_FLAG_REGEX = Regex(
    """[\uD83C-\uDBFF\uDC00-\uDFFF]+|[\u2600-\u27BF]+"""
)

private val HASH_NUMBER_REGEX = Regex(
    """\s*#\d+\b"""
)

private val MULTI_SEPARATOR_REGEX = Regex(
    """\s*(?:[-–—:|•┃¦]+\s*){2,}"""
)

/**
 * Cleans a raw live channel display name via [StreamMetadataParser.cleanDisplayTitle] and strips
 * any trailing decorative Unicode symbols/pipes (such as `|♦♦♦`, `┃✦`, `◆`, `★`, `●`),
 * falling back to `rawName.trim()` if blank.
 */
fun cleanChannelDisplayName(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return ""

    val preStripped = TRAILING_DECORATIVE_SYMBOLS_REGEX.replace(trimmed, "").trim()
    val firstPass = StreamMetadataParser.cleanDisplayTitle(preStripped.ifEmpty { trimmed })
    val postStripped = TRAILING_DECORATIVE_SYMBOLS_REGEX.replace(firstPass, "").trim()
    val secondPass = if (postStripped != firstPass && postStripped.isNotEmpty()) {
        TRAILING_DECORATIVE_SYMBOLS_REGEX.replace(
            StreamMetadataParser.cleanDisplayTitle(postStripped),
            ""
        ).trim()
    } else {
        postStripped
    }

    return secondPass.ifBlank { trimmed }
}

/**
 * Formats a channel result count badge: returns `"${queryLimit}+ results"` when `count >= queryLimit`,
 * otherwise `"$count"`.
 */
fun formatChannelCountLabel(count: Int, queryLimit: Int = 200): String {
    return if (count >= queryLimit) {
        "${queryLimit}+ results"
    } else {
        "$count"
    }
}

/**
 * Builds the live channel list for the Phone Channel Panel:
 * - Uses `channels.ifEmpty { fallbackChannels }`.
 * - When `searchQuery.isNotBlank()`, returns the list as-is WITHOUT pinning [currentStream].
 * - When `searchQuery.isBlank()` and `currentStream != null`, pins [currentStream] first without duplicating it.
 */
fun buildChannelPanelItems(
    channels: List<StreamEntity>,
    fallbackChannels: List<StreamEntity>,
    currentStream: StreamEntity?,
    searchQuery: String
): List<StreamEntity> {
    val base = channels.ifEmpty { fallbackChannels }
    if (searchQuery.isNotBlank() || currentStream == null) {
        return base
    }
    val existingCurrent = base.firstOrNull { it.streamId == currentStream.streamId }
    val pinned = existingCurrent ?: currentStream
    val remainder = base.filterNot { it.streamId == currentStream.streamId }
    return listOf(pinned) + remainder
}

/**
 * Cleans a raw series episode title:
 * - Strips leading provider prefixes via [StreamMetadataParser.cleanDisplayTitle].
 * - Removes duplicate season/episode tokens (e.g. `S1E1`, `S01E01`, `S01 E01`, `Season 1 Episode 1`,
 *   and leading/trailing dashes or separators left behind).
 * - Falls back to `"Episode $episodeNumber"` when blank.
 */
fun cleanEpisodeDisplayTitle(
    rawName: String,
    seasonNumber: Int,
    episodeNumber: Int
): String {
    val fallback = "Episode ${episodeNumber.coerceAtLeast(1)}"
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return fallback

    var working = StreamMetadataParser.cleanDisplayTitle(trimmed)
    working = SEASON_EPISODE_TOKEN_REGEX.replace(working, " ")
    working = VERBOSE_SEASON_EPISODE_TOKEN_REGEX.replace(working, " ")
    working = STANDALONE_EPISODE_TOKEN_REGEX.replace(working, " ")
    working = MULTI_SEPARATOR_REGEX.replace(working, " - ")
    working = working
        .trim(' ', '-', '–', '—', ':', '|', '┃', '¦', '•', '.')
        .replace(Regex("""\s{2,}"""), " ")
        .trim()

    if (working.isBlank() ||
        working.equals("Episode $episodeNumber", ignoreCase = true) ||
        working.equals("Ep $episodeNumber", ignoreCase = true)
    ) {
        return fallback
    }
    return working
}

/**
 * Formats an online subtitle option into a clean text-only label with zero emoji flags
 * and zero `"#n"` numbering (e.g. `"Arabic • SRT"`, `"Arabic • HI • SRT"`, `"English • Best match • SRT"`).
 */
fun formatOnlineSubtitleLabel(
    languageName: String,
    format: String?,
    hearingImpaired: Boolean,
    isBestMatch: Boolean
): String {
    val cleanLang = languageName
        .let { EMOJI_OR_FLAG_REGEX.replace(it, "") }
        .let { HASH_NUMBER_REGEX.replace(it, "") }
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .let {
            if (it.isBlank() || it.equals("und", ignoreCase = true) || it.equals("UND", ignoreCase = true)) {
                "Unknown language"
            } else {
                it
            }
        }

    val parts = mutableListOf(cleanLang)
    if (isBestMatch) {
        parts += "Best match"
    }
    if (hearingImpaired) {
        parts += "HI"
    }
    val cleanFormat = format
        ?.let { EMOJI_OR_FLAG_REGEX.replace(it, "") }
        ?.let { HASH_NUMBER_REGEX.replace(it, "") }
        ?.trim()
        ?.uppercase(Locale.US)
        ?.takeIf { it.isNotEmpty() }
    if (cleanFormat != null) {
        parts += cleanFormat
    }

    return parts.joinToString(" • ")
}

/**
 * Shared section header for Phone and TV player content panels.
 */
@Composable
fun PlayerSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        color = Color.White.copy(alpha = 0.68f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp)
    )
}

/**
 * Shared `>=48.dp` radio option row with neutral dark glass resting surface and restrained
 * [AmberGold] radio indicator for the selected state.
 */
@Composable
fun PlayerRadioOptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
        shape = shape,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberGold.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.10f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (selected) "Selected" else "Not selected",
                tint = if (selected) AmberGold else Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (selected) AmberGold else Color.White,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
