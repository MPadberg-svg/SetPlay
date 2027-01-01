package com.example.ui.player.phone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.core.PlayerTrackManager
import com.example.ui.player.AspectRatioMode
import com.example.ui.theme.AmberGold
import kotlin.math.roundToInt

/**
 * Single Phone Player overlay panel destination (PH-13 Phase 2 / T-049).
 * Replaces the 8 legacy independent boolean sheet flags in `PlayerScreen.kt`.
 */
enum class PhonePanel {
    NONE,
    CHANNELS,
    EPISODES,
    SUBTITLES,
    AUDIO,
    QUALITY,
    CATCHUP,
    SETTINGS
}

/**
 * Strict 3-step Back priority for the Phone Player:
 * 1. Close active panel (`CLOSE_PANEL`)
 * 2. Hide visible HUD controls (`HIDE_CONTROLS`)
 * 3. Exit fullscreen player / minimize to mini-player (`EXIT_PLAYER`)
 */
enum class PhoneBackAction {
    CLOSE_PANEL,
    HIDE_CONTROLS,
    EXIT_PLAYER
}

/**
 * Primary bottom-bar action chips on Phone (maximum 4 primary chips excluding trailing More/Settings).
 */
enum class PhoneBottomChip {
    QUALITY,
    CATCHUP,
    EPISODES,
    SUBTITLES,
    AUDIO,
    SPEED,
    LOCK
}

/**
 * Pure JVM helper enforcing exact 3-step Phone back priority: panel -> controls -> exit.
 */
fun resolvePhoneBackAction(
    activePanel: PhonePanel,
    isControlsVisible: Boolean
): PhoneBackAction = when {
    activePanel != PhonePanel.NONE -> PhoneBackAction.CLOSE_PANEL
    isControlsVisible -> PhoneBackAction.HIDE_CONTROLS
    else -> PhoneBackAction.EXIT_PLAYER
}

/**
 * Pure JVM helper computing the landscape right-side panel width in dp:
 * `(screenWidthDp * 0.42f).roundToInt().coerceIn(360, 400)`.
 */
fun resolvePhoneLandscapePanelWidthDp(screenWidthDp: Int): Int =
    (screenWidthDp * 0.42f).roundToInt().coerceIn(360, 400)

/**
 * Pure JVM helper returning at most 4 primary bottom-bar chips (excluding More/Settings):
 * - Live TV: `QUALITY` (only if `alternateFeedCount > 1`), `CATCHUP` (only if `hasCatchupArchive`),
 *   `AUDIO` (only if `audioTrackCount > 1`), `LOCK`.
 * - Series: `EPISODES` (only if `hasEpisodes`), `SUBTITLES`, `AUDIO` (only if `audioTrackCount > 1`), `LOCK`.
 * - Movie: `SUBTITLES`, `AUDIO` (only if `audioTrackCount > 1`), `SPEED`, `LOCK`.
 */
fun resolvePhoneBottomChips(
    isLive: Boolean,
    isSeries: Boolean,
    hasEpisodes: Boolean,
    audioTrackCount: Int,
    alternateFeedCount: Int,
    hasCatchupArchive: Boolean
): List<PhoneBottomChip> {
    val chips = mutableListOf<PhoneBottomChip>()
    if (isLive) {
        if (alternateFeedCount > 1) {
            chips += PhoneBottomChip.QUALITY
        }
        if (hasCatchupArchive) {
            chips += PhoneBottomChip.CATCHUP
        }
        if (audioTrackCount > 1) {
            chips += PhoneBottomChip.AUDIO
        }
        chips += PhoneBottomChip.LOCK
    } else if (isSeries) {
        if (hasEpisodes) {
            chips += PhoneBottomChip.EPISODES
        }
        chips += PhoneBottomChip.SUBTITLES
        if (audioTrackCount > 1) {
            chips += PhoneBottomChip.AUDIO
        }
        chips += PhoneBottomChip.LOCK
    } else {
        chips += PhoneBottomChip.SUBTITLES
        if (audioTrackCount > 1) {
            chips += PhoneBottomChip.AUDIO
        }
        chips += PhoneBottomChip.SPEED
        chips += PhoneBottomChip.LOCK
    }
    return chips.take(4)
}

