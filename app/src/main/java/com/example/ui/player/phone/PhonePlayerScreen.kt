package com.example.ui.player.phone

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.StreamEntity
import com.example.player.core.EpisodeResolver
import com.example.ui.player.PlayerViewModel
import com.example.ui.player.TvBrowserState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Restores the Activity window's original `screenBrightness` when leaving the Phone player
 * (never requests `WRITE_SETTINGS`).
 */
@Composable
fun RememberAndRestoreWindowBrightnessEffect(activity: Activity?) {
    DisposableEffect(activity) {
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        onDispose {
            if (window != null) {
                runCatching {
                    val attrs = window.attributes
                    attrs.screenBrightness = previousBrightness
                    window.attributes = attrs
                }
            }
        }
    }
}

/**
 * Safe Phone gesture detector modifier powered by [GestureZones], [FloatScrubAccumulator],
 * and [DoubleTapSeekAccumulator]:
 * - Excludes 48dp top/bottom dead edges + systemGestures insets.
 * - Landscape 30% / 40% / 30%, Portrait 40% / 20% / 40% (disabled if video box height < 180dp).
 * - Requires 24dp vertical travel + <= 30° from vertical before committing to Brightness/Volume.
 * - Requires 32dp horizontal travel in center zone for VOD scrubbing (1s per 8dp Float accumulator).
 */
fun Modifier.phoneSafeDragGestures(
    enabled: Boolean,
    isTouchLocked: Boolean,
    isZoomedIn: Boolean,
    isLive: Boolean,
    isLandscape: Boolean,
    screenWidthPx: Float,
    screenHeightPx: Float,
    density: Float,
    topSystemGestureInsetPx: Float,
    bottomSystemGestureInsetPx: Float,
    leftSystemGestureInsetPx: Float,
    rightSystemGestureInsetPx: Float,
    videoBoxTopPx: Float = 0f,
    videoBoxBottomPx: Float = screenHeightPx,
    onBrightnessDelta: (Float) -> Unit,
    onVolumeDelta: (Float) -> Unit,
    onScrubDeltaSeconds: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    isHoldSpeedActive: Boolean = false
): Modifier {
    if (!enabled) return this
    return this.pointerInput(
        isTouchLocked,
        isZoomedIn,
        isLive,
        isLandscape,
        isHoldSpeedActive,
        screenWidthPx,
        screenHeightPx,
        density,
        topSystemGestureInsetPx,
        bottomSystemGestureInsetPx,
        leftSystemGestureInsetPx,
        rightSystemGestureInsetPx
    ) {
        val scrubAccumulator = FloatScrubAccumulator()
        var startZone = PhoneGestureZone.DEAD_ZONE
        var commitDirection = DragCommitDirection.NONE
        var totalDx = 0f
        var totalDy = 0f

        detectDragGestures(
            onDragStart = { startOffset ->
                totalDx = 0f
                totalDy = 0f
                commitDirection = DragCommitDirection.NONE
                scrubAccumulator.reset()
                startZone = if (isTouchLocked || isZoomedIn || isHoldSpeedActive) {
                    PhoneGestureZone.DEAD_ZONE
                } else {
                    GestureZones.classifyZone(
                        touchX = startOffset.x,
                        touchY = startOffset.y,
                        containerWidthPx = screenWidthPx,
                        containerHeightPx = screenHeightPx,
                        isLandscape = isLandscape,
                        density = density,
                        videoBoxTopPx = videoBoxTopPx,
                        videoBoxBottomPx = videoBoxBottomPx,
                        topSystemGestureInsetPx = topSystemGestureInsetPx,
                        bottomSystemGestureInsetPx = bottomSystemGestureInsetPx,
                        leftSystemGestureInsetPx = leftSystemGestureInsetPx,
                        rightSystemGestureInsetPx = rightSystemGestureInsetPx
                    )
                }
            },
            onDragEnd = {
                if (commitDirection == DragCommitDirection.HORIZONTAL) {
                    val remSec = scrubAccumulator.consumeAndReset(density)
                    if (remSec != 0L) {
                        onScrubDeltaSeconds(remSec)
                    }
                    onScrubFinished()
                }
                commitDirection = DragCommitDirection.NONE
            },
            onDragCancel = {
                if (commitDirection == DragCommitDirection.HORIZONTAL) {
                    val remSec = scrubAccumulator.consumeAndReset(density)
                    if (remSec != 0L) {
                        onScrubDeltaSeconds(remSec)
                    }
                    onScrubFinished()
                }
                commitDirection = DragCommitDirection.NONE
            },
            onDrag = { change, dragAmount ->
                if (isTouchLocked || isZoomedIn || isHoldSpeedActive || startZone == PhoneGestureZone.DEAD_ZONE) {
                    return@detectDragGestures
                }
                change.consume()
                totalDx += dragAmount.x
                totalDy += dragAmount.y

                if (commitDirection == DragCommitDirection.NONE) {
                    commitDirection = GestureZones.evaluateDragCommit(
                        zone = startZone,
                        totalDxPx = totalDx,
                        totalDyPx = totalDy,
                        density = density,
                        isLive = isLive
                    )
                }

                when (commitDirection) {
                    DragCommitDirection.VERTICAL -> {
                        val normalizedDelta = -dragAmount.y / screenHeightPx.coerceAtLeast(1f)
                        if (startZone == PhoneGestureZone.BRIGHTNESS) {
                            onBrightnessDelta(normalizedDelta)
                        } else if (startZone == PhoneGestureZone.VOLUME) {
                            onVolumeDelta(normalizedDelta)
                        }
                    }
                    DragCommitDirection.HORIZONTAL -> {
                        scrubAccumulator.addDeltaPx(dragAmount.x)
                        val stepSec = scrubAccumulator.currentDeltaSeconds(density)
                        if (stepSec != 0L) {
                            val consumedPx = stepSec * GestureZones.SCRUB_DP_PER_SECOND * density
                            scrubAccumulator.addDeltaPx(-consumedPx)
                            onScrubDeltaSeconds(stepSec)
                        }
                    }
                    DragCommitDirection.NONE,
                    DragCommitDirection.REJECTED_DIAGONAL -> Unit
                }
            }
        )
    }
}

