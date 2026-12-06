package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.viewmodel.AppScreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Unified bespoke Compose Canvas navigation icon dispatcher for SetPlay's 5 primary destinations.
 *
 * All 5 icons cache their [Path] and [Stroke] geometry inside [Modifier.drawWithCache] (zero
 * per-frame [Path] allocations), share an identical `1.8.dp` stroke weight, dual-tone active
 * interior illumination (`accentTint`), and honor [LocalReducedMotion] (0ms snap).
 */
@Composable
fun SetPlaySectionNavIcon(
    screen: AppScreen,
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier
) {
    when (screen) {
        AppScreen.HOME -> SetPlayKickoffNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
        AppScreen.LIVE_TV -> SetPlayLiveTvNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
        AppScreen.MOVIES -> SetPlayMoviesNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
        AppScreen.SERIES -> SetPlaySeriesNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
        AppScreen.FAVORITES -> SetPlayFavoritesNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
        else -> SetPlayKickoffNavIcon(
            isSelected = isSelected,
            tint = tint,
            accentTint = accentTint,
            modifier = modifier
        )
    }
}

/**
 * 1. KickOff — Geometric Stadium Football (cached geometry via `drawWithCache`).
 */
@Composable
fun SetPlayKickoffNavIcon(
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val reducedMotion = LocalReducedMotion.current
    val activeProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        label = "kickoff_icon_active"
    )
    val rotationDeg by animateFloatAsState(
        targetValue = if (isSelected) 90f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "kickoff_icon_rotation"
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val s = size.minDimension / 24f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val center = Offset(cx, cy)
            val strokePx = 1.8.dp.toPx()
            val outerR = 9.1f * s
            val pentR = 3.55f * s

            val primaryStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val seamStroke = Stroke(
                width = strokePx * 0.86f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            val pentVertices = List(5) { idx ->
                val angleRad = ((-90.0 + idx * 72.0) * PI / 180.0)
                Offset(
                    x = cx + (pentR * cos(angleRad)).toFloat(),
                    y = cy + (pentR * sin(angleRad)).toFloat()
                )
            }

            val pentagonPath = Path().apply {
                pentVertices.forEachIndexed { i, pt ->
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }

            val seamPaths = List(5) { idx ->
                val angleDeg = -90.0 + idx * 72.0
                val angleRad = angleDeg * PI / 180.0
                val startPt = pentVertices[idx]
                val endPt = Offset(
                    x = cx + (outerR * cos(angleRad)).toFloat(),
                    y = cy + (outerR * sin(angleRad)).toFloat()
                )
                val midR = (pentR + outerR) * 0.52f
                val curveAngleRad = (angleDeg + 7.5) * PI / 180.0
                val ctrlPt = Offset(
                    x = cx + (midR * cos(curveAngleRad)).toFloat(),
                    y = cy + (midR * sin(curveAngleRad)).toFloat()
                )
                Path().apply {
                    moveTo(startPt.x, startPt.y)
                    quadraticTo(ctrlPt.x, ctrlPt.y, endPt.x, endPt.y)
                }
            }

            onDrawBehind {
                if (activeProgress > 0.01f) {
                    drawCircle(
                        color = accentTint.copy(alpha = 0.16f * activeProgress),
                        radius = outerR,
                        center = center
                    )
                }

                rotate(degrees = rotationDeg, pivot = center) {
                    if (activeProgress > 0.01f) {
                        drawPath(
                            path = pentagonPath,
                            color = accentTint.copy(alpha = 0.34f * activeProgress)
                        )
                    }
                    drawPath(
                        path = pentagonPath,
                        color = tint,
                        style = seamStroke
                    )
                    for (idx in seamPaths.indices) {
                        drawPath(
                            path = seamPaths[idx],
                            color = tint,
                            style = seamStroke
                        )
                    }
                }

                drawCircle(
                    color = tint,
                    radius = outerR,
                    center = center,
                    style = primaryStroke
                )
            }
        }
    )
}

/**
 * 2. Live TV — Modern Frameless Broadcast Signal Display (cached geometry via `drawWithCache`).
 */
