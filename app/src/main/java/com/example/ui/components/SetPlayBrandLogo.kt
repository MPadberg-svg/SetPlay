package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberGold
import com.example.ui.theme.FavoritesPaleMint
import com.example.ui.theme.FavoritesSagePrimary
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.MoviesCyanTeal
import com.example.ui.theme.MoviesMintSpring
import com.example.ui.theme.PaleGold
import com.example.ui.theme.SeriesIceAqua
import com.example.ui.theme.SeriesMistTeal
import com.example.ui.theme.TvBroadcastScarlet
import com.example.ui.theme.tvFocusableControl
import com.example.ui.viewmodel.AppScreen

enum class SetPlayBrandSymbol {
    KICKOFF_SPARK,
    LIVE_BROADCAST,
    MOVIES_APERTURE,
    SERIES_STACK,
    FAVORITES_GLEAM,
    CLASSIC_PLAY
}

data class SetPlayLogoSpec(
    val symbol: SetPlayBrandSymbol,
    val primaryAccent: Color,
    val underlineStops: List<Color>,
    val sectionLabel: String
)

fun resolveSetPlayLogoSpec(screen: AppScreen): SetPlayLogoSpec = when (screen) {
    AppScreen.HOME -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.KICKOFF_SPARK,
        primaryAccent = KickoffPitchEmerald,
        underlineStops = listOf(KickoffPitchEmerald, KickoffFloodlightVolt),
        sectionLabel = "KICKOFF"
    )
    AppScreen.LIVE_TV -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.LIVE_BROADCAST,
        primaryAccent = TvBroadcastScarlet,
        underlineStops = listOf(AmberGold, TvBroadcastScarlet),
        sectionLabel = "LIVE TV"
    )
    AppScreen.MOVIES -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.MOVIES_APERTURE,
        primaryAccent = MoviesCyanTeal,
        underlineStops = listOf(MoviesMintSpring, MoviesCyanTeal),
        sectionLabel = "MOVIES"
    )
    AppScreen.SERIES -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.SERIES_STACK,
        primaryAccent = SeriesMistTeal,
        underlineStops = listOf(SeriesIceAqua, SeriesMistTeal, AmberGold),
        sectionLabel = "SERIES"
    )
    AppScreen.FAVORITES -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.FAVORITES_GLEAM,
        primaryAccent = FavoritesSagePrimary,
        underlineStops = listOf(FavoritesPaleMint, FavoritesSagePrimary, AmberGold),
        sectionLabel = "FAVORITES"
    )
    AppScreen.PLAYLISTS -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.CLASSIC_PLAY,
        primaryAccent = AmberGold,
        underlineStops = listOf(AmberGold, PaleGold),
        sectionLabel = "ACCOUNTS"
    )
    AppScreen.PARENTAL_SETTINGS -> SetPlayLogoSpec(
        symbol = SetPlayBrandSymbol.CLASSIC_PLAY,
        primaryAccent = AmberGold,
        underlineStops = listOf(AmberGold, PaleGold),
        sectionLabel = "PARENTAL"
    )
}

fun resolveLogoTransitionDurationMs(isTv: Boolean, reducedMotion: Boolean): Int {
    if (reducedMotion) return 0
    return if (isTv) 200 else 280
}

