package com.example.ui.player.phone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Orientation-aware Phone overlay panel container (PH-13 Phase 2 / T-049):
 * - When `activePanel == PhonePanel.NONE`, renders nothing.
 * - Renders a full-screen dismissible scrim (`Color.Black.copy(alpha = 0.42f)`, clickable without ripple).
 * - Landscape: right-side panel (`Alignment.CenterEnd`, width `360..400dp`, `fillMaxHeight()`,
 *   dark translucent surface `Color(0xF0111318)` with 1.dp left border `Color.White.copy(alpha = 0.12f)`,
 *   `displayCutoutPadding()` and `navigationBarsPadding()`) keeping video visible on the left.
 * - Portrait: docked bottom panel (`Alignment.BottomCenter`, `fillMaxWidth()`,
 *   `heightIn(max = (maxHeightDp * 0.62f).dp)`, `RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)`,
 *   `navigationBarsPadding()`).
 * - Includes a clean header row (`title` + 48dp Close `IconButton` with `contentDescription = "Close"`).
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
    if (activePanel == PhonePanel.NONE) return

    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("phone_panel_host")
    ) {
        val maxWidthDp = maxWidth.value.roundToInt().coerceAtLeast(320)
        val maxHeightDp = maxHeight.value.roundToInt().coerceAtLeast(320)

        // Full-screen dismissible scrim (no ripple)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("phone_panel_scrim")
        )

        if (isLandscape) {
            val panelWidthDp = resolvePhoneLandscapePanelWidthDp(maxWidthDp).dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(panelWidthDp)
                    .fillMaxHeight()
                    .background(Color(0xF0111318))
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                    )
                    .clickable(
                        interactionSource = panelInteraction,
                        indication = null,
                        onClick = {}
                    )
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("phone_landscape_right_panel")
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    PhonePanelHeaderRow(
                        title = title,
                        onDismiss = onDismiss
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    content()
                }
            }
        } else {
            val maxSheetHeightDp = (maxHeightDp * 0.62f).dp
            Surface(
                color = Color(0xF0111318),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeightDp)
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
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    PhonePanelHeaderRow(
                        title = title,
                        onDismiss = onDismiss
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    content()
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
 * cleanly in a single scrollable Column with >=48dp minimum touch targets and restrained gold semantics:
 * - Playback Speed (VOD only): 0.5x, 0.75x, 1x, 1.25x, 1.5x, 2x (`testTag("player_speed_button")`)
 * - Sleep Timer: Off, 15m, 30m, 45m, 60m, 90m + active remaining readout (`testTag("player_sleep_timer_button")`)
 * - Aspect Ratio: Fit, Fill, 16:9, Zoom (`testTag("player_aspect_ratio_button")`)
 * - Screen Rotation: Lock Landscape / Auto Rotate (`testTag("player_rotate_button")`)
 * - Touch Lock: "Lock screen controls" (`testTag("player_touch_lock_button")`)
 */
@Composable
fun PhoneSettingsPanel(
    isLive: Boolean,
    playbackSpeed: Float,
    sleepTimerRemainingMinutes: Int?,
    aspectRatioMode: AspectRatioMode,
    isLandscapeLocked: Boolean,
    onSelectPlaybackSpeed: (Float) -> Unit,
    onSelectSleepTimerMinutes: (Int?) -> Unit,
    onSelectAspectRatio: (AspectRatioMode) -> Unit,
    onToggleOrientation: () -> Unit,
    onActivateTouchLock: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Playback Speed (VOD only)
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
                    activeValueLabel = if (playbackSpeed != 1.0f) "${formatSpeedChipLabel(playbackSpeed)}" else null
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    speeds.forEach { speed ->
                        val isSelected = playbackSpeed == speed
                        PhoneSettingsChoiceChip(
                            label = formatSpeedChipLabel(speed),
                            selected = isSelected,
                            onClick = { onSelectPlaybackSpeed(speed) }
                        )
                    }
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        }

        // 2. Sleep Timer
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val sleepOptions = listOf<Int?>(null, 15, 30, 45, 60, 90)
                sleepOptions.forEach { mins ->
                    val isSelected = sleepTimerRemainingMinutes == mins
                    PhoneSettingsChoiceChip(
                        label = if (mins == null) "Off" else "${mins}m",
                        selected = isSelected,
                        onClick = { onSelectSleepTimerMinutes(mins) }
                    )
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        // 3. Aspect Ratio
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = listOf(
                    AspectRatioMode.FIT to "Fit",
                    AspectRatioMode.FILL to "Fill",
                    AspectRatioMode.RATIO_16_9 to "16:9",
                    AspectRatioMode.ZOOM to "Zoom"
                )
                modes.forEach { (mode, label) ->
                    val isSelected = aspectRatioMode == mode
                    PhoneSettingsChoiceChip(
                        label = label,
                        selected = isSelected,
                        onClick = { onSelectAspectRatio(mode) }
                    )
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        // 4. Screen Rotation toggle row
        PhoneSettingsActionRow(
            icon = Icons.Default.ScreenRotation,
            title = if (isLandscapeLocked) "Lock Landscape" else "Auto Rotate",
            subtitle = if (isLandscapeLocked) "Locked to landscape orientation" else "Tap to lock landscape orientation",
            isActive = isLandscapeLocked,
            onClick = onToggleOrientation,
            modifier = Modifier.testTag("player_rotate_button")
        )

        // 5. Touch Lock action row
        PhoneSettingsActionRow(
            icon = Icons.Default.LockOpen,
            title = "Lock screen controls",
            subtitle = "Prevent accidental touches while watching",
            isActive = false,
            onClick = onActivateTouchLock,
            modifier = Modifier.testTag("player_touch_lock_button")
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
private fun PhoneSettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = AmberGold,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                color = if (selected) AmberGold else Color.White,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false
            )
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
    Surface(
        color = if (isActive) AmberGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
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
                    color = Color.White.copy(alpha = 0.65f),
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
}