@Composable
fun SetPlayLiveTvNavIcon(
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val reducedMotion = LocalReducedMotion.current
    val activeProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        label = "livetv_icon_active"
    )
    val outerWaveScale by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.88f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "livetv_outer_wave_scale"
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val s = size.minDimension / 24f
            val ox = (size.width - 24f * s) / 2f
            val oy = (size.height - 24f * s) / 2f
            val strokePx = 1.8.dp.toPx()

            val primaryStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val waveStroke = Stroke(
                width = strokePx * 0.84f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            val screenTopLeft = Offset(ox + 2.4f * s, oy + 4.4f * s)
            val screenSize = Size(19.2f * s, 12.6f * s)
            val cornerPx = 4.dp.toPx().coerceAtMost(screenSize.height * 0.34f)
            val cornerRadius = CornerRadius(cornerPx, cornerPx)

            val standY = oy + 20.1f * s
            val standStart = Offset(ox + 8.3f * s, standY)
            val standEnd = Offset(ox + 15.7f * s, standY)

            val emitterCenter = Offset(ox + 12.0f * s, screenTopLeft.y + screenSize.height * 0.52f)
            val dotRadius = 1.55f * s
            val innerR = 3.55f * s
            val outerR = 5.75f * s
            val innerTopLeft = Offset(emitterCenter.x - innerR, emitterCenter.y - innerR)
            val innerSize = Size(innerR * 2f, innerR * 2f)
            val outerTopLeft = Offset(emitterCenter.x - outerR, emitterCenter.y - outerR)
            val outerSize = Size(outerR * 2f, outerR * 2f)

            onDrawBehind {
                if (activeProgress > 0.01f) {
                    drawRoundRect(
                        color = accentTint.copy(alpha = 0.22f * activeProgress),
                        topLeft = screenTopLeft,
                        size = screenSize,
                        cornerRadius = cornerRadius
                    )
                }

                drawRoundRect(
                    color = tint,
                    topLeft = screenTopLeft,
                    size = screenSize,
                    cornerRadius = cornerRadius,
                    style = primaryStroke
                )

                drawLine(
                    color = tint,
                    start = standStart,
                    end = standEnd,
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )

                drawCircle(
                    color = if (isSelected) accentTint else tint,
                    radius = dotRadius,
                    center = emitterCenter
                )

                drawArc(
                    color = tint,
                    startAngle = -36f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    style = waveStroke
                )
                drawArc(
                    color = tint,
                    startAngle = 144f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    style = waveStroke
                )

                scale(scaleX = outerWaveScale, scaleY = outerWaveScale, pivot = emitterCenter) {
                    val outerColor = if (isSelected) tint else tint.copy(alpha = 0.72f)
                    drawArc(
                        color = outerColor,
                        startAngle = -42f,
                        sweepAngle = 84f,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = waveStroke
                    )
                    drawArc(
                        color = outerColor,
                        startAngle = 138f,
                        sweepAngle = 84f,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = waveStroke
                    )
                }
            }
        }
    )
}

/**
 * 3. Movies — Cinema Play-Aperture (cached geometry via `drawWithCache`).
 */