/**
 * Interactive Mobile VOD Hold-and-Slide Temporary Playback Speed Boost modifier (PH-39):
 * - Long-press (320ms inside 12dp slop) on the right-hand video zone temporarily boosts speed.
 * - Horizontal slide adjusts speed across 1.25x..3.0x in 0.25x detents after a 14dp deadband.
 * - Releasing, cancelling, or adding a second finger immediately restores the user's base speed.
 * - Does not consume pointer events during the 320ms wait window so taps, double-taps, vertical
 *   volume drags, and pinch-to-zoom continue working cleanly.
 */
fun Modifier.phoneHoldSpeedGesture(
    enabled: Boolean,
    isEligibleVod: Boolean,
    isPlaying: Boolean,
    isTouchLocked: Boolean,
    isZoomedIn: Boolean,
    hasOpenPanel: Boolean,
    isLandscape: Boolean,
    screenWidthPx: Float,
    screenHeightPx: Float,
    density: Float,
    topSystemGestureInsetPx: Float,
    bottomSystemGestureInsetPx: Float,
    leftSystemGestureInsetPx: Float,
    rightSystemGestureInsetPx: Float,
    videoBoxTopPx: Float = 0f,
    videoBoxBottomPx: Float = screenHeightPx,
    basePlaybackSpeed: Float,
    onBoostStart: () -> Float?,
    onBoostSpeedChange: (Float) -> Unit,
    onBoostEnd: () -> Unit
): Modifier = composed {
    if (!enabled) return@composed this

    val currentIsEligibleVod by rememberUpdatedState(isEligibleVod)
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentIsTouchLocked by rememberUpdatedState(isTouchLocked)
    val currentIsZoomedIn by rememberUpdatedState(isZoomedIn)
    val currentHasOpenPanel by rememberUpdatedState(hasOpenPanel)
    val currentIsLandscape by rememberUpdatedState(isLandscape)
    val currentScreenWidthPx by rememberUpdatedState(screenWidthPx)
    val currentScreenHeightPx by rememberUpdatedState(screenHeightPx)
    val currentDensity by rememberUpdatedState(density)
    val currentTopInsetPx by rememberUpdatedState(topSystemGestureInsetPx)
    val currentBottomInsetPx by rememberUpdatedState(bottomSystemGestureInsetPx)
    val currentLeftInsetPx by rememberUpdatedState(leftSystemGestureInsetPx)
    val currentRightInsetPx by rememberUpdatedState(rightSystemGestureInsetPx)
    val currentVideoBoxTopPx by rememberUpdatedState(videoBoxTopPx)
    val currentVideoBoxBottomPx by rememberUpdatedState(videoBoxBottomPx)
    val currentBaseSpeed by rememberUpdatedState(basePlaybackSpeed)
    val currentOnBoostStart by rememberUpdatedState(onBoostStart)
    val currentOnBoostSpeedChange by rememberUpdatedState(onBoostSpeedChange)
    val currentOnBoostEnd by rememberUpdatedState(onBoostEnd)

    this.pointerInput(enabled) {
        val controller = HoldSpeedGestureController()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!currentIsEligibleVod ||
                !currentIsPlaying ||
                currentIsTouchLocked ||
                currentIsZoomedIn ||
                currentHasOpenPanel
            ) {
                return@awaitEachGesture
            }
            val activeDensity = currentDensity
            if (!GestureZones.isInHoldSpeedZone(
                    touchX = down.position.x,
                    touchY = down.position.y,
                    containerWidthPx = currentScreenWidthPx,
                    containerHeightPx = currentScreenHeightPx,
                    isLandscape = currentIsLandscape,
                    density = activeDensity,
                    videoBoxTopPx = currentVideoBoxTopPx,
                    videoBoxBottomPx = currentVideoBoxBottomPx,
                    topSystemGestureInsetPx = currentTopInsetPx,
                    bottomSystemGestureInsetPx = currentBottomInsetPx,
                    leftSystemGestureInsetPx = currentLeftInsetPx,
                    rightSystemGestureInsetPx = currentRightInsetPx
                )
            ) {
                return@awaitEachGesture
            }

            val pointerId = down.id
            val downPos = down.position
            val slopPx = GestureZones.HOLD_SPEED_SLOP_DP * activeDensity
            var lastX = downPos.x
            val deadlineNs = System.nanoTime() + GestureZones.HOLD_SPEED_ACTIVATION_DELAY_MS * 1_000_000L
            var aborted = false
            var waiting = true

            while (waiting && !aborted) {
                val remainingMs = (deadlineNs - System.nanoTime()) / 1_000_000L
                if (remainingMs <= 0L) {
                    waiting = false
                } else {
                    val event = this.withTimeoutOrNull(remainingMs) {
                        awaitPointerEvent(PointerEventPass.Main)
                    }
                    if (event == null) {
                        waiting = false
                    } else if (event.changes.count { it.pressed } > 1) {
                        aborted = true
                    } else {
                        val tracked = event.changes.firstOrNull { it.id == pointerId }
                        if (tracked == null || !tracked.pressed || tracked.isConsumed) {
                            aborted = true
                        } else {
                            lastX = tracked.position.x
                            val dist = (tracked.position - downPos).getDistance()
                            if (dist > slopPx) {
                                aborted = true
                            }
                        }
                    }
                }
            }

            if (aborted ||
                !currentIsEligibleVod ||
                !currentIsPlaying ||
                currentIsTouchLocked ||
                currentIsZoomedIn ||
                currentHasOpenPanel
            ) {
                return@awaitEachGesture
            }

            val startSpeed = currentOnBoostStart() ?: return@awaitEachGesture
            controller.begin(baseSpeed = currentBaseSpeed, anchorX = lastX)
            var lastEmittedSpeed = startSpeed

            try {
                var holding = true
                while (holding) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val tracked = event.changes.firstOrNull { it.id == pointerId }
                    if (event.changes.count { it.pressed } > 1 ||
                        !currentIsEligibleVod ||
                        !currentIsPlaying ||
                        currentIsTouchLocked ||
                        currentHasOpenPanel
                    ) {
                        tracked?.consume()
                        holding = false
                    } else if (tracked == null || !tracked.pressed) {
                        tracked?.consume()
                        holding = false
                    } else {
                        tracked.consume()
                        val nextSpeed = controller.updateDragX(tracked.position.x, currentDensity)
                        if (abs(nextSpeed - lastEmittedSpeed) >= 0.01f) {
                            lastEmittedSpeed = nextSpeed
                            currentOnBoostSpeedChange(nextSpeed)
                        }
                    }
                }
            } finally {
                controller.reset()
                currentOnBoostEnd()
            }
        }
    }
}

