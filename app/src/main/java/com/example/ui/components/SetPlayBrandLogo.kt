package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.theme.resolveSectionThemeDurationMs
import com.example.ui.theme.tvFocusableControl
import com.example.ui.viewmodel.AppScreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Distinct section-specific central brand icons rendered between "Set" and "Play".
 */
enum class SetPlaySectionIcon {
    KICKOFF_FOOTBALL,
    LIVE_BROADCAST,
    MOVIES_CLAPPER,
    SERIES_STACK,
    FAVORITES_STAR,
    UTILITY_PLAY
}

/**
 * Pure mapping from [AppScreen] to its bespoke central brand icon.
 */
fun resolveSetPlaySectionIcon(screen: AppScreen): SetPlaySectionIcon = when (screen) {
    AppScreen.HOME -> SetPlaySectionIcon.KICKOFF_FOOTBALL
    AppScreen.LIVE_TV -> SetPlaySectionIcon.LIVE_BROADCAST
    AppScreen.MOVIES -> SetPlaySectionIcon.MOVIES_CLAPPER
    AppScreen.SERIES -> SetPlaySectionIcon.SERIES_STACK
    AppScreen.FAVORITES -> SetPlaySectionIcon.FAVORITES_STAR
    AppScreen.PLAYLISTS,
    AppScreen.PARENTAL_SETTINGS -> SetPlaySectionIcon.UTILITY_PLAY
}

/**
 * Unified Dynamic In-App Brand Specification derived from [resolveSectionPalette] and [resolveSetPlaySectionIcon].
 */
@Immutable
data class SetPlayLogoSpec(
    val icon: SetPlaySectionIcon,
    val logoSetColor: Color,
    val logoPlayColor: Color,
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
        icon = resolveSetPlaySectionIcon(screen),
        logoSetColor = palette.logoSetColor,
        logoPlayColor = palette.logoPlayColor,
        primaryAccent = palette.primaryAccent,
        highlightAccent = palette.highlightAccent,
        underlineStops = listOf(palette.accentBarStart, palette.accentBarEnd),
        sectionLabel = label
    )
}

fun resolveLogoTransitionDurationMs(isTv: Boolean, reducedMotion: Boolean): Int {
    return resolveSectionThemeDurationMs(isTv = isTv, reducedMotion = reducedMotion)
}

/**
 * Bespoke section central brand icon rendered with [Modifier.drawWithCache] so zero [Path]
 * allocations occur per draw frame, maintaining a unified `1.7.dp` stroke/fill balance across:
 * - [SetPlaySectionIcon.KICKOFF_FOOTBALL]: crisp geometric football (outer ring + central pentagon + 5 radial seam spokes)
 * - [SetPlaySectionIcon.LIVE_BROADCAST]: bright central broadcast dot + symmetric curved signal wave arcs (+ one-shot entrance ripple on Mobile)
 * - [SetPlaySectionIcon.MOVIES_CLAPPER]: cinema clapperboard (angled striped top clap-bar + rounded slate body)
 * - [SetPlaySectionIcon.SERIES_STACK]: layered stacked episode screens (front screen with play triangle + 2 receding stacked card layers)
 * - [SetPlaySectionIcon.FAVORITES_STAR]: sharp 5-point two-tone faceted star ([highlightAccent] + [primaryAccent])
 * - [SetPlaySectionIcon.UTILITY_PLAY]: clean minimalist two-facet brand play mark
 */