@Composable
fun SetPlayMoviesNavIcon(
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val reducedMotion = LocalReducedMotion.current
    val activeProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        label = "movies_icon_active"
    )
    val playScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1.0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "movies_play_scale"
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val s = size.minDimension / 24f
            val ox = (size.width - 24f * s) / 2f
            val oy = (size.height - 24f * s) / 2f
            val strokePx = 1.8.dp.toPx()

            val primaryStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val playStroke = Stroke(
                width = strokePx * 0.92f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            val frameLeft = ox + 2.6f * s
            val frameTop = oy + 3.8f * s
            val frameW = 18.8f * s
            val frameH = 16.4f * s
            val frameTopLeft = Offset(frameLeft, frameTop)
            val frameSize = Size(frameW, frameH)
            val cornerPx = 4.dp.toPx().coerceAtMost(frameH * 0.28f)
            val cornerRadius = CornerRadius(cornerPx, cornerPx)

            val notchX1 = ox + 7.4f * s
            val notchX2 = ox + 16.6f * s
            val notchLen = 2.0f * s
            val notchStrokePx = strokePx * 0.85f
            val frameBottom = frameTop + frameH

            val notchSegments = listOf(
                Offset(notchX1, frameTop + 0.4f * s) to Offset(notchX1, frameTop + notchLen),
                Offset(notchX2, frameTop + 0.4f * s) to Offset(notchX2, frameTop + notchLen),
                Offset(notchX1, frameBottom - notchLen) to Offset(notchX1, frameBottom - 0.4f * s),
                Offset(notchX2, frameBottom - notchLen) to Offset(notchX2, frameBottom - 0.4f * s)
            )

            val pivot = Offset(ox + 12.0f * s, oy + 12.0f * s)
            val playPath = Path().apply {
                moveTo(ox + 9.9f * s, oy + 9.0f * s)
                lineTo(ox + 15.3f * s, oy + 12.0f * s)
                lineTo(ox + 9.9f * s, oy + 15.0f * s)
                close()
            }

            onDrawBehind {
                if (activeProgress > 0.01f) {
                    drawRoundRect(
                        color = accentTint.copy(alpha = 0.20f * activeProgress),
                        topLeft = frameTopLeft,
                        size = frameSize,
                        cornerRadius = cornerRadius
                    )
                }

                drawRoundRect(
                    color = tint,
                    topLeft = frameTopLeft,
                    size = frameSize,
                    cornerRadius = cornerRadius,
                    style = primaryStroke
                )

                for (idx in notchSegments.indices) {
                    val (start, end) = notchSegments[idx]
                    drawLine(
                        color = tint,
                        start = start,
                        end = end,
                        strokeWidth = notchStrokePx,
                        cap = StrokeCap.Round
                    )
                }

                scale(scaleX = playScale, scaleY = playScale, pivot = pivot) {
                    if (activeProgress > 0.01f) {
                        drawPath(
                            path = playPath,
                            color = accentTint.copy(alpha = 0.48f * activeProgress)
                        )
                    }
                    drawPath(
                        path = playPath,
                        color = tint,
                        style = playStroke
                    )
                }
            }
        }
    )
}

/**
 * 4. Series — Layered Episode Deck (cached geometry via `drawWithCache`, animated via `translate`).
 */
@Composable
fun SetPlaySeriesNavIcon(
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val reducedMotion = LocalReducedMotion.current
    val activeProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        label = "series_icon_active"
    )
    val layerLiftDp by animateDpAsState(
        targetValue = if (isSelected) 1.5.dp else 0.dp,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "series_layer_lift"
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val s = size.minDimension / 24f
            val ox = (size.width - 24f * s) / 2f
            val oy = (size.height - 24f * s) / 2f
            val strokePx = 1.8.dp.toPx()

            val primaryStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val layerStroke = Stroke(
                width = strokePx * 0.88f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val playStroke = Stroke(
                width = strokePx * 0.86f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            val baseTopRimY = oy + 4.0f * s
            val maxTopLiftPx = (baseTopRimY - (oy + 1.6f * s)).coerceAtLeast(0f)
            val topRimPath = Path().apply {
                moveTo(ox + 7.6f * s, baseTopRimY + 0.45f * s)
                quadraticTo(
                    ox + 12.0f * s,
                    baseTopRimY - 0.35f * s,
                    ox + 16.4f * s,
                    baseTopRimY + 0.45f * s
                )
            }

            val baseMidRimY = oy + 6.7f * s
            val maxMidLiftPx = (baseMidRimY - (oy + 4.2f * s)).coerceAtLeast(0f)
            val midRimPath = Path().apply {
                moveTo(ox + 5.1f * s, baseMidRimY + 0.55f * s)
                quadraticTo(
                    ox + 12.0f * s,
                    baseMidRimY - 0.35f * s,
                    ox + 18.9f * s,
                    baseMidRimY + 0.55f * s
                )
            }

            val cardTopLeft = Offset(ox + 3.0f * s, oy + 9.2f * s)
            val cardSize = Size(18.0f * s, 11.6f * s)
            val cornerPx = 3.5.dp.toPx().coerceAtMost(cardSize.height * 0.34f)
            val cornerRadius = CornerRadius(cornerPx, cornerPx)

            val playCy = cardTopLeft.y + cardSize.height * 0.5f
            val playPath = Path().apply {
                moveTo(ox + 10.3f * s, playCy - 2.25f * s)
                lineTo(ox + 14.5f * s, playCy)
                lineTo(ox + 10.3f * s, playCy + 2.25f * s)
                close()
            }

            onDrawBehind {
                val liftPx = layerLiftDp.toPx()
                val clampedTopShift = liftPx.coerceAtMost(maxTopLiftPx)
                val clampedMidShift = (liftPx * 0.55f).coerceAtMost(maxMidLiftPx)

                translate(top = -clampedTopShift) {
                    drawPath(
                        path = topRimPath,
                        color = tint.copy(alpha = 0.56f + 0.34f * activeProgress),
                        style = layerStroke
                    )
                }

                translate(top = -clampedMidShift) {
                    drawPath(
                        path = midRimPath,
                        color = tint.copy(alpha = 0.78f + 0.22f * activeProgress),
                        style = layerStroke
                    )
                }

                if (activeProgress > 0.01f) {
                    drawRoundRect(
                        color = accentTint.copy(alpha = 0.22f * activeProgress),
                        topLeft = cardTopLeft,
                        size = cardSize,
                        cornerRadius = cornerRadius
                    )
                }

                drawRoundRect(
                    color = tint,
                    topLeft = cardTopLeft,
                    size = cardSize,
                    cornerRadius = cornerRadius,
                    style = primaryStroke
                )

                if (activeProgress > 0.01f) {
                    drawPath(
                        path = playPath,
                        color = accentTint.copy(alpha = 0.42f * activeProgress)
                    )
                }
                drawPath(
                    path = playPath,
                    color = tint,
                    style = playStroke
                )
            }
        }
    )
}

