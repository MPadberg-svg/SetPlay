package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberGold
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.theme.resolveSectionThemeDurationMs
import com.example.ui.theme.tvFocusableControl
import com.example.ui.viewmodel.AppScreen

/**
 * L1 Faceted Prism Core brand specification derived from the unified WCAG-verified
 * [resolveSectionPalette] tokens.
 */
@Immutable
data class SetPlayLogoSpec(
    val primaryAccent: Color,
    val highlightAccent: Color,
    val underlineStops: List<Color>,
    val sectionLabel: String
)

fun resolveSetPlayLogoSpec(screen: AppScreen): SetPlayLogoSpec {
    val palette = resolveSectionPalette(screen)
    val label = when (screen) {
        AppScreen.HOME -> "KICKOFF"
        AppScreen.LIVE_TV -> "LIVE TV"
        AppScreen.MOVIES -> "MOVIES"
        AppScreen.SERIES -> "SERIES"
        AppScreen.FAVORITES -> "FAVORITES"
        AppScreen.PLAYLISTS -> "ACCOUNTS"
        AppScreen.PARENTAL_SETTINGS -> "PARENTAL"
    }
    return SetPlayLogoSpec(
        primaryAccent = palette.primaryAccent,
        highlightAccent = palette.highlightAccent,
        underlineStops = listOf(palette.primaryAccent, palette.highlightAccent),
        sectionLabel = label
    )
}

fun resolveLogoTransitionDurationMs(isTv: Boolean, reducedMotion: Boolean): Int {
    return resolveSectionThemeDurationMs(isTv = isTv, reducedMotion = reducedMotion)
}

/**
 * Invariant L1 Faceted Prism Core:
 * Two-facet geometric Play-Prism rendered inside [Modifier.drawWithCache] so zero [Path]
 * allocations occur per draw frame.
 * - Upper facet: [highlightAccent]
 * - Lower facet: [primaryAccent]
 */
@Composable
fun SetPlayFacetedPrismCore(
    primaryAccent: Color,
    highlightAccent: Color,
    sizeDp: Dp,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .size(sizeDp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val leftX = w * 0.16f
                val rightX = w * 0.88f
                val topY = h * 0.14f
                val midY = h * 0.50f
                val bottomY = h * 0.86f
                val spineX = w * 0.44f

                val upperFacet = Path().apply {
                    moveTo(leftX, topY)
                    lineTo(rightX, midY)
                    lineTo(spineX, midY)
                    lineTo(leftX, midY)
                    close()
                }
                val lowerFacet = Path().apply {
                    moveTo(leftX, midY)
                    lineTo(spineX, midY)
                    lineTo(rightX, midY)
                    lineTo(leftX, bottomY)
                    close()
                }
                val ridgeStart = Offset(leftX + (w * 0.04f), midY)
                val ridgeEnd = Offset(rightX - (w * 0.04f), midY)
                val ridgeWidth = (w * 0.045f).coerceAtLeast(0.9f)

                onDrawBehind {
                    drawPath(path = upperFacet, color = highlightAccent, style = Fill)
                    drawPath(path = lowerFacet, color = primaryAccent, style = Fill)
                    drawLine(
                        color = Color.White.copy(alpha = 0.28f),
                        start = ridgeStart,
                        end = ridgeEnd,
                        strokeWidth = ridgeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
    )
}

@Composable
fun SetPlayBrandLogo(
    currentScreen: AppScreen,
    isTv: Boolean = false,
    showUnderline: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val fallbackPalette = remember(currentScreen) { resolveSectionPalette(currentScreen) }
    val primaryAccent = if (sectionTheme.screen == currentScreen) {
        sectionTheme.primaryAccent
    } else {
        fallbackPalette.primaryAccent
    }
    val highlightAccent = if (sectionTheme.screen == currentScreen) {
        sectionTheme.highlightAccent
    } else {
        fallbackPalette.highlightAccent
    }

    val textSizeSp = if (isTv) 22.sp else 21.sp
    val setWeight = if (isTv) FontWeight.Medium else FontWeight.Normal
    val prismBoxDp = if (isTv) 22.dp else 20.dp
    val prismDrawDp = if (isTv) 18.dp else 17.dp

    val interactionModifier = if (onClick != null && !isTv) {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .tvFocusableControl(
                accentColor = primaryAccent,
                shape = RoundedCornerShape(10.dp),
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
    } else {
        Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .then(interactionModifier)
            .testTag("setplay_creative_wordmark")
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.width(IntrinsicSize.Max)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Set",
                    color = Color.White,
                    fontSize = textSizeSp,
                    fontWeight = setWeight,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .offset(y = (-1).dp)
                        .size(prismBoxDp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primaryAccent.copy(alpha = 0.30f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                ) {
                    SetPlayFacetedPrismCore(
                        primaryAccent = primaryAccent,
                        highlightAccent = highlightAccent,
                        sizeDp = prismDrawDp
                    )
                }
                Text(
                    text = "Play",
                    color = AmberGold,
                    fontSize = textSizeSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (showUnderline) {
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(primaryAccent, highlightAccent)
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun SetPlayCompactEmblem(
    currentScreen: AppScreen,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val fallbackPalette = remember(currentScreen) { resolveSectionPalette(currentScreen) }
    val primaryColor = if (sectionTheme.screen == currentScreen) {
        sectionTheme.primaryAccent
    } else {
        fallbackPalette.primaryAccent
    }
    val highlightColor = if (sectionTheme.screen == currentScreen) {
        sectionTheme.highlightAccent
    } else {
        fallbackPalette.highlightAccent
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.24f),
                        KickoffPitchBlack
                    )
                )
            )
    ) {
        SetPlayFacetedPrismCore(
            primaryAccent = primaryColor,
            highlightAccent = highlightColor,
            sizeDp = 20.dp
        )
    }
}