@Composable
fun SetPlaySectionBrandIcon(
    icon: SetPlaySectionIcon,
    primaryAccent: Color,
    highlightAccent: Color,
    sizeDp: Dp,
    entranceProgress: Float = 1f,
    isTv: Boolean = false,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .size(sizeDp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                val strokePx = 1.7.dp.toPx().coerceAtLeast(1.2f)
                val mainStroke = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )

                // 1. KickOff Football geometry (outer circle + central pentagon + 5 radial spokes)
                val ballRadius = (minOf(w, h) * 0.43f)
                val pentRadius = ballRadius * 0.44f
                val pentagonPath = Path()
                val pentVertices = Array(5) { idx ->
                    val angleRad = (-90.0 + idx * 72.0) * (PI / 180.0)
                    Offset(
                        x = cx + (pentRadius * cos(angleRad)).toFloat(),
                        y = cy + (pentRadius * sin(angleRad)).toFloat()
                    )
                }
                pentVertices.forEachIndexed { idx, pt ->
                    if (idx == 0) pentagonPath.moveTo(pt.x, pt.y) else pentagonPath.lineTo(pt.x, pt.y)
                }
                pentagonPath.close()
                val ballSpokeOuter = Array(5) { idx ->
                    val angleRad = (-90.0 + idx * 72.0) * (PI / 180.0)
                    Offset(
                        x = cx + (ballRadius * 0.96f * cos(angleRad)).toFloat(),
                        y = cy + (ballRadius * 0.96f * sin(angleRad)).toFloat()
                    )
                }

                // 2. Movies Clapperboard geometry (rounded lower slate + angled top clap bar + diagonal stripes + center play triangle)
                val clapperTopPath = Path().apply {
                    moveTo(w * 0.14f, h * 0.34f)
                    lineTo(w * 0.86f, h * 0.22f)
                    lineTo(w * 0.88f, h * 0.36f)
                    lineTo(w * 0.14f, h * 0.44f)
                    close()
                }
                val clapperPlayPath = Path().apply {
                    moveTo(w * 0.43f, h * 0.55f)
                    lineTo(w * 0.62f, h * 0.66f)
                    lineTo(w * 0.43f, h * 0.77f)
                    close()
                }

                // 3. Series Stack geometry (front screen play triangle)
                val seriesPlayPath = Path().apply {
                    moveTo(w * 0.40f, h * 0.53f)
                    lineTo(w * 0.57f, h * 0.63f)
                    lineTo(w * 0.40f, h * 0.73f)
                    close()
                }

                // 4. Favorites Star geometry (full 5-point star + right half facet for two-tone shine)
                val outerStarR = minOf(w, h) * 0.46f
                val innerStarR = outerStarR * 0.42f
                val starPoints = Array(10) { idx ->
                    val r = if (idx % 2 == 0) outerStarR else innerStarR
                    val angleRad = (-90.0 + idx * 36.0) * (PI / 180.0)
                    Offset(
                        x = cx + (r * cos(angleRad)).toFloat(),
                        y = cy + (r * sin(angleRad)).toFloat()
                    )
                }
                val fullStarPath = Path().apply {
                    starPoints.forEachIndexed { idx, pt ->
                        if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                    }
                    close()
                }
                val rightFacetStarPath = Path().apply {
                    moveTo(cx, cy)
                    for (idx in 0..5) {
                        lineTo(starPoints[idx].x, starPoints[idx].y)
                    }
                    close()
                }

                // 5. Utility Two-Facet Play Prism geometry
                val leftX = w * 0.18f
                val rightX = w * 0.86f
                val topY = h * 0.15f
                val midY = h * 0.50f
                val bottomY = h * 0.85f
                val upperPlayFacet = Path().apply {
                    moveTo(leftX, topY)
                    lineTo(rightX, midY)
                    lineTo(leftX, midY)
                    close()
                }
                val lowerPlayFacet = Path().apply {
                    moveTo(leftX, midY)
                    lineTo(rightX, midY)
                    lineTo(leftX, bottomY)
                    close()
                }

                onDrawBehind {
                    when (icon) {
                        SetPlaySectionIcon.KICKOFF_FOOTBALL -> {
                            drawCircle(
                                color = primaryAccent,
                                radius = ballRadius,
                                center = Offset(cx, cy),
                                style = mainStroke
                            )
                            drawPath(
                                path = pentagonPath,
                                color = highlightAccent,
                                style = Fill
                            )
                            for (i in 0 until 5) {
                                drawLine(
                                    color = primaryAccent,
                                    start = pentVertices[i],
                                    end = ballSpokeOuter[i],
                                    strokeWidth = strokePx * 0.88f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }

                        SetPlaySectionIcon.LIVE_BROADCAST -> {
                            val innerWaveR = minOf(w, h) * 0.25f
                            val outerWaveR = minOf(w, h) * 0.42f
                            // Inner symmetric wave arcs
                            drawArc(
                                color = primaryAccent,
                                startAngle = -42f,
                                sweepAngle = 84f,
                                useCenter = false,
                                topLeft = Offset(cx - innerWaveR, cy - innerWaveR),
                                size = Size(innerWaveR * 2f, innerWaveR * 2f),
                                style = mainStroke
                            )
                            drawArc(
                                color = primaryAccent,
                                startAngle = 138f,
                                sweepAngle = 84f,
                                useCenter = false,
                                topLeft = Offset(cx - innerWaveR, cy - innerWaveR),
                                size = Size(innerWaveR * 2f, innerWaveR * 2f),
                                style = mainStroke
                            )
                            // Outer symmetric wave arcs
                            drawArc(
                                color = highlightAccent.copy(alpha = 0.92f),
                                startAngle = -48f,
                                sweepAngle = 96f,
                                useCenter = false,
                                topLeft = Offset(cx - outerWaveR, cy - outerWaveR),
                                size = Size(outerWaveR * 2f, outerWaveR * 2f),
                                style = mainStroke
                            )
                            drawArc(
                                color = highlightAccent.copy(alpha = 0.92f),
                                startAngle = 132f,
                                sweepAngle = 96f,
                                useCenter = false,
                                topLeft = Offset(cx - outerWaveR, cy - outerWaveR),
                                size = Size(outerWaveR * 2f, outerWaveR * 2f),
                                style = mainStroke
                            )
                            // Single one-shot expanding ripple ring on Mobile entrance
                            if (!reducedMotion && !isTv && entranceProgress < 0.99f) {
                                val rippleRadius = (minOf(w, h) * 0.14f) +
                                    (minOf(w, h) * 0.34f * entranceProgress.coerceIn(0f, 1f))
                                val rippleAlpha = (1f - entranceProgress.coerceIn(0f, 1f)) * 0.55f
                                drawCircle(
                                    color = highlightAccent.copy(alpha = rippleAlpha),
                                    radius = rippleRadius,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = strokePx * 0.75f)
                                )
                            }
                            // Central live beacon dot
                            drawCircle(
                                color = highlightAccent,
                                radius = minOf(w, h) * 0.13f,
                                center = Offset(cx, cy)
                            )
                        }

                        SetPlaySectionIcon.MOVIES_CLAPPER -> {
                            // Lower clapperboard slate body
                            drawRoundRect(
                                color = primaryAccent,
                                topLeft = Offset(w * 0.15f, h * 0.44f),
                                size = Size(w * 0.72f, h * 0.43f),
                                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                                style = mainStroke
                            )
                            // Angled top clapper bar
                            drawPath(
                                path = clapperTopPath,
                                color = highlightAccent,
                                style = Fill
                            )
                            // Crisp diagonal clapper stripes on top bar
                            drawLine(
                                color = KickoffPitchBlack,
                                start = Offset(w * 0.34f, h * 0.41f),
                                end = Offset(w * 0.43f, h * 0.28f),
                                strokeWidth = strokePx * 0.9f,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = KickoffPitchBlack,
                                start = Offset(w * 0.58f, h * 0.38f),
                                end = Offset(w * 0.67f, h * 0.25f),
                                strokeWidth = strokePx * 0.9f,
                                cap = StrokeCap.Round
                            )
                            // Mini play triangle inside slate
                            drawPath(
                                path = clapperPlayPath,
                                color = highlightAccent,
                                style = Fill
                            )
                        }

                        SetPlaySectionIcon.SERIES_STACK -> {
                            val corner = CornerRadius(w * 0.09f, w * 0.09f)
                            // Back receding episode layer (top-right offset)
                            drawRoundRect(
                                color = highlightAccent.copy(alpha = 0.55f),
                                topLeft = Offset(w * 0.30f, h * 0.13f),
                                size = Size(w * 0.56f, h * 0.38f),
                                cornerRadius = corner,
                                style = Stroke(width = strokePx * 0.82f)
                            )
                            // Middle episode layer
                            drawRoundRect(
                                color = primaryAccent.copy(alpha = 0.82f),
                                topLeft = Offset(w * 0.21f, h * 0.26f),
                                size = Size(w * 0.58f, h * 0.41f),
                                cornerRadius = corner,
                                style = Stroke(width = strokePx * 0.9f)
                            )
                            // Front active episode screen
                            drawRoundRect(
                                color = KickoffPitchBlack,
                                topLeft = Offset(w * 0.13f, h * 0.41f),
                                size = Size(w * 0.64f, h * 0.45f),
                                cornerRadius = corner,
                                style = Fill
                            )
                            drawRoundRect(
                                color = highlightAccent,
                                topLeft = Offset(w * 0.13f, h * 0.41f),
                                size = Size(w * 0.64f, h * 0.45f),
                                cornerRadius = corner,
                                style = mainStroke
                            )
                            drawPath(
                                path = seriesPlayPath,
                                color = primaryAccent,
                                style = Fill
                            )
                        }

                        SetPlaySectionIcon.FAVORITES_STAR -> {
                            drawPath(
                                path = fullStarPath,
                                color = primaryAccent,
                                style = Fill
                            )
                            drawPath(
                                path = rightFacetStarPath,
                                color = highlightAccent,
                                style = Fill
                            )
                        }

                        SetPlaySectionIcon.UTILITY_PLAY -> {
                            drawPath(
                                path = upperPlayFacet,
                                color = highlightAccent,
                                style = Fill
                            )
                            drawPath(
                                path = lowerPlayFacet,
                                color = primaryAccent,
                                style = Fill
                            )
                        }
                    }
                }
            }
    )
}