/**
 * 5. Favorites — Celestial Star Crest (cached geometry via `drawWithCache`).
 */
@Composable
fun SetPlayFavoritesNavIcon(
    isSelected: Boolean,
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val reducedMotion = LocalReducedMotion.current
    val activeProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 220),
        label = "favorites_icon_active"
    )
    val bloomScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1.0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "favorites_star_bloom"
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val s = size.minDimension / 24f
            val cx = size.width / 2f
            val cy = size.height / 2f + 0.35f * s
            val pivot = Offset(cx, cy)
            val strokePx = 1.8.dp.toPx()

            val primaryStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            val outerR = 8.9f * s
            val innerR = 4.25f * s
            val points = List(10) { idx ->
                val angleRad = ((-90.0 + idx * 36.0) * PI / 180.0)
                val r = if (idx % 2 == 0) outerR else innerR
                Offset(
                    x = cx + (r * cos(angleRad)).toFloat(),
                    y = cy + (r * sin(angleRad)).toFloat()
                )
            }

            val cornerFactor = 0.20f
            val starPath = Path().apply {
                for (i in points.indices) {
                    val prev = points[(i + points.size - 1) % points.size]
                    val curr = points[i]
                    val next = points[(i + 1) % points.size]
                    val entry = Offset(
                        x = curr.x + (prev.x - curr.x) * cornerFactor,
                        y = curr.y + (prev.y - curr.y) * cornerFactor
                    )
                    val exit = Offset(
                        x = curr.x + (next.x - curr.x) * cornerFactor,
                        y = curr.y + (next.y - curr.y) * cornerFactor
                    )
                    if (i == 0) {
                        moveTo(entry.x, entry.y)
                    } else {
                        lineTo(entry.x, entry.y)
                    }
                    quadraticTo(curr.x, curr.y, exit.x, exit.y)
                }
                close()
            }

            onDrawBehind {
                scale(scaleX = bloomScale, scaleY = bloomScale, pivot = pivot) {
                    if (activeProgress > 0.01f) {
                        drawPath(
                            path = starPath,
                            color = accentTint.copy(alpha = 0.24f * activeProgress)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accentTint.copy(alpha = 0.78f * activeProgress),
                                    accentTint.copy(alpha = 0.18f * activeProgress),
                                    Color.Transparent
                                ),
                                center = pivot,
                                radius = innerR * 0.95f
                            ),
                            radius = innerR * 0.95f,
                            center = pivot
                        )
                    }

                    drawPath(
                        path = starPath,
                        color = tint,
                        style = primaryStroke
                    )
                }
            }
        }
    )
}
