package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.util.StreamMetadataParser
import java.util.Locale

private val MONOGRAM_WORD_SPLIT_REGEX = Regex("""[^\p{L}\p{N}]+""")

/**
 * Extracts a crisp 2–3 uppercase character typographic callsign monogram for frameless fallback logos
 * (e.g. `"BEIN-SPORTS 1"` -> `"BS1"`, `"MYTV"` -> `"MYT"`, `"EBS"` -> `"EBS"`, blank -> `"TV"`).
 */
fun extractChannelMonogram(channelName: String): String {
    val cleaned = StreamMetadataParser.cleanDisplayTitle(channelName).trim()
    if (cleaned.isEmpty()) return "TV"

    val words = cleaned.split(MONOGRAM_WORD_SPLIT_REGEX).filter { it.isNotBlank() }
    if (words.isEmpty()) return "TV"

    val monogram = when (words.size) {
        1 -> words[0].take(3)
        2 -> {
            val second = words[1]
            if (second.all { it.isDigit() }) {
                words[0].take(2) + second.take(1)
            } else {
                "${words[0].first()}${second.first()}"
            }
        }
        else -> {
            val last = words.last()
            if (last.all { it.isDigit() }) {
                "${words[0].first()}${words[1].first()}${last.take(1)}"
            } else {
                "${words[0].first()}${words[1].first()}${words[2].first()}"
            }
        }
    }

    return monogram.uppercase(Locale.ROOT).ifBlank { "TV" }
}

/**
 * Strictly frameless Live TV channel logo with zero container boxes, borders, or shape clipping.
 * Uses an edge-free radial glow via [Modifier.drawBehind] for subtle dark-logo lift or playing state,
 * falling back cleanly to a frameless typographic monogram when the logo URL is absent or fails to load.
 */
@Composable
fun FramelessChannelLogo(
    logoUrl: String?,
    channelName: String,
    modifier: Modifier = Modifier,
    width: Dp = 68.dp,
    height: Dp = 38.dp,
    isPlaying: Boolean = false,
    accentColor: Color = Color(0xFFF43F5E),
    enableAmbientContrastLift: Boolean = true
) {
    var loadFailed by remember(logoUrl) { mutableStateOf(false) }
    val showRemoteLogo = !logoUrl.isNullOrBlank() && !loadFailed

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .drawBehind {
                val glowRadius = maxOf(size.width, size.height) * 0.55f
                if (glowRadius > 0f) {
                    val centerColor = when {
                        isPlaying -> accentColor.copy(alpha = 0.24f)
                        enableAmbientContrastLift -> Color.White.copy(alpha = 0.08f)
                        else -> Color.Transparent
                    }
                    if (centerColor != Color.Transparent) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(centerColor, Color.Transparent),
                                center = center,
                                radius = glowRadius
                            )
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (showRemoteLogo) {
            AsyncImage(
                model = logoUrl,
                contentDescription = channelName.ifBlank { "Channel logo" },
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onError = { loadFailed = true }
            )
        } else {
            val monogram = remember(channelName) { extractChannelMonogram(channelName) }
            Text(
                text = monogram,
                color = if (isPlaying) accentColor else Color.White.copy(alpha = 0.72f),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
