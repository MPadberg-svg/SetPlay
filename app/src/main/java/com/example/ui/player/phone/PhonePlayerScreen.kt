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
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
    isBoosted: Boolean = false,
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
                color = if (isBoosted) AmberGold else Color.White.copy(alpha = 0.22f)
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
                    tint = if (isBoosted) AmberGold else Color.White,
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
                            .background(if (isBoosted) AmberGold else Champagne)
                    )
                }

                Text(
                    text = label,
                    color = if (isBoosted) AmberGold else Color.White,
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
 * Phone Live TV 60%-height Bottom Sheet (expandable to full height):
 * - Horizontal category chips with a Search toggle pill at the start.
 * - Currently playing channel pinned at top with "Now playing" highlight.
 * - Strictly Phone-only (`SetPlayEdition.PHONE`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneLiveChannelBrowserBottomSheet(
    visible: Boolean,
    browserState: TvBrowserState,
    siblingFallbackChannels: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectCategory: (String?) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSelectChannel: (StreamEntity) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    var isExpandedFull by remember { mutableStateOf(false) }
    var isSearchOpen by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val channelsToShow = remember(
        browserState.channels,
        siblingFallbackChannels,
        currentStream?.streamId
    ) {
        val base = browserState.channels.ifEmpty { siblingFallbackChannels }
        if (currentStream != null) {
            val match = base.firstOrNull { it.streamId == currentStream.streamId }
            if (match != null) {
                listOf(match) + base.filterNot { it.streamId == currentStream.streamId }
            } else {
                listOf(currentStream) + base
            }
        } else {
            base
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF50C121D),
        contentColor = Color.White,
        modifier = Modifier.testTag("in_player_channel_zapper")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (isExpandedFull) 0.94f else 0.60f)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: Title + Expand/Collapse 60%/100% + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Live Channels (${channelsToShow.size})",
                        color = Champagne,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { isExpandedFull = !isExpandedFull },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isExpandedFull) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = if (isExpandedFull) "Collapse sheet" else "Expand sheet to full height",
                            tint = PaleGold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_live_channel_zapper_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close channel browser",
                            tint = Champagne
                        )
                    }
                }
            }

            // Horizontal category chips with Search icon chip at start
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "search_toggle_chip") {
                    FilterChip(
                        selected = isSearchOpen,
                        onClick = {
                            isSearchOpen = !isSearchOpen
                            if (!isSearchOpen) {
                                onSearchQueryChanged("")
                            }
                        },
                        label = { Text("Search") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search channels",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberGold,
                            selectedLabelColor = Color.Black,
                            selectedLeadingIconColor = Color.Black
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                items(
                    items = browserState.categories,
                    key = { "${it.id}_${it.categoryId}" }
                ) { cat ->
                    val selected = cat.categoryId == browserState.selectedCategoryId && browserState.searchQuery.isBlank()
                    val isNowPlayingCat = currentStream?.categoryId == cat.categoryId
                    FilterChip(
                        selected = selected,
                        onClick = {
                            isSearchOpen = false
                            onSearchQueryChanged("")
                            onSelectCategory(cat.categoryId)
                        },
                        label = {
                            Text(
                                text = if (isNowPlayingCat) "● ${cat.categoryName}" else cat.categoryName,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberGold,
                            selectedLabelColor = Color.Black
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            if (isSearchOpen) {
                OutlinedTextField(
                    value = browserState.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    placeholder = { Text("Search live channels…") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmberGold,
                        cursorColor = AmberGold,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (browserState.isLoadingChannels && channelsToShow.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = AmberGold, strokeWidth = 2.5.dp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(
                        items = channelsToShow,
                        key = { "${it.id}_${it.streamId}" }
                    ) { ch ->
                        val isCurrent = ch.streamId == currentStream?.streamId
                        val cleanName = StreamMetadataParser.cleanDisplayTitle(ch.name).ifBlank { ch.name }
                        val qualityBadge = StreamMetadataParser.extractCompactQualityBadge(ch.name)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isCurrent) AmberGold.copy(alpha = 0.20f) else Color(0xFF141E2E)
                                )
                                .border(
                                    width = if (isCurrent) 1.5.dp else 1.dp,
                                    color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onSelectChannel(ch)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("zapper_channel_item_${ch.streamId}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (ch.streamIcon.isNotBlank()) {
                                    AsyncImage(
                                        model = ch.streamIcon,
                                        contentDescription = cleanName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(3.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Tv,
                                        contentDescription = null,
                                        tint = PaleGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cleanName,
                                    color = if (isCurrent) AmberGold else Champagne,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isCurrent) {
                                        Text(
                                            text = "● Now playing",
                                            color = Color(0xFF4ADE80),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (!qualityBadge.isNullOrBlank()) {
                                        Text(
                                            text = qualityBadge,
                                            color = PaleGold,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Now playing",
                                    tint = AmberGold,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phone Series Episode Selector Bottom Sheet:
 * - Season selector chips + episode list with the currently playing episode highlighted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneSeriesEpisodesBottomSheet(
    visible: Boolean,
    episodes: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectEpisode: (StreamEntity) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val parsedEpisodes = remember(episodes) {
        episodes.map { ep -> ep to EpisodeResolver.parseEpisode(ep) }
    }
    val seasons = remember(parsedEpisodes) {
        parsedEpisodes
            .map { it.second.seasonNumber.coerceAtLeast(1) }
            .distinct()
            .sorted()
    }
    val currentSeason = remember(currentStream?.streamId, parsedEpisodes) {
        parsedEpisodes.firstOrNull { it.first.streamId == currentStream?.streamId }
            ?.second?.seasonNumber?.coerceAtLeast(1)
            ?: seasons.firstOrNull()
            ?: 1
    }
    var selectedSeason by remember(currentSeason) { mutableIntStateOf(currentSeason) }

    val filteredEpisodes = remember(parsedEpisodes, selectedSeason) {
        parsedEpisodes.filter { it.second.seasonNumber.coerceAtLeast(1) == selectedSeason }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF50C121D),
        contentColor = Color.White,
        modifier = Modifier.testTag("phone_series_episodes_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Episodes (${episodes.size})",
                    color = Champagne,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close episodes sheet",
                        tint = Champagne
                    )
                }
            }

            if (seasons.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(seasons, key = { it }) { seasonNum ->
                        FilterChip(
                            selected = seasonNum == selectedSeason,
                            onClick = { selectedSeason = seasonNum },
                            label = { Text("Season $seasonNum") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberGold,
                                selectedLabelColor = Color.Black
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(
                    items = filteredEpisodes,
                    key = { "${it.first.id}_${it.first.streamId}" }
                ) { (ep, parsed) ->
                    val isCurrent = ep.streamId == currentStream?.streamId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) AmberGold.copy(alpha = 0.20f) else Color(0xFF141E2E)
                            )
                            .border(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onSelectEpisode(ep)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("phone_episode_item_${ep.streamId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (parsed.seasonNumber > 0 && parsed.episodeNumber > 0) {
                                    "S${parsed.seasonNumber.toString().padStart(2, '0')}E${parsed.episodeNumber.toString().padStart(2, '0')}"
                                } else {
                                    "EP"
                                },
                                color = if (isCurrent) Color.Black else AmberGold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.name,
                                color = if (isCurrent) AmberGold else Champagne,
                                fontSize = 14.sp,
                                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isCurrent) {
                                Text(
                                    text = "● Now playing",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Now playing",
                                tint = AmberGold,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
