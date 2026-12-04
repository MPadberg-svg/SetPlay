package com.example.ui.player.phone

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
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
    onScrubFinished: () -> Unit
): Modifier {
    if (!enabled) return this
    return this.pointerInput(
        isTouchLocked,
        isZoomedIn,
        isLive,
        isLandscape,
        screenWidthPx,
        screenHeightPx,
        density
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
                startZone = if (isTouchLocked || isZoomedIn) {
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
                if (isTouchLocked || isZoomedIn || startZone == PhoneGestureZone.DEAD_ZONE) {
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
 * Edge-anchored vertical level bar HUD (%) for Phone Brightness (Left edge) and Volume (Right edge)
 * that fades out after drag release (ADR-016).
 */
@Composable
fun PhoneEdgeLevelBarHud(
    visible: Boolean,
    icon: ImageVector,
    label: String,
    progressFraction: Float,
    isLeftEdge: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(220)),
        modifier = modifier
    ) {
        Surface(
            color = Color(0xD90A101A),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.22f)
            ),
            shadowElevation = 10.dp
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (isLeftEdge) "Brightness" else "Volume",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )

                // Vertical level bar
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(progressFraction.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(4.dp))
                            .background(Champagne)
                    )
                }

                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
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
 * Top vertical gradient scrim (`Color.Black.copy(alpha = 0.65f) -> Color.Transparent`)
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
                        Color.Black.copy(alpha = 0.65f),
                        Color.Transparent
                    )
                )
            )
            .testTag("phone_player_top_scrim")
    )
}

/**
 * Bottom vertical gradient scrim (`Color.Transparent -> Color.Black.copy(alpha = 0.75f)`)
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
                        Color.Black.copy(alpha = 0.75f)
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
                            label = "Quality ($count)",
                            isActive = false, // Never highlight resting Quality button in gold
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
                            icon = Icons.Default.LockOpen,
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
            color = Color.White.copy(alpha = 0.12f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 1.dp,
                color = if (isSleepTimerActive) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f)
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
        color = if (isActive) AmberGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f)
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