/**
 * Orientation-aware floating translucent Phone overlay panel container (PH-22 Stage 1 / T-079):
 * - Uses smooth 200ms ease-out `AnimatedVisibility` transitions while retaining the last non-NONE
 *   title during exit so the panel never flashes empty.
 * - Landscape: subtle directional scrim (transparent left -> 16% black right) with a detached
 *   floating translucent glass card (`Color(0xB80E121A)` + vertical luminance sheen, 12.dp edge
 *   inset, `RoundedCornerShape(20.dp)` clipped before background, `0.75.dp` hairline border,
 *   width `360..400dp`).
 * - Portrait: 24% scrim with docked translucent sheet (`Color(0xCC0E121A)`, `RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)`,
 *   centered `32.dp x 4.dp` drag-handle pill, `0.75.dp` rim, max height 62%).
 */
@Composable
fun PhonePanelHost(
    activePanel: PhonePanel,
    isLandscape: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val isVisible = activePanel != PhonePanel.NONE
    var retainedTitle by remember { mutableStateOf(title) }
    if (isVisible && title.isNotBlank()) {
        retainedTitle = title
    }

    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize()
    ) {
        val animScope = this
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .testTag("phone_panel_host")
        ) {
            val maxWidthDp = maxWidth.value.roundToInt().coerceAtLeast(320)
            val maxHeightDp = maxHeight.value.roundToInt().coerceAtLeast(320)

            // Full-screen dismissible scrim (no ripple)
            val scrimModifier = if (isLandscape) {
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.58f)
                            )
                        )
                    )
            } else {
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.24f))
            }
            Box(
                modifier = scrimModifier
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("phone_panel_scrim")
            )

            if (isLandscape) {
                val panelWidthDp = resolvePhoneLandscapePanelWidthDp(maxWidthDp).dp
                val floatingShape = RoundedCornerShape(20.dp)
                val panelEnterExitModifier = with(animScope) {
                    Modifier.animateEnterExit(
                        enter = slideInHorizontally(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            initialOffsetX = { fullWidth -> (fullWidth * 0.45f).roundToInt() }
                        ) + fadeIn(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                        exit = slideOutHorizontally(
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> (fullWidth * 0.45f).roundToInt() }
                        ) + fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .then(panelEnterExitModifier)
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(12.dp)
                        .width(panelWidthDp)
                        .fillMaxHeight()
                        .clip(floatingShape)
                        .background(Color(0xB80E121A))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.06f),
                                    Color.Transparent
                                )
                            )
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = floatingShape
                        )
                        .clickable(
                            interactionSource = panelInteraction,
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("phone_landscape_right_panel")
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PhonePanelHeaderRow(
                            title = retainedTitle,
                            onDismiss = onDismiss
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        content()
                    }
                }
            } else {
                val maxSheetHeightDp = (maxHeightDp * 0.62f).dp
                val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                val sheetEnterExitModifier = with(animScope) {
                    Modifier.animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            initialOffsetY = { fullHeight -> (fullHeight * 0.45f).roundToInt() }
                        ) + fadeIn(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                        exit = slideOutVertically(
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            targetOffsetY = { fullHeight -> (fullHeight * 0.45f).roundToInt() }
                        ) + fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .then(sheetEnterExitModifier)
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeightDp)
                        .clip(sheetShape)
                        .background(Color(0xCC0E121A))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.06f),
                                    Color.Transparent
                                )
                            )
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = sheetShape
                        )
                        .clickable(
                            interactionSource = panelInteraction,
                            indication = null,
                            onClick = {}
                        )
                        .navigationBarsPadding()
                        .testTag("phone_portrait_bottom_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 6.dp)
                                .width(32.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White.copy(alpha = 0.24f))
                        )
                        PhonePanelHeaderRow(
                            title = retainedTitle,
                            onDismiss = onDismiss
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonePanelHeaderRow(
    title: String,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(48.dp)
                .testTag("phone_panel_close_button")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}

/**
 * Unified Phone Player Settings Panel (`PhonePanel.SETTINGS`) combining secondary controls
 * in equal-width segmented tracks with >=48dp touch targets and zero horizontal overflow:
 * - Playback Speed (VOD only): 2 equal-width rows of 3 (`0.5x | 0.75x | 1x` and `1.25x | 1.5x | 2x`) (`testTag("player_speed_button")`)
 * - Sleep Timer: 2 equal-width rows of 3 (`Off | 15m | 30m` and `45m | 60m | 90m`) (`testTag("player_sleep_timer_button")`)
 * - Aspect Ratio: 1 full-width segmented row (`Fit | Fill | 16:9 | Zoom`) (`testTag("player_aspect_ratio_button")`)
 * - Screen Rotation: frameless translucent row (`Auto-Rotate` / `Rotation Locked`) (`testTag("player_rotate_button")`)
 */
@Composable
fun PhoneSettingsPanel(
    isLive: Boolean,
    playbackSpeed: Float,
    sleepTimerRemainingMinutes: Int?,
    aspectRatioMode: AspectRatioMode,
    isLandscapeLocked: Boolean = false,
    isAutoRotateEnabled: Boolean = !isLandscapeLocked,
    onSelectPlaybackSpeed: (Float) -> Unit,
    onSelectSleepTimerMinutes: (Int?) -> Unit,
    onSelectAspectRatio: (AspectRatioMode) -> Unit,
    onToggleOrientation: () -> Unit,
    onActivateTouchLock: () -> Unit = {},
    audioSyncOffsetMs: Int = 0,
    onAdjustAudioSyncOffset: (Int) -> Unit = {},
    onResetAudioSyncOffset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Kept as optional defaulted parameter for call-site compatibility (Touch Lock lives on bottom bar)
    @Suppress("UNUSED_EXPRESSION")
    onActivateTouchLock

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Playback Speed (VOD only) — 2 equal-width rows of 3
        if (!isLive) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_speed_button"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhoneSettingsSectionLabel(
                    icon = Icons.Default.Speed,
                    title = "Playback speed",
                    activeValueLabel = if (playbackSpeed != 1.0f) formatSpeedChipLabel(playbackSpeed) else null
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PhoneSegmentedPillRow(
                        items = listOf(0.5f, 0.75f, 1.0f),
                        selectedItem = playbackSpeed,
                        labelOf = ::formatSpeedChipLabel,
                        onSelect = onSelectPlaybackSpeed
                    )
                    PhoneSegmentedPillRow(
                        items = listOf(1.25f, 1.5f, 2.0f),
                        selectedItem = playbackSpeed,
                        labelOf = ::formatSpeedChipLabel,
                        onSelect = onSelectPlaybackSpeed
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
        }

        // 2. Sleep Timer — 2 equal-width rows of 3 (zero right-edge clipping)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_sleep_timer_button"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhoneSettingsSectionLabel(
                icon = Icons.Default.Bedtime,
                title = "Sleep timer",
                activeValueLabel = sleepTimerRemainingMinutes?.let { "${it}m remaining" }
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PhoneSegmentedPillRow(
                    items = listOf<Int?>(null, 15, 30),
                    selectedItem = sleepTimerRemainingMinutes,
                    labelOf = { mins -> if (mins == null) "Off" else "${mins}m" },
                    onSelect = onSelectSleepTimerMinutes
                )
                PhoneSegmentedPillRow(
                    items = listOf<Int?>(45, 60, 90),
                    selectedItem = sleepTimerRemainingMinutes,
                    labelOf = { mins -> if (mins == null) "Off" else "${mins}m" },
                    onSelect = onSelectSleepTimerMinutes
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

        // 3. Aspect Ratio — single full-width equal-width segmented pill track
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_aspect_ratio_button"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhoneSettingsSectionLabel(
                icon = Icons.Default.AspectRatio,
                title = "Aspect ratio",
                activeValueLabel = null
            )
            val modes = listOf(
                AspectRatioMode.FIT,
                AspectRatioMode.FILL,
                AspectRatioMode.RATIO_16_9,
                AspectRatioMode.ZOOM
            )
            PhoneSegmentedPillRow(
                items = modes,
                selectedItem = aspectRatioMode,
                labelOf = { mode ->
                    when (mode) {
                        AspectRatioMode.FIT -> "Fit"
                        AspectRatioMode.FILL -> "Fill"
                        AspectRatioMode.RATIO_16_9 -> "16:9"
                        AspectRatioMode.ZOOM -> "Zoom"
                    }
                },
                onSelect = onSelectAspectRatio
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

        // 3b. Real-time Audio Sync Offset (-500ms..+500ms in 50ms steps)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_audio_sync_controls"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhoneSettingsSectionLabel(
                icon = Icons.Default.GraphicEq,
                title = "Audio sync",
                activeValueLabel = if (audioSyncOffsetMs != 0) {
                    PlayerTrackManager.formatAudioSyncOffsetLabel(audioSyncOffsetMs)
                } else {
                    null
                }
            )
            val isNonZero = audioSyncOffsetMs != 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhoneAudioSyncChip(
                    label = "-50ms",
                    highlighted = false,
                    onClick = { onAdjustAudioSyncOffset(-PlayerTrackManager.AUDIO_SYNC_OFFSET_STEP_MS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("phone_audio_sync_decrease")
                )
                PhoneAudioSyncChip(
                    label = PlayerTrackManager.formatAudioSyncOffsetLabel(audioSyncOffsetMs),
                    highlighted = isNonZero,
                    onClick = { if (isNonZero) onResetAudioSyncOffset() },
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("phone_audio_sync_value")
                )
                PhoneAudioSyncChip(
                    label = "+50ms",
                    highlighted = false,
                    onClick = { onAdjustAudioSyncOffset(PlayerTrackManager.AUDIO_SYNC_OFFSET_STEP_MS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("phone_audio_sync_increase")
                )
                if (isNonZero) {
                    PhoneAudioSyncChip(
                        label = "Reset",
                        highlighted = false,
                        onClick = onResetAudioSyncOffset,
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("phone_audio_sync_reset")
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

        // 4. Screen Rotation toggle row (clean frameless translucent style)
        PhoneSettingsActionRow(
            icon = Icons.Default.ScreenRotation,
            title = if (isAutoRotateEnabled) "Auto-Rotate" else "Rotation Locked",
            subtitle = if (isAutoRotateEnabled) {
                "Active · tap to lock current orientation"
            } else {
                "Locked · tap to re-enable auto-rotate"
            },
            isActive = isAutoRotateEnabled,
            onClick = onToggleOrientation,
            modifier = Modifier.testTag("player_rotate_button")
        )

        Spacer(modifier = Modifier.height(6.dp))
    }
}

private fun formatSpeedChipLabel(speed: Float): String = when (speed) {
    1.0f -> "1x"
    2.0f -> "2x"
    else -> "${speed}x"
}

@Composable
private fun PhoneAudioSyncChip(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(
                if (highlighted) AmberGold.copy(alpha = 0.18f) else Color.Transparent
            )
            .border(
                width = if (highlighted) 1.dp else 0.dp,
                color = if (highlighted) AmberGold.copy(alpha = 0.72f) else Color.Transparent,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (highlighted) AmberGold else Color.White.copy(alpha = 0.85f),
            fontSize = 12.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PhoneSettingsSectionLabel(
    icon: ImageVector,
    title: String,
    activeValueLabel: String?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
        if (!activeValueLabel.isNullOrBlank()) {
            Text(
                text = activeValueLabel,
                color = AmberGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun <T> PhoneSegmentedPillRow(
    items: List<T>,
    selectedItem: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.10f),
                shape = trackShape
            )
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = item == selectedItem
            val pillShape = RoundedCornerShape(9.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(pillShape)
                    .background(if (selected) AmberGold.copy(alpha = 0.20f) else Color.Transparent)
                    .then(
                        if (selected) {
                            Modifier.border(
                                width = 0.75.dp,
                                color = AmberGold.copy(alpha = 0.70f),
                                shape = pillShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(item) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelOf(item),
                    color = if (selected) AmberGold else Color.White.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PhoneSettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(rowShape)
            .background(if (isActive) AmberGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
            .then(
                if (isActive) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = AmberGold.copy(alpha = 0.55f),
                        shape = rowShape
                    )
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (isActive) AmberGold else Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isActive) AmberGold else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isActive) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Active",
                tint = AmberGold,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