/**
 * 3-state visual level buckets for the Phone Brightness & Volume edge HUDs (PH-22 Stage 2).
 */
enum class BrightnessHudLevel { DIM, MEDIUM, BRIGHT }

enum class VolumeHudLevel { MUTED, LOW, HIGH }

fun resolveBrightnessHudLevel(percent: Int): BrightnessHudLevel = when {
    percent < 30 -> BrightnessHudLevel.DIM
    percent <= 70 -> BrightnessHudLevel.MEDIUM
    else -> BrightnessHudLevel.BRIGHT
}

fun resolveVolumeHudLevel(percent: Int): VolumeHudLevel = when {
    percent <= 0 -> VolumeHudLevel.MUTED
    percent <= 45 -> VolumeHudLevel.LOW
    else -> VolumeHudLevel.HIGH
}

/**
 * Minimalist thin-stroke 3-state Sun icon (`18.dp` Canvas, `1.5.dp` rounded stroke)
 * scaling ray length and luminance across [BrightnessHudLevel.DIM], [BrightnessHudLevel.MEDIUM],
 * and [BrightnessHudLevel.BRIGHT].
 */
@Composable
fun MinimalSunHudIcon(
    level: BrightnessHudLevel,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val rayStartFraction = when (level) {
        BrightnessHudLevel.DIM -> 0.34f
        BrightnessHudLevel.MEDIUM -> 0.33f
        BrightnessHudLevel.BRIGHT -> 0.31f
    }
    val rayEndFraction = when (level) {
        BrightnessHudLevel.DIM -> 0.40f
        BrightnessHudLevel.MEDIUM -> 0.44f
        BrightnessHudLevel.BRIGHT -> 0.48f
    }
    val rayAlpha = when (level) {
        BrightnessHudLevel.DIM -> 0.48f
        BrightnessHudLevel.MEDIUM -> 0.82f
        BrightnessHudLevel.BRIGHT -> 1.0f
    }
    val coreAlpha = when (level) {
        BrightnessHudLevel.DIM -> 0.78f
        BrightnessHudLevel.MEDIUM -> 0.94f
        BrightnessHudLevel.BRIGHT -> 1.0f
    }

    Canvas(
        modifier = modifier
            .size(18.dp)
            .semantics { contentDescription = "Brightness" }
    ) {
        val strokePx = 1.5.dp.toPx()
        val dim = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val coreRadius = dim * 0.19f

        drawCircle(
            color = tint.copy(alpha = coreAlpha),
            radius = coreRadius,
            center = center,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )

        val rayColor = tint.copy(alpha = rayAlpha)
        val innerR = dim * rayStartFraction
        val outerR = dim * rayEndFraction
        for (i in 0 until 8) {
            val angleRad = (i * 45.0) * (PI / 180.0)
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()
            drawLine(
                color = rayColor,
                start = Offset(center.x + innerR * cosA, center.y + innerR * sinA),
                end = Offset(center.x + outerR * cosA, center.y + outerR * sinA),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Minimalist thin-stroke 3-state Volume icon (`18.dp` Canvas, `1.5.dp` rounded stroke)
 * showing a diagonal mute slash ([VolumeHudLevel.MUTED]), single acoustic arc ([VolumeHudLevel.LOW]),
 * or nested dual acoustic arcs ([VolumeHudLevel.HIGH]).
 */
@Composable
fun MinimalVolumeHudIcon(
    level: VolumeHudLevel,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .size(18.dp)
            .semantics { contentDescription = "Volume" }
    ) {
        val strokePx = 1.5.dp.toPx()
        val w = size.width
        val h = size.height
        val speakerAlpha = if (level == VolumeHudLevel.MUTED) 0.65f else 1.0f
        val strokeStyle = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        // Clean speaker cone outline
        val speakerPath = Path().apply {
            moveTo(w * 0.12f, h * 0.38f)
            lineTo(w * 0.28f, h * 0.38f)
            lineTo(w * 0.48f, h * 0.22f)
            lineTo(w * 0.48f, h * 0.78f)
            lineTo(w * 0.28f, h * 0.62f)
            lineTo(w * 0.12f, h * 0.62f)
            close()
        }
        drawPath(
            path = speakerPath,
            color = tint.copy(alpha = speakerAlpha),
            style = strokeStyle
        )

        when (level) {
            VolumeHudLevel.MUTED -> {
                drawLine(
                    color = tint.copy(alpha = 0.90f),
                    start = Offset(w * 0.62f, h * 0.36f),
                    end = Offset(w * 0.88f, h * 0.64f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint.copy(alpha = 0.90f),
                    start = Offset(w * 0.88f, h * 0.36f),
                    end = Offset(w * 0.62f, h * 0.64f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
            VolumeHudLevel.LOW -> {
                val r1 = w * 0.18f
                drawArc(
                    color = tint,
                    startAngle = -44f,
                    sweepAngle = 88f,
                    useCenter = false,
                    topLeft = Offset(w * 0.50f - r1, h * 0.50f - r1),
                    size = Size(r1 * 2f, r1 * 2f),
                    style = strokeStyle
                )
            }
            VolumeHudLevel.HIGH -> {
                val r1 = w * 0.17f
                drawArc(
                    color = tint,
                    startAngle = -42f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(w * 0.50f - r1, h * 0.50f - r1),
                    size = Size(r1 * 2f, r1 * 2f),
                    style = strokeStyle
                )
                val r2 = w * 0.32f
                drawArc(
                    color = tint,
                    startAngle = -46f,
                    sweepAngle = 92f,
                    useCenter = false,
                    topLeft = Offset(w * 0.52f - r2, h * 0.50f - r2),
                    size = Size(r2 * 2f, r2 * 2f),
                    style = strokeStyle
                )
            }
        }
    }
}

/**
 * Slim 36.dp-wide floating frosted vertical level bar HUD (%) for Phone Brightness (Left edge)
 * and Volume (Right edge) with tabular numerals, animated track fill, and 0/50/100 milestone haptics
 * (PH-22 Stage 2 / ADR-016).
 */
@Composable
fun PhoneEdgeLevelBarHud(
    visible: Boolean,
    icon: ImageVector,
    label: String,
    progressFraction: Float,
    isLeftEdge: Boolean,
    isMuted: Boolean = false,
    customIcon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val clampedFraction = progressFraction.coerceIn(0f, 1f)
    val currentPercent = (clampedFraction * 100f).roundToInt()
    var lastObservedPercent by remember { mutableIntStateOf(-1) }

    LaunchedEffect(visible, currentPercent) {
        if (!visible) {
            lastObservedPercent = -1
        } else {
            if (lastObservedPercent != -1 &&
                currentPercent != lastObservedPercent &&
                (currentPercent == 0 || currentPercent == 50 || currentPercent == 100)
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastObservedPercent = currentPercent
        }
    }

    val animatedFraction by animateFloatAsState(
        targetValue = clampedFraction,
        animationSpec = tween(durationMillis = 85),
        label = "phone_edge_level_fraction"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(110)),
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        Surface(
            color = Color(0x8C0C1018),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                width = 0.5.dp,
                color = Color.White.copy(alpha = 0.14f)
            ),
            shadowElevation = 0.dp,
            modifier = Modifier.widthIn(min = 36.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
            ) {
                if (customIcon != null) {
                    customIcon()
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (isLeftEdge) "Brightness" else "Volume",
                        tint = if (isMuted) Color.White.copy(alpha = 0.65f) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Slim 4.dp x 96.dp vertical level track
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(96.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val fillModifier = if (isMuted) {
                        Modifier.background(Color.White.copy(alpha = 0.35f))
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(Champagne, AmberGold)
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedFraction)
                            .clip(RoundedCornerShape(2.dp))
                            .then(fillModifier)
                    )
                }

                Text(
                    text = label,
                    color = if (isMuted) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.92f),
                    style = TextStyle(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 600ms Long-Press Touch Lock Capsule for Phone (ADR-016):
 * - When locked, tapping anywhere shows ONLY this lock pill for 3s while controls stay hidden.
 * - Requires a 600ms press-and-hold to unlock on touch, PLUS exposes a TalkBack semantic click
 *   action ("Unlock controls") for accessibility and automated tests.
 * - Preserves `testTag("player_unlock_touch_button")`.
 */
@Composable
fun PhoneTouchLockOverlay(
    visible: Boolean,
    onUnlockControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val latestOnUnlock by rememberUpdatedState(onUnlockControls)
    var holdProgress by remember { mutableStateOf(0f) }
    var isPressing by remember { mutableStateOf(false) }

    LaunchedEffect(isPressing) {
        if (!isPressing) {
            holdProgress = 0f
            return@LaunchedEffect
        }
        val stepMs = 30L
        val totalMs = GestureZones.TOUCH_LOCK_HOLD_DURATION_MS
        var elapsed = 0L
        while (isPressing && elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            holdProgress = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        }
        if (isPressing && elapsed >= totalMs) {
            isPressing = false
            holdProgress = 0f
            latestOnUnlock()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .displayCutoutPadding()
            .padding(20.dp)
    ) {
        Surface(
            color = Color(0xD9080E18),
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 1.2.dp,
                color = if (isPressing) AmberGold else Color.White.copy(alpha = 0.32f)
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .heightIn(min = 48.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isPressing = true
                            try {
                                awaitRelease()
                            } finally {
                                isPressing = false
                            }
                        }
                    )
                }
                .semantics {
                    contentDescription = "Unlock controls"
                    onClick(label = "Unlock controls") {
                        latestOnUnlock()
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction("Unlock controls") {
                            latestOnUnlock()
                            true
                        }
                    )
                }
                .testTag("player_unlock_touch_button")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Unlock controls",
                        tint = AmberGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isPressing) "Hold to Unlock…" else "Screen Locked • Hold 0.6s to Unlock",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (isPressing || holdProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { holdProgress },
                        color = AmberGold,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier
                            .width(180.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

/**
 * Top vertical gradient scrim (`Color.Black.copy(alpha = 0.52f) -> Color.Transparent`)
 * rendered behind the Phone player top bar so HUD controls remain readable over bright video frames.
 */
@Composable
fun PhonePlayerTopScrim(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.52f),
                        Color.Transparent
                    )
                )
            )
            .testTag("phone_player_top_scrim")
    )
}

/**
 * Bottom vertical gradient scrim (`Color.Transparent -> Color.Black.copy(alpha = 0.58f)`)
 * rendered behind the Phone player bottom bar so HUD controls remain readable over bright video frames.
 */
@Composable
fun PhonePlayerBottomScrim(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.58f)
                    )
                )
            )
            .testTag("phone_player_bottom_scrim")
    )
}

/**
 * Compact max-4-chip + trailing More/Settings bottom action bar for the Phone player (PH-13 Phase 2 / T-049):
 * - No horizontal scrolling overflow and zero right-edge clipping in portrait.
 * - Minimum 48dp touch target height on every chip/button.
 * - Restrained gold semantics: resting chips use neutral dark glass (`Color.White.copy(alpha = 0.12f)`)
 *   with white icon/text; [AmberGold] is used ONLY when a feature is genuinely engaged
 *   (e.g., Subtitles ON, Playback Speed != 1.0x, active Sleep timer dot on More button).
 * - Preserves all required primary chip `testTag`s.
 */
@Composable
fun PhonePlayerBottomActionBar(
    chips: List<PhoneBottomChip>,
    isSubtitlesActive: Boolean,
    subtitlesBadgeCode: String?,
    playbackSpeed: Float,
    isSleepTimerActive: Boolean,
    episodeCount: Int,
    alternateFeedCount: Int,
    onOpenSubtitles: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenCatchup: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenSpeedOrSettings: () -> Unit,
    onEngageTouchLock: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("phone_player_bottom_action_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            chips.take(4).forEach { chip ->
                when (chip) {
                    PhoneBottomChip.QUALITY -> {
                        val count = alternateFeedCount.coerceAtLeast(1)
                        PhoneBottomActionChip(
                            icon = Icons.Default.Bolt,
                            label = "Sources ($count)",
                            isActive = false, // Never highlight resting Sources button in gold
                            onClick = onOpenQuality,
                            modifier = Modifier.testTag("player_feed_switcher_button")
                        )
                    }
                    PhoneBottomChip.CATCHUP -> {
                        PhoneBottomActionChip(
                            icon = Icons.Default.History,
                            label = "Catchup",
                            isActive = false,
                            onClick = onOpenCatchup,
                            modifier = Modifier.testTag("player_catchup_button")
                        )
                    }
                    PhoneBottomChip.EPISODES -> {
                        val label = if (episodeCount > 0) "Episodes ($episodeCount)" else "Episodes"
                        PhoneBottomActionChip(
                            icon = Icons.Default.Tv,
                            label = label,
                            isActive = false,
                            onClick = onOpenEpisodes,
                            modifier = Modifier.testTag("phone_player_episodes_button")
                        )
                    }
                    PhoneBottomChip.SUBTITLES -> {
                        val subLabel = when {
                            !subtitlesBadgeCode.isNullOrBlank() -> "CC (${subtitlesBadgeCode.uppercase()})"
                            isSubtitlesActive -> "Subtitles"
                            else -> "Subtitles"
                        }
                        PhoneBottomActionChip(
                            icon = Icons.Default.ClosedCaption,
                            label = subLabel,
                            isActive = isSubtitlesActive,
                            onClick = onOpenSubtitles,
                            modifier = Modifier.testTag("player_subtitle_tracks")
                        )
                    }
                    PhoneBottomChip.AUDIO -> {
                        PhoneBottomActionChip(
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            label = "Audio",
                            isActive = false,
                            onClick = onOpenAudio,
                            modifier = Modifier.testTag("player_audio_tracks")
                        )
                    }
                    PhoneBottomChip.SPEED -> {
                        val speedActive = playbackSpeed != 1.0f
                        val speedLabel = if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x"
                        PhoneBottomActionChip(
                            icon = Icons.Default.Speed,
                            label = speedLabel,
                            isActive = speedActive,
                            onClick = onOpenSpeedOrSettings,
                            modifier = Modifier.testTag("player_speed_button")
                        )
                    }
                    PhoneBottomChip.LOCK -> {
                        PhoneBottomActionChip(
                            icon = Icons.Default.Lock,
                            label = "Lock",
                            isActive = false,
                            onClick = onEngageTouchLock,
                            modifier = Modifier.testTag("player_touch_lock_button")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Trailing More / Settings icon button (minimum 48dp touch target, gold dot when Sleep timer active)
        Surface(
            color = Color(0x520B0E14),
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 0.75.dp,
                color = if (isSleepTimerActive) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenSettings)
                .testTag("player_settings_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.MoreHoriz,
                    contentDescription = "Player settings",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                if (isSleepTimerActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp)
                            .size(6.dp)
                            .background(AmberGold, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneBottomActionChip(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentTint = if (isActive) AmberGold else Color.White
    Surface(
        color = if (isActive) AmberGold.copy(alpha = 0.16f) else Color(0x520B0E14),
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = contentTint,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Obsidian Glass & Amber Gold floating HUD pill displayed at top-center during an active
 * Mobile VOD Hold-and-Slide Temporary Playback Speed Boost (PH-39).
 */
@Composable
fun PhoneHoldSpeedBoostPill(
    speed: Float,
    modifier: Modifier = Modifier
) {
    val initialSpeed = remember { speed }
    var showSlideHint by remember { mutableStateOf(true) }
    LaunchedEffect(speed) {
        if (abs(speed - initialSpeed) >= 0.01f) {
            showSlideHint = false
        }
    }
    LaunchedEffect(Unit) {
        delay(1_200L)
        showSlideHint = false
    }

    val pulseTransition = rememberInfiniteTransition(label = "hold_speed_chevron_pulse")
    val chevronAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hold_speed_chevron_alpha"
    )

    val progressFraction = (
        (speed - GestureZones.HOLD_SPEED_MIN) /
            (GestureZones.HOLD_SPEED_MAX - GestureZones.HOLD_SPEED_MIN)
        ).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        animationSpec = tween(durationMillis = 90),
        label = "hold_speed_progress"
    )

    Surface(
        color = Color(0xCC0C1018),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(0.8.dp, AmberGold.copy(alpha = 0.55f)),
        shadowElevation = 10.dp,
        modifier = modifier.testTag("phone_hold_speed_boost_pill")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Fast-forward speed boost",
                    tint = AmberGold.copy(alpha = chevronAlpha),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = formatHoldSpeedLabel(speed),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress.coerceAtLeast(0.08f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(AmberGold)
                )
            }

            AnimatedVisibility(
                visible = showSlideHint,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(220))
            ) {
                Text(
                    text = "← Slide →",
                    color = Champagne.copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}