/**
 * Legacy-compatible two-facet prism wrapper delegating to [SetPlaySectionBrandIcon].
 */
@Composable
fun SetPlayFacetedPrismCore(
    primaryAccent: Color,
    highlightAccent: Color,
    sizeDp: Dp,
    modifier: Modifier = Modifier
) {
    SetPlaySectionBrandIcon(
        icon = SetPlaySectionIcon.UTILITY_PLAY,
        primaryAccent = primaryAccent,
        highlightAccent = highlightAccent,
        sizeDp = sizeDp,
        modifier = modifier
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
    val reducedMotion = LocalReducedMotion.current
    val fallbackPalette = remember(currentScreen) { resolveSectionPalette(currentScreen) }
    val useUnifiedTheme = sectionTheme.screen == currentScreen

    val logoSetColor = if (useUnifiedTheme) sectionTheme.logoSetColor else fallbackPalette.logoSetColor
    val logoPlayColor = if (useUnifiedTheme) sectionTheme.logoPlayColor else fallbackPalette.logoPlayColor
    val primaryAccent = if (useUnifiedTheme) sectionTheme.primaryAccent else fallbackPalette.primaryAccent
    val highlightAccent = if (useUnifiedTheme) sectionTheme.highlightAccent else fallbackPalette.highlightAccent
    val accentBarStart = if (useUnifiedTheme) sectionTheme.accentBarStart else fallbackPalette.accentBarStart
    val accentBarEnd = if (useUnifiedTheme) sectionTheme.accentBarEnd else fallbackPalette.accentBarEnd
    val targetIcon = remember(currentScreen) { resolveSetPlaySectionIcon(currentScreen) }

    // Single one-shot entrance Animatable (0f -> 1f on currentScreen change; 0ms snap on TV or reducedMotion)
    val entranceAnim = remember { Animatable(1f) }
    LaunchedEffect(currentScreen, isTv, reducedMotion) {
        if (reducedMotion || isTv) {
            entranceAnim.snapTo(1f)
        } else {
            entranceAnim.snapTo(0f)
            entranceAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            )
        }
    }
    val entranceProgress = entranceAnim.value

    val textSizeSp = if (isTv) 22.sp else 21.sp
    val setWeight = if (isTv) FontWeight.Medium else FontWeight.SemiBold
    val iconBoxDp = if (isTv) 22.dp else 20.dp
    val iconDrawDp = if (isTv) 18.dp else 17.dp
    val crossfadeMs = remember(isTv, reducedMotion) {
        if (reducedMotion) 0 else if (isTv) 150 else 220
    }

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
                    color = logoSetColor,
                    fontSize = textSizeSp,
                    fontWeight = setWeight,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .offset(y = (-0.5).dp)
                        .size(iconBoxDp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primaryAccent.copy(alpha = 0.28f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                ) {
                    AnimatedContent(
                        targetState = targetIcon,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                (fadeIn(tween(crossfadeMs)) + scaleIn(
                                    initialScale = 0.85f,
                                    animationSpec = tween(crossfadeMs)
                                )) togetherWith (fadeOut(tween(crossfadeMs / 2)) + scaleOut(
                                    targetScale = 0.85f,
                                    animationSpec = tween(crossfadeMs / 2)
                                ))
                            }
                        },
                        label = "setplay_section_brand_icon_transition"
                    ) { activeIcon ->
                        SetPlaySectionBrandIcon(
                            icon = activeIcon,
                            primaryAccent = primaryAccent,
                            highlightAccent = highlightAccent,
                            sizeDp = iconDrawDp,
                            entranceProgress = entranceProgress,
                            isTv = isTv,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.graphicsLayer {
                                if (!reducedMotion && !isTv) {
                                    val settle = 1f - entranceProgress.coerceIn(0f, 1f)
                                    when (activeIcon) {
                                        SetPlaySectionIcon.KICKOFF_FOOTBALL -> {
                                            rotationZ = settle * 25f
                                        }
                                        SetPlaySectionIcon.MOVIES_CLAPPER -> {
                                            rotationZ = -settle * 14f
                                        }
                                        SetPlaySectionIcon.SERIES_STACK -> {
                                            translationY = settle * 3.dp.toPx()
                                        }
                                        SetPlaySectionIcon.FAVORITES_STAR -> {
                                            val glintScale = if (entranceProgress < 0.55f) {
                                                0.85f + (entranceProgress / 0.55f) * 0.23f
                                            } else {
                                                1.08f - ((entranceProgress - 0.55f) / 0.45f) * 0.08f
                                            }
                                            scaleX = glintScale
                                            scaleY = glintScale
                                        }
                                        SetPlaySectionIcon.LIVE_BROADCAST,
                                        SetPlaySectionIcon.UTILITY_PLAY -> Unit
                                    }
                                }
                            }
                        )
                    }
                }
                Text(
                    text = "Play",
                    color = logoPlayColor,
                    fontSize = textSizeSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (showUnderline) {
                Spacer(modifier = Modifier.height(2.dp))
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .drawWithCache {
                            val barCorner = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                            val baseGradient = Brush.horizontalGradient(
                                colors = listOf(accentBarStart, accentBarEnd)
                            )
                            onDrawBehind {
                                drawRoundRect(
                                    brush = baseGradient,
                                    cornerRadius = barCorner
                                )
                                // Single smooth left-to-right light shimmer wave on Mobile section transition
                                if (!reducedMotion && !isTv && entranceProgress in 0.01f..0.98f) {
                                    val bandWidth = size.width * 0.38f
                                    val centerX = -bandWidth + (size.width + bandWidth * 2f) * entranceProgress
                                    val shimmerBrush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.55f * (1f - entranceProgress * 0.5f)),
                                            Color.Transparent
                                        ),
                                        startX = centerX - bandWidth,
                                        endX = centerX + bandWidth
                                    )
                                    drawRoundRect(
                                        brush = shimmerBrush,
                                        cornerRadius = barCorner
                                    )
                                }
                            }
                        }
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
    val reducedMotion = LocalReducedMotion.current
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
    val sectionIcon = remember(currentScreen) { resolveSetPlaySectionIcon(currentScreen) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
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
        SetPlaySectionBrandIcon(
            icon = sectionIcon,
            primaryAccent = primaryColor,
            highlightAccent = highlightColor,
            sizeDp = 20.dp,
            isTv = true,
            reducedMotion = reducedMotion
        )
    }
}