@Composable
fun SetPlayCentralSymbol(
    symbol: SetPlayBrandSymbol,
    tint: Color,
    sizeDp: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(sizeDp)) {
        val w = size.width
        val h = size.height
        val strokePx = (w * 0.095f).coerceAtLeast(1.4f)

        // Core right-pointing Play triangle (always unmistakable at the center)
        val triLeft = when (symbol) {
            SetPlayBrandSymbol.SERIES_STACK -> w * 0.34f
            SetPlayBrandSymbol.MOVIES_APERTURE -> w * 0.32f
            else -> w * 0.24f
        }
        val triRight = when (symbol) {
            SetPlayBrandSymbol.LIVE_BROADCAST -> w * 0.72f
            SetPlayBrandSymbol.MOVIES_APERTURE -> w * 0.72f
            else -> w * 0.80f
        }
        val triTop = if (symbol == SetPlayBrandSymbol.MOVIES_APERTURE) h * 0.28f else h * 0.21f
        val triBottom = if (symbol == SetPlayBrandSymbol.MOVIES_APERTURE) h * 0.72f else h * 0.79f

        val playPath = Path().apply {
            moveTo(triLeft, triTop)
            lineTo(triRight, h * 0.50f)
            lineTo(triLeft, triBottom)
            close()
        }
        drawPath(path = playPath, color = tint, style = Fill)

        when (symbol) {
            SetPlayBrandSymbol.KICKOFF_SPARK -> {
                // Crisp subtle diagonal volt spark accent at top-right
                drawLine(
                    color = KickoffFloodlightVolt,
                    start = Offset(w * 0.68f, h * 0.24f),
                    end = Offset(w * 0.88f, h * 0.12f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = KickoffFloodlightVolt,
                    radius = strokePx * 0.75f,
                    center = Offset(w * 0.88f, h * 0.29f)
                )
            }
            SetPlayBrandSymbol.LIVE_BROADCAST -> {
                // Single thin curved broadcast wave arc on right edge
                drawArc(
                    color = tint.copy(alpha = 0.92f),
                    startAngle = -42f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(w * 0.34f, h * 0.16f),
                    size = Size(w * 0.56f, h * 0.68f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
            SetPlayBrandSymbol.MOVIES_APERTURE -> {
                // Subtle rounded cinema-frame stroke around the Play triangle
                drawRoundRect(
                    color = tint.copy(alpha = 0.78f),
                    topLeft = Offset(w * 0.12f, h * 0.14f),
                    size = Size(w * 0.76f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                    style = Stroke(width = strokePx * 0.9f)
                )
            }
            SetPlayBrandSymbol.SERIES_STACK -> {
                // Crisp trailing episode-layer chevron line on the left
                val chevron = Path().apply {
                    moveTo(w * 0.18f, h * 0.27f)
                    lineTo(w * 0.26f, h * 0.50f)
                    lineTo(w * 0.18f, h * 0.73f)
                }
                drawPath(
                    path = chevron,
                    color = tint.copy(alpha = 0.82f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            SetPlayBrandSymbol.FAVORITES_GLEAM -> {
                // Small 4-point star glint at upper-right vertex
                val cx = w * 0.82f
                val cy = h * 0.22f
                val arm = w * 0.11f
                drawLine(
                    color = PaleGold,
                    start = Offset(cx - arm, cy),
                    end = Offset(cx + arm, cy),
                    strokeWidth = strokePx * 0.85f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = PaleGold,
                    start = Offset(cx, cy - arm),
                    end = Offset(cx, cy + arm),
                    strokeWidth = strokePx * 0.85f,
                    cap = StrokeCap.Round
                )
            }
            SetPlayBrandSymbol.CLASSIC_PLAY -> Unit
        }
    }
}

@Composable
fun SetPlayBrandLogo(
    currentScreen: AppScreen,
    isTv: Boolean = false,
    showUnderline: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val spec = remember(currentScreen) { resolveSetPlayLogoSpec(currentScreen) }
    val transitionDurationMs = remember(isTv, reducedMotion) {
        resolveLogoTransitionDurationMs(isTv = isTv, reducedMotion = reducedMotion)
    }

    val animatedAccent by animateColorAsState(
        targetValue = spec.primaryAccent,
        animationSpec = tween(durationMillis = transitionDurationMs),
        label = "setplay_brand_accent"
    )

    val textSizeSp = if (isTv) 18.sp else 21.sp
    val symbolBoxDp = if (isTv) 20.dp else 18.dp
    val symbolDrawDp = if (isTv) 18.dp else 16.dp

    val interactionModifier = if (onClick != null && !isTv) {
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .tvFocusableControl(
                accentColor = animatedAccent,
                shape = RoundedCornerShape(8.dp),
                onClick = onClick
            )
            .padding(horizontal = 2.dp, vertical = 1.dp)
    } else {
        Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
    }

    Column(
        horizontalAlignment = Alignment.Start,
        modifier = modifier
            .then(interactionModifier)
            .testTag("setplay_creative_wordmark")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Set",
                color = Color.White,
                fontSize = textSizeSp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                softWrap = false
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .size(symbolBoxDp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                animatedAccent.copy(alpha = 0.32f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            ) {
                AnimatedContent(
                    targetState = spec.symbol,
                    transitionSpec = {
                        if (reducedMotion || transitionDurationMs == 0) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else if (isTv) {
                            fadeIn(tween(transitionDurationMs)) togetherWith fadeOut(tween(140))
                        } else {
                            (fadeIn(tween(transitionDurationMs)) + scaleIn(
                                initialScale = 0.86f,
                                animationSpec = tween(transitionDurationMs)
                            )) togetherWith (fadeOut(tween(160)) + scaleOut(
                                targetScale = 0.92f,
                                animationSpec = tween(160)
                            ))
                        }
                    },
                    label = "setplay_symbol_morph"
                ) { targetSymbol ->
                    SetPlayCentralSymbol(
                        symbol = targetSymbol,
                        tint = animatedAccent,
                        sizeDp = symbolDrawDp
                    )
                }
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
                    .width(96.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(colors = spec.underlineStops))
            )
        }
    }
}

@Composable
fun SetPlayCompactEmblem(
    currentScreen: AppScreen,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    val spec = remember(currentScreen) { resolveSetPlayLogoSpec(currentScreen) }
    val durationMs = remember(reducedMotion) {
        resolveLogoTransitionDurationMs(isTv = true, reducedMotion = reducedMotion)
    }
    val primaryColor by animateColorAsState(
        targetValue = spec.primaryAccent,
        animationSpec = tween(durationMillis = durationMs),
        label = "tv_emblem_primary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = spec.underlineStops.lastOrNull() ?: AmberGold,
        animationSpec = tween(durationMillis = durationMs),
        label = "tv_emblem_secondary"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(primaryColor, secondaryColor)
                )
            )
    ) {
        SetPlayCentralSymbol(
            symbol = spec.symbol,
            tint = KickoffPitchBlack,
            sizeDp = 19.dp
        )
    }
}
