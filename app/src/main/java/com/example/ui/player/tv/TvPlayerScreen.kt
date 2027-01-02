package com.example.ui.player.tv

import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.FootballMatch
import com.example.player.core.EpisodeResolver
import com.example.player.core.SubtitleAppearancePreset
import com.example.ui.components.FramelessChannelLogo
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.player.AspectRatioMode
import com.example.ui.player.BufferProfile
import com.example.ui.player.PlayerUiState
import com.example.ui.player.PlayerViewModel
import com.example.ui.player.ResolvedChannelSource
import com.example.ui.player.TvCinemaPlaybackSettingsSection
import com.example.ui.player.buildResolvedChannelSources
import com.example.ui.player.common.cleanChannelDisplayName
import com.example.ui.player.common.cleanEpisodeDisplayTitle
import com.example.ui.player.formatTime
import com.example.ui.player.toCaptionStyleCompat
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.LiveRed
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusRegion
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import com.example.ui.theme.tvFocusablePill
import com.example.ui.viewmodel.LiveGoalAlertEvent
import com.example.util.BouquetArchetype
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser

private enum class TvDrawerKind {
    NONE,
    AUDIO,
    SUBTITLES,
    EPISODES,
    FEEDS,
    SPEED,
    BUFFER,
    SLEEP,
    INFO
}

/**
 * Formats [AspectRatioMode] into a clean 10-foot display label ("Fit", "Fill", "16:9", "4:3", "Zoom").
 */
internal fun formatTvAspectRatioLabel(mode: AspectRatioMode): String = when (mode) {
    AspectRatioMode.FIT -> "Fit"
    AspectRatioMode.FILL -> "Fill"
    AspectRatioMode.RATIO_16_9 -> "16:9"
    AspectRatioMode.ZOOM -> "Zoom"
}

/**
 * Dedicated 10-foot Android TV Player Screen (PH-12 T-045):
 * - ZERO mobile bottom sheets, ZERO PiP, ZERO touch gesture layers, ZERO mobile-only buttons.
 * - Full remote key map via [TvKeyMap] with 4.5s controls auto-hide reset on every key event.
 * - Dual-Rail Live Channel Browser ([TvDualRailBrowser]) with 250ms category focus debounce.
 * - Non-focusable Info Header -> VOD Timeline (first focus on VOD) -> Action Row with
 *   `Modifier.focusRestorer()` (first focus on Live) -> Horizontal Series Episode Strip.
 * - Live Goal Alerts strictly gated to Live Sport channels (D4).
 * - Strict 3-Step TV Player Back (ADR-006 extended): Close Overlay -> Hide Controls -> Stop & Close.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalComposeUiApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TvPlayerScreen(
    viewModel: PlayerViewModel,
    playlist: PlaylistEntity,
    onBack: () -> Unit,
    onToggleFavorite: (StreamEntity) -> Unit,
    activeGoalAlert: LiveGoalAlertEvent? = null,
    onWatchGoalMatch: ((FootballMatch) -> Unit)? = null,
    onDismissGoalAlert: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val progressState by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val tvBrowserState by viewModel.tvBrowserState.collectAsStateWithLifecycle()
    val seriesEpisodes by viewModel.seriesEpisodes.collectAsStateWithLifecycle()
    val numericChannelBuffer by viewModel.numericChannelBuffer.collectAsStateWithLifecycle()

    val view = LocalView.current
    DisposableEffect(view) {
        val prevKeepScreenOn = view.keepScreenOn
        onDispose {
            view.keepScreenOn = prevKeepScreenOn
        }
    }
    LaunchedEffect(view, uiState.isPlaying, uiState.isBuffering) {
        view.keepScreenOn = uiState.isPlaying || uiState.isBuffering
    }

    var activeDrawer by remember { mutableStateOf(TvDrawerKind.NONE) }
    var showEpisodeStrip by remember { mutableStateOf(false) }
    var focusTimelineOnReveal by remember { mutableStateOf(false) }

    val rootFocusRequester = remember { FocusRequester() }
    val timelineFocusRequester = remember { FocusRequester() }
    val actionRowRegionFocusRequester = remember { FocusRequester() }
    val actionRowFirstFocusRequester = remember { FocusRequester() }
    val retryButtonFocusRequester = remember { FocusRequester() }
    val drawerRestoreFocusRequester = when {
        uiState.error != null -> retryButtonFocusRequester
        uiState.isControlsVisible -> actionRowFirstFocusRequester
        else -> rootFocusRequester
    }

    val isSeries = uiState.currentStream?.streamType?.equals("series", ignoreCase = true) == true
    val isSportsLive = remember(uiState.currentStream?.id, uiState.isLive, tvBrowserState.categories.size) {
        viewModel.isCurrentStreamSportsChannel()
    }
    val resolvedSources = remember(
        uiState.resolvedChannelSources,
        uiState.alternateQualityFeeds,
        uiState.currentStream
    ) {
        if (uiState.resolvedChannelSources.isNotEmpty()) {
            uiState.resolvedChannelSources
        } else {
            val fallbackFeeds = uiState.alternateQualityFeeds.ifEmpty {
                listOfNotNull(uiState.currentStream)
            }
            val current = uiState.currentStream ?: fallbackFeeds.firstOrNull()
            if (current != null) {
                buildResolvedChannelSources(
                    current = current,
                    feeds = fallbackFeeds,
                    categoryMap = emptyMap()
                )
            } else {
                emptyList()
            }
        }
    }
    val primarySources = resolvedSources
    val otherRegionSources = uiState.otherRegionChannelSources
    val primarySourceCount = uiState.resolvedChannelSources.size.coerceAtLeast(uiState.alternateQualityFeeds.size)
    val hasAnyAlternateSources = primarySourceCount > 1 || otherRegionSources.isNotEmpty()
    val hasOpenOverlay = uiState.isChannelZapperOpen ||
        activeDrawer != TvDrawerKind.NONE ||
        showEpisodeStrip

    LaunchedEffect(hasOpenOverlay) {
        viewModel.setOverlayDrawerOpen(hasOpenOverlay)
    }

    fun closeAllOverlays() {
        if (uiState.isChannelZapperOpen) {
            viewModel.toggleChannelZapper(false)
        }
        if (activeDrawer != TvDrawerKind.NONE) {
            activeDrawer = TvDrawerKind.NONE
        }
        if (showEpisodeStrip) {
            showEpisodeStrip = false
        }
    }

    fun executeThreeStepTvBack() {
        when (
            TvKeyMap.resolveTvPlayerBack(
                hasOpenOverlay = hasOpenOverlay,
                isControlsVisible = uiState.isControlsVisible
            )
        ) {
            TvPlayerBackResult.CLOSE_OVERLAY -> closeAllOverlays()
            TvPlayerBackResult.HIDE_CONTROLS -> viewModel.hideControls()
            TvPlayerBackResult.STOP_AND_CLOSE_PLAYER -> {
                viewModel.stopAndClosePlayer()
                onBack()
            }
        }
    }

    BackHandler(enabled = true) {
        executeThreeStepTvBack()
    }

    // Request default focus on Timeline (VOD) or Action Row (Live) when controls show,
    // or on Retry button when error overlay appears.
    LaunchedEffect(uiState.error) {
        if (uiState.error != null) {
            runCatching { retryButtonFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(uiState.isControlsVisible, hasOpenOverlay, activeDrawer, uiState.isLive, focusTimelineOnReveal) {
        if (!hasOpenOverlay && activeDrawer == TvDrawerKind.NONE && uiState.error == null) {
            if (uiState.isControlsVisible) {
                if (!uiState.isLive && focusTimelineOnReveal && progressState.durationMs > 0L) {
                    focusTimelineOnReveal = false
                    runCatching { timelineFocusRequester.requestFocus() }
                } else {
                    runCatching { actionRowFirstFocusRequester.requestFocus() }
                }
            } else {
                runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }

    // Open Dual-Rail browser helper
    fun openDualRailBrowser() {
        if (!uiState.isLive) return
        activeDrawer = TvDrawerKind.NONE
        showEpisodeStrip = false
        viewModel.loadTvDualRailBrowser(playlist.id, uiState.currentStream)
        viewModel.toggleChannelZapper(true)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { composeKeyEvent ->
                if (composeKeyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val nativeEvent = composeKeyEvent.nativeKeyEvent
                val keyCode = nativeEvent.keyCode
                val repeatCount = nativeEvent.repeatCount

                // Reset 4.5s controls auto-hide timer on EVERY key/D-pad event while controls are visible
                if (TvKeyMap.shouldResetControlsAutoHide(uiState.isControlsVisible) && !hasOpenOverlay) {
                    viewModel.resetControlsAutoHideTimer(TvKeyMap.CONTROLS_AUTO_HIDE_TIMEOUT_MS)
                }

                val command = TvKeyMap.mapKeyEvent(
                    keyCode = keyCode,
                    repeatCount = repeatCount,
                    isLive = uiState.isLive,
                    isControlsVisible = uiState.isControlsVisible,
                    hasOpenOverlay = hasOpenOverlay,
                    hasPendingNumericBuffer = numericChannelBuffer.isNotEmpty()
                )

                when (command) {
                    TvRemoteCommand.Play -> {
                        viewModel.playExplicit()
                        true
                    }
                    TvRemoteCommand.Pause -> {
                        viewModel.pauseExplicit()
                        true
                    }
                    TvRemoteCommand.TogglePlayPause -> {
                        viewModel.togglePlayPause()
                        true
                    }
                    TvRemoteCommand.ShowControls,
                    TvRemoteCommand.ShowControlsOrTogglePlay -> {
                        viewModel.showControls()
                        true
                    }
                    TvRemoteCommand.ShowControlsFocusedOnTimeline -> {
                        focusTimelineOnReveal = true
                        viewModel.showControls()
                        true
                    }
                    TvRemoteCommand.RecallLastChannel -> {
                        if (uiState.isLive) {
                            viewModel.recallPreviousChannel()
                            true
                        } else false
                    }
                    TvRemoteCommand.ToggleCaptions -> {
                        if (!uiState.isLive) {
                            if (!viewModel.toggleSubtitlesQuick()) {
                                activeDrawer = TvDrawerKind.SUBTITLES
                            }
                            true
                        } else false
                    }
                    TvRemoteCommand.OpenDualRailBrowser -> {
                        if (uiState.isLive) {
                            openDualRailBrowser()
                            true
                        } else false
                    }
                    TvRemoteCommand.ToggleInfoOrSettingsDrawer -> {
                        if (activeDrawer == TvDrawerKind.INFO) {
                            activeDrawer = TvDrawerKind.NONE
                        } else {
                            if (uiState.isChannelZapperOpen) viewModel.toggleChannelZapper(false)
                            showEpisodeStrip = false
                            activeDrawer = TvDrawerKind.INFO
                        }
                        true
                    }
                    TvRemoteCommand.NextMedia -> {
                        viewModel.stepNextMedia()
                        true
                    }
                    TvRemoteCommand.PreviousMedia -> {
                        viewModel.stepPreviousMedia()
                        true
                    }
                    is TvRemoteCommand.ZapChannel -> {
                        if (uiState.isLive) {
                            viewModel.zapChannelOffset(command.offset)
                            true
                        } else false
                    }
                    is TvRemoteCommand.SeekRelative -> {
                        if (!uiState.isLive) {
                            viewModel.seekRelative(command.deltaSeconds)
                            true
                        } else false
                    }
                    is TvRemoteCommand.NumericDigit -> {
                        viewModel.onTvNumericDigitPressed(command.digit)
                        true
                    }
                    TvRemoteCommand.CommitNumericJump -> {
                        viewModel.commitNumericChannelJump()
                        true
                    }
                    is TvRemoteCommand.BackAction -> {
                        executeThreeStepTvBack()
                        true
                    }
                    TvRemoteCommand.Unhandled -> false
                }
            }
            .testTag("tv_player_root")
    ) {
        // 1. Video Surface (no touch gesture layers on TV)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.player
                    useController = false
                    keepScreenOn = uiState.isPlaying || uiState.isBuffering
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    subtitleView?.setFractionalTextSize(
                        androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * uiState.subtitleScaleFactor
                    )
                    subtitleView?.setStyle(uiState.subtitleAppearancePreset.toCaptionStyleCompat())
                }
            },
            update = { pv ->
                if (pv.player !== viewModel.player) {
                    pv.player = viewModel.player
                }
                pv.keepScreenOn = uiState.isPlaying || uiState.isBuffering
                pv.resizeMode = when (uiState.aspectRatioMode) {
                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                pv.subtitleView?.setFractionalTextSize(
                    androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * uiState.subtitleScaleFactor
                )
                pv.subtitleView?.setStyle(uiState.subtitleAppearancePreset.toCaptionStyleCompat())
            },
            onRelease = { pv ->
                pv.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Buffering indicator
        if (uiState.isBuffering && uiState.error == null) {
            CircularProgressIndicator(
                color = AmberGold,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
            )
        }

        // 3. Online Subtitle Cue Overlay (Movies & Series)
        val activeCue = uiState.currentSubtitleText
        if (!uiState.isLive && !activeCue.isNullOrBlank()) {
            val subtitlePreset = uiState.subtitleAppearancePreset
            Surface(
                color = Color(subtitlePreset.backgroundColorArgb),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (uiState.isControlsVisible) 186.dp else 48.dp, start = 48.dp, end = 48.dp)
                    .testTag("player_online_subtitle_overlay")
            ) {
                Text(
                    text = activeCue,
                    color = Color(subtitlePreset.textColorArgb),
                    fontSize = (22f * uiState.subtitleScaleFactor).sp,
                    lineHeight = (28f * uiState.subtitleScaleFactor).sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color(subtitlePreset.edgeColorArgb),
                            offset = Offset(0f, 1.5f),
                            blurRadius = if (subtitlePreset == SubtitleAppearancePreset.HIGH_CONTRAST) 2f else 5f
                        )
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // 4. Numeric Channel Jump OSD Buffer (1.5s settle)
        AnimatedVisibility(
            visible = numericChannelBuffer.isNotEmpty(),
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 32.dp, end = 36.dp)
                .testTag("tv_numeric_channel_buffer_osd")
        ) {
            Surface(
                color = Color(0xEC08111E),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(2.dp, AmberGold),
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "CH $numericChannelBuffer",
                        color = AmberGold,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Press OK to tune now",
                        color = PaleGold,
                        fontSize = TV_MIN_BODY_SP.sp
                    )
                }
            }
        }

        // 5. Debounced Live Zap Preview Banner
        val zapPreview = uiState.zapPreviewLabel
        AnimatedVisibility(
            visible = !zapPreview.isNullOrBlank(),
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 32.dp)
                .testTag("tv_live_zap_preview_pill")
        ) {
            Surface(
                color = Color(0xEB0B1524),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, AmberGold)
            ) {
                Text(
                    text = zapPreview.orEmpty(),
                    color = Champagne,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                )
            }
        }

        // 6. Quality Fallback Notice
        val fallbackNotice = uiState.qualityFallbackNotice
        AnimatedVisibility(
            visible = !fallbackNotice.isNullOrBlank(),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 92.dp)
                .testTag("player_quality_fallback_notice")
        ) {
            Surface(
                color = Color(0xE80E1B2B),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.7f))
            ) {
                Text(
                    text = fallbackNotice.orEmpty(),
                    color = PaleGold,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }

        // 7. Live Sport Goal Alert Banner (strictly gated to Live Sport channels per D4)
        AnimatedVisibility(
            visible = isSportsLive && activeGoalAlert != null,
            enter = fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut(tween(200)) + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 96.dp, end = 32.dp)
                .testTag("player_live_goal_alert_banner")
        ) {
            activeGoalAlert?.let { alert ->
                Surface(
                    color = Color(0xEB0A141E),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, AmberGold),
                    shadowElevation = 14.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.widthIn(max = 280.dp)) {
                            Text(
                                text = "⚽ GOAL! ${alert.homeTeamName} ${alert.homeScore} - ${alert.awayScore} ${alert.awayTeamName}",
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${alert.scoringTeamName} • ${alert.minuteLabel} • ${alert.match.beinChannel}",
                                color = PaleGold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (onWatchGoalMatch != null) {
                            Surface(
                                color = AmberGold,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(50),
                                        onClick = {
                                            onDismissGoalAlert?.invoke()
                                            onWatchGoalMatch(alert.match)
                                        }
                                    )
                                    .testTag("player_goal_alert_watch_button")
                            ) {
                                Text(
                                    text = "Watch",
                                    color = Color.Black,
                                    fontSize = TV_MIN_BODY_SP.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // (12s start-of-playback subtitle language prompt removed per T-047: persisted TrackSelectionParameters applied silently)


        // 10. Series Up Next 10s Countdown Card (ADR-013)
        AnimatedVisibility(
            visible = uiState.showNextEpisodePrompt && uiState.nextSeriesEpisodeStream != null,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 36.dp, bottom = if (uiState.isControlsVisible) 186.dp else 44.dp)
                .testTag("player_next_episode_card")
        ) {
            val nextEp = uiState.nextSeriesEpisodeStream
            Surface(
                color = Color(0xF20B1524),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, AmberGold),
                shadowElevation = 18.dp,
                modifier = Modifier.width(380.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "UP NEXT IN ${uiState.nextEpisodeCountdownSec}s",
                        color = AmberGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = nextEp?.name.orEmpty(),
                        color = Champagne,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = AmberGold,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = { viewModel.playNextSeriesEpisode() }
                                )
                                .testTag("player_next_episode_play_now_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Play Next", tint = Color.Black, modifier = Modifier.size(18.dp))
                                Text("Play Now", color = Color.Black, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Surface(
                            color = Color(0xFF1A283C),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .tvFocusablePill(
                                    accentColor = PaleGold,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = { viewModel.cancelNextEpisodePrompt() }
                                )
                                .testTag("player_next_episode_cancel_btn")
                        ) {
                            Text(
                                text = "Cancel",
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }

        // 11. Series Complete Card & Movie Complete Card
        if (uiState.isSeriesComplete) {
            Surface(
                color = Color(0xF20B1524),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, AmberGold),
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("player_series_complete_card")
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Season Finale Completed",
                        color = Champagne,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .tvFocusablePill(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    viewModel.stopAndClosePlayer()
                                    onBack()
                                }
                            )
                            .testTag("player_back_to_episodes_btn")
                    ) {
                        Text(
                            text = "Back to Episodes",
                            color = Color.Black,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        } else if (uiState.isMovieComplete && !uiState.isLive) {
            Surface(
                color = Color(0xF20B1524),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, AmberGold),
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("player_movie_complete_card")
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Finished Watching",
                        color = Champagne,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            color = AmberGold,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = { viewModel.replayCurrentMovie() }
                                )
                                .testTag("player_movie_replay_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Replay, contentDescription = "Replay", tint = Color.Black, modifier = Modifier.size(18.dp))
                                Text("Watch Again", color = Color.Black, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Surface(
                            color = Color(0xFF1B2B40),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.tvFocusablePill(
                                accentColor = PaleGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    viewModel.stopAndClosePlayer()
                                    onBack()
                                }
                            )
                        ) {
                            Text(
                                text = "Exit",
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 12. Error Overlay with focusable Retry (default focused) & Other Quality buttons
        val errorMessage = uiState.error
        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = Color(0xF50B1422),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.75f)),
                    modifier = Modifier.widthIn(min = 380.dp, max = 560.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Playback Interrupted",
                            color = Champagne,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = errorMessage,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = TV_MIN_BODY_SP.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                color = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .focusRequester(retryButtonFocusRequester)
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(12.dp),
                                        onClick = { viewModel.retryCurrentStream() }
                                    )
                                    .testTag("player_retry_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = Color.Black, modifier = Modifier.size(18.dp))
                                    Text("Retry", color = Color.Black, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            if (uiState.isLive && hasAnyAlternateSources) {
                                Surface(
                                    color = Color(0xFF1A2A40),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .tvFocusablePill(
                                            accentColor = AmberGold,
                                            shape = RoundedCornerShape(12.dp),
                                            onClick = { activeDrawer = TvDrawerKind.FEEDS }
                                        )
                                        .testTag("tv_player_other_quality_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.HighQuality, contentDescription = "Switch Source", tint = AmberGold, modifier = Modifier.size(18.dp))
                                        Text("Switch Source", color = Champagne, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 13. 10-Foot Leanback Controls HUD (Info Header -> VOD Timeline -> Action Row with focusRestorer)
        AnimatedVisibility(
            visible = uiState.isControlsVisible && !uiState.isChannelZapperOpen && activeDrawer == TvDrawerKind.NONE && errorMessage == null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Non-focusable Info Header (Top Gradient)
                TvPlayerInfoHeader(
                    uiState = uiState,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                )

                // Bottom Gradient Dock: Timeline (VOD first focus) -> Action Row (Live first focus, focusRestorer) -> Episode Strip trigger
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.78f),
                                    Color.Black.copy(alpha = 0.94f)
                                )
                            )
                        )
                        .padding(horizontal = 36.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // VOD Timeline Bar (first focus on VOD)
                    if (!uiState.isLive) {
                        TvVodTimelineBar(
                            positionMs = progressState.currentPositionMs,
                            durationMs = progressState.durationMs,
                            onSeekRelative = { deltaSec -> viewModel.seekRelative(deltaSec) },
                            focusRequester = timelineFocusRequester
                        )
                    }

                    // Action Row (first focus on Live, wrapped with focusRestorer)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusRegion(
                                regionRequester = actionRowRegionFocusRequester,
                                fallbackChildRequester = actionRowFirstFocusRequester
                            )
                            .focusRestorer()
                            .onPreviewKeyEvent { evt ->
                                if (evt.type == KeyEventType.KeyDown &&
                                    evt.key == Key.DirectionDown &&
                                    isSeries &&
                                    seriesEpisodes.isNotEmpty()
                                ) {
                                    showEpisodeStrip = true
                                    true
                                } else {
                                    false
                                }
                            }
                            .testTag("tv_player_action_row")
                    ) {
                        item(key = "play_pause") {
                            TvActionPill(
                                label = if (uiState.isPlaying) "Pause" else "Play",
                                icon = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                emphasized = true,
                                modifier = Modifier
                                    .focusRequester(actionRowFirstFocusRequester)
                                    .testTag("player_play_pause"),
                                onClick = { viewModel.togglePlayPause() }
                            )
                        }

                        if (uiState.isLive) {
                            item(key = "channels") {
                                TvActionPill(
                                    label = "Channels",
                                    icon = Icons.Default.LiveTv,
                                    modifier = Modifier.testTag("player_channel_zapper_button"),
                                    onClick = { openDualRailBrowser() }
                                )
                            }
                            if (hasAnyAlternateSources) {
                                item(key = "feeds") {
                                    TvActionPill(
                                        label = "Sources (${primarySourceCount.coerceAtLeast(1)})",
                                        icon = Icons.Default.HighQuality,
                                        modifier = Modifier.testTag("player_feed_switcher_button"),
                                        onClick = { activeDrawer = TvDrawerKind.FEEDS }
                                    )
                                }
                            }
                            if (uiState.previousStream != null) {
                                item(key = "last_channel") {
                                    TvActionPill(
                                        label = "Last Ch",
                                        icon = Icons.Default.History,
                                        modifier = Modifier.testTag("player_recall_channel_button"),
                                        onClick = { viewModel.recallPreviousChannel() }
                                    )
                                }
                            }
                        } else {
                            item(key = "subtitles") {
                                TvActionPill(
                                    label = "Subtitles",
                                    icon = Icons.Default.ClosedCaption,
                                    modifier = Modifier.testTag("player_subtitle_tracks"),
                                    onClick = {
                                        activeDrawer = TvDrawerKind.SUBTITLES
                                        viewModel.onSubtitlesMenuOpened()
                                    }
                                )
                            }
                            if (isSeries && seriesEpisodes.isNotEmpty()) {
                                item(key = "episodes") {
                                    TvActionPill(
                                        label = "Episodes (${seriesEpisodes.size})",
                                        icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                        modifier = Modifier.testTag("tv_player_episodes_button"),
                                        onClick = { activeDrawer = TvDrawerKind.EPISODES }
                                    )
                                }
                            }
                            item(key = "speed") {
                                TvActionPill(
                                    label = "${uiState.playbackSpeed}x",
                                    icon = Icons.Default.Speed,
                                    modifier = Modifier.testTag("player_speed_button"),
                                    onClick = { activeDrawer = TvDrawerKind.SPEED }
                                )
                            }
                        }

                        item(key = "audio") {
                            TvActionPill(
                                label = "Audio",
                                icon = Icons.Default.Audiotrack,
                                modifier = Modifier.testTag("player_audio_tracks"),
                                onClick = { activeDrawer = TvDrawerKind.AUDIO }
                            )
                        }
                        item(key = "aspect") {
                            TvActionPill(
                                label = formatTvAspectRatioLabel(uiState.aspectRatioMode),
                                icon = Icons.Default.AspectRatio,
                                modifier = Modifier.testTag("player_aspect_ratio_button"),
                                onClick = { viewModel.toggleAspectRatio() }
                            )
                        }
                        item(key = "sleep") {
                            val sleepMin = uiState.sleepTimerRemainingMinutes
                            TvActionPill(
                                label = if (sleepMin != null) "Sleep ${sleepMin}m" else "Sleep",
                                icon = Icons.Default.Timer,
                                modifier = Modifier.testTag("player_sleep_timer_button"),
                                onClick = { activeDrawer = TvDrawerKind.SLEEP }
                            )
                        }
                        uiState.currentStream?.let { current ->
                            item(key = "favorite") {
                                TvActionPill(
                                    label = if (current.isFavorite) "Saved" else "Favorite",
                                    icon = if (current.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    modifier = Modifier.testTag("player_favorite_button"),
                                    onClick = { onToggleFavorite(current) }
                                )
                            }
                        }
                        item(key = "info") {
                            TvActionPill(
                                label = "Info",
                                icon = Icons.Default.Info,
                                modifier = Modifier.testTag("tv_player_info_button"),
                                onClick = { activeDrawer = TvDrawerKind.INFO }
                            )
                        }
                    }

                    // Bottom Remote Hint Pill (preserves tv_player_remote_hint_pill testTag)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSeries && seriesEpisodes.isNotEmpty()) {
                            Text(
                                text = "▼ Press Down for Episode Strip",
                                color = PaleGold.copy(alpha = 0.85f),
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        Surface(
                            color = Color(0xB80A1320),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier.testTag("tv_player_remote_hint_pill")
                        ) {
                            Text(
                                text = if (uiState.isLive) {
                                    "◀ Channels   ▲▼ Zap   0–9 Jump   ▶ Info   Back Hide"
                                } else {
                                    "◀▶ Seek ±10s (Hold 30s/60s)   ▼ Episodes   Back Hide"
                                },
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // 14. Horizontal In-Player Episode Strip (Series playback, revealed on D-pad Down from controls)
        AnimatedVisibility(
            visible = showEpisodeStrip && isSeries && seriesEpisodes.isNotEmpty(),
            enter = fadeIn(tween(160)) + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut(tween(150)) + slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
        ) {
            TvInPlayerEpisodeStrip(
                episodes = seriesEpisodes,
                currentStream = uiState.currentStream,
                onSelectEpisode = { episode ->
                    showEpisodeStrip = false
                    viewModel.playStream(episode, playlist)
                },
                onDismiss = { showEpisodeStrip = false }
            )
        }

        // 15. TV Dual-Rail Live Channel Browser (video continues behind 40% scrim)
        TvDualRailBrowser(
            visible = uiState.isLive && uiState.isChannelZapperOpen,
            browserState = tvBrowserState,
            currentStream = uiState.currentStream,
            onCategoryFocused = { catId ->
                viewModel.onTvBrowserCategoryFocused(playlist.id, catId, debounceMs = 250L)
            },
            onChannelFocused = { ch ->
                viewModel.onTvBrowserChannelFocused(playlist.id, ch)
            },
            onSelectChannel = { selected ->
                viewModel.toggleChannelZapper(false)
                viewModel.playStream(selected, playlist)
            },
            onToggleSortMode = { viewModel.toggleTvBrowserSortMode(playlist.id) },
            onSearchQueryChanged = { q -> viewModel.setTvBrowserSearchQuery(playlist.id, q) },
            onDismiss = { viewModel.toggleChannelZapper(false) }
        )

        // 16. TV Right-Side Drawers (strictly 10-foot drawers on TV)
        TvRightSideDrawer(
            visible = activeDrawer == TvDrawerKind.AUDIO,
            title = "Audio",
            subtitle = "Track selection",
            restoreFocusRequester = drawerRestoreFocusRequester,
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        ) {
            Text(
                text = "Audio Tracks",
                color = Champagne,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            if (uiState.audioTracks.isEmpty()) {
                Text(
                    text = uiState.unsupportedAudioNotice ?: "Default stream audio track active",
                    color = if (uiState.unsupportedAudioNotice != null) LiveRed else Color.White.copy(alpha = 0.68f),
                    fontSize = TV_MIN_BODY_SP.sp
                )
            } else {
                uiState.audioTracks.forEach { track ->
                    TvDrawerOptionRow(
                        label = track.name,
                        selected = track.isSelected,
                        onClick = {
                            viewModel.selectAudioTrack(track)
                            activeDrawer = TvDrawerKind.NONE
                        }
                    )
                }
            }
        }

        TvSubtitleDrawer(
            visible = activeDrawer == TvDrawerKind.SUBTITLES && !uiState.isLive,
            uiState = uiState,
            onDismiss = { activeDrawer = TvDrawerKind.NONE },
            onTurnSubtitlesOff = {
                viewModel.selectSubtitleTrack(null)
                viewModel.clearOnlineSubtitles()
                activeDrawer = TvDrawerKind.NONE
            },
            onSelectEmbeddedTrack = { track ->
                viewModel.selectSubtitleTrack(track)
                activeDrawer = TvDrawerKind.NONE
            },
            onSelectWyzieOption = { opt ->
                viewModel.applyOnlineSubtitleOption(opt)
                activeDrawer = TvDrawerKind.NONE
            },
            onSelectLanguage = { code ->
                viewModel.selectOnlineSubtitleLanguage(code)
            },
            onSearchOnline = {
                val query = uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty()
                viewModel.searchOnlineSubtitles(
                    query,
                    uiState.resolvedMediaQuery?.season,
                    uiState.resolvedMediaQuery?.episode
                )
            },
            onAdjustSyncOffset = { delta -> viewModel.adjustSubtitleSyncOffset(delta) },
            onResetSyncOffset = { viewModel.resetSubtitleSyncOffset() },
            onSelectScaleFactor = { scale -> viewModel.setSubtitleScaleFactor(scale) },
            onSelectAppearancePreset = { preset -> viewModel.selectSubtitleAppearancePreset(preset) },
            onSearchCustom = { query, season, episode ->
                viewModel.searchOnlineSubtitles(query, season, episode)
            }
        )

        TvEpisodeDrawer(
            visible = activeDrawer == TvDrawerKind.EPISODES && isSeries,
            episodes = seriesEpisodes,
            currentStream = uiState.currentStream,
            onSelectEpisode = { episode ->
                activeDrawer = TvDrawerKind.NONE
                viewModel.playStream(episode, playlist)
            },
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        )

        TvRightSideDrawer(
            visible = activeDrawer == TvDrawerKind.FEEDS,
            title = "Sources (${primarySourceCount.coerceAtLeast(1)})",
            restoreFocusRequester = drawerRestoreFocusRequester,
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        ) {
            var showOtherRegions by remember(uiState.currentStream?.id) { mutableStateOf(false) }

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("player_feed_switcher_sheet")
            ) {
                primarySources.forEach { source ->
                    val isCurrent = source.isCurrent || source.stream.streamId == uiState.currentStream?.streamId
                    TvChannelSourceRow(
                        source = source,
                        isCurrent = isCurrent,
                        showRegionPrefix = false,
                        onClick = {
                            activeDrawer = TvDrawerKind.NONE
                            viewModel.playStream(source.stream, playlist)
                        }
                    )
                }

                if (otherRegionSources.isNotEmpty()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.05f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { showOtherRegions = !showOtherRegions }
                            )
                            .testTag("player_other_regions_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Other Regions (${otherRegionSources.size})",
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = if (showOtherRegions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showOtherRegions) {
                                    "Collapse other regions"
                                } else {
                                    "Expand other regions"
                                },
                                tint = Champagne,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (showOtherRegions) {
                        otherRegionSources.forEach { source ->
                            val isCurrent = source.isCurrent || source.stream.streamId == uiState.currentStream?.streamId
                            TvChannelSourceRow(
                                source = source,
                                isCurrent = isCurrent,
                                showRegionPrefix = true,
                                onClick = {
                                    activeDrawer = TvDrawerKind.NONE
                                    viewModel.playStream(source.stream, playlist)
                                }
                            )
                        }
                    }
                }
            }
        }

        TvRightSideDrawer(
            visible = activeDrawer == TvDrawerKind.SPEED,
            title = "Playback Speed",
            restoreFocusRequester = drawerRestoreFocusRequester,
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        ) {
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                TvDrawerOptionRow(
                    label = "${speed}x",
                    selected = uiState.playbackSpeed == speed,
                    onClick = {
                        viewModel.setPlaybackSpeed(speed)
                        activeDrawer = TvDrawerKind.NONE
                    }
                )
            }
        }

        TvRightSideDrawer(
            visible = activeDrawer == TvDrawerKind.SLEEP,
            title = "Sleep Timer",
            restoreFocusRequester = drawerRestoreFocusRequester,
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        ) {
            listOf<Int?>(null, 15, 30, 45, 60, 90, 120).forEach { mins ->
                TvDrawerOptionRow(
                    label = if (mins == null) "Off" else "$mins minutes",
                    selected = uiState.sleepTimerRemainingMinutes == mins,
                    onClick = {
                        viewModel.setSleepTimer(mins)
                        activeDrawer = TvDrawerKind.NONE
                    }
                )
            }
        }

        TvRightSideDrawer(
            visible = activeDrawer == TvDrawerKind.INFO,
            title = "Stream Info & Settings",
            subtitle = cleanChannelDisplayName(uiState.currentStream?.name.orEmpty()),
            restoreFocusRequester = drawerRestoreFocusRequester,
            onDismiss = { activeDrawer = TvDrawerKind.NONE }
        ) {
            val stream = uiState.currentStream
            Text(
                text = "Type: ${if (uiState.isLive) "Live TV" else if (isSeries) "Series" else "Movie"}",
                color = Champagne,
                fontSize = TV_MIN_BODY_SP.sp
            )
            if (uiState.resolutionLabel.isNotBlank() || uiState.videoCodecLabel.isNotBlank()) {
                Text(
                    text = listOf(uiState.resolutionLabel, uiState.videoCodecLabel, uiState.fpsLabel, uiState.audioCodecLabel)
                        .filter { it.isNotBlank() }
                        .joinToString(" • "),
                    color = PaleGold,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (stream != null) {
                Text(
                    text = "Provider ID: #${stream.streamId}",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = TV_MIN_BODY_SP.sp
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            TvDrawerOptionRow(
                label = "Audio",
                selected = false,
                onClick = { activeDrawer = TvDrawerKind.AUDIO }
            )
            if (!uiState.isLive) {
                TvDrawerOptionRow(
                    label = "Subtitles",
                    selected = false,
                    onClick = {
                        activeDrawer = TvDrawerKind.SUBTITLES
                        viewModel.onSubtitlesMenuOpened()
                    }
                )
            }
            TvDrawerOptionRow(
                label = "Aspect Ratio: ${formatTvAspectRatioLabel(uiState.aspectRatioMode)}",
                selected = false,
                onClick = { viewModel.toggleAspectRatio() }
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            TvCinemaPlaybackSettingsSection(
                audioSyncOffsetMs = uiState.audioSyncOffsetMs,
                tvAutoFrameRateEnabled = uiState.tvAutoFrameRateEnabled,
                onAdjustAudioSyncOffset = { deltaMs -> viewModel.adjustAudioSyncOffsetMs(deltaMs) },
                onResetAudioSyncOffset = { viewModel.resetAudioSyncOffset() },
                onToggleTvAutoFrameRate = { enabled -> viewModel.setTvAutoFrameRateEnabled(enabled) }
            )
        }
    }
}

/**
 * Non-focusable 10-foot Info Header showing title, Live channel # or S/E badge,
 * technical telemetry pills, and local Now/Next EPG.
 */
@Composable
private fun TvPlayerInfoHeader(
    uiState: PlayerUiState,
    modifier: Modifier = Modifier
) {
    val stream = uiState.currentStream
    val displayTitle = cleanChannelDisplayName(stream?.name.orEmpty())
        .ifBlank { stream?.name.orEmpty() }
    val channelIndex = remember(stream?.streamId, uiState.siblingChannels) {
        if (stream == null) -1 else uiState.siblingChannels.indexOfFirst { it.streamId == stream.streamId }
    }
    val parsedEpisode = remember(stream?.id, stream?.name, stream?.epgChannelId) {
        if (stream != null && stream.streamType.equals("series", ignoreCase = true)) {
            EpisodeResolver.parseEpisode(stream)
        } else null
    }

    Column(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.86f),
                        Color.Black.copy(alpha = 0.45f),
                        Color.Transparent
                    )
                )
            )
            .padding(horizontal = 36.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.isLive) {
                Surface(
                    color = Color(0xFFDC2626),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (channelIndex >= 0) "LIVE  #${channelIndex + 1}" else "LIVE",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            } else if (parsedEpisode != null && parsedEpisode.seasonNumber > 0 && parsedEpisode.episodeNumber > 0) {
                Surface(
                    color = AmberGold.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "S${parsedEpisode.seasonNumber.toString().padStart(2, '0')}E${parsedEpisode.episodeNumber.toString().padStart(2, '0')}",
                        color = AmberGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            listOf(uiState.resolutionLabel, uiState.videoCodecLabel, uiState.fpsLabel, uiState.audioCodecLabel)
                .filter { it.isNotBlank() }
                .forEach { badge ->
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badge,
                            color = PaleGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
        }

        Text(
            text = displayTitle.ifBlank { "SetPlay TV" },
            color = Champagne,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        uiState.currentProgram?.let { prog ->
            Text(
                text = "Now: ${prog.title}",
                color = Color.White.copy(alpha = 0.80f),
                fontSize = TV_MIN_BODY_SP.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvVodTimelineBar(
    positionMs: Long,
    durationMs: Long,
    onSeekRelative: (Long) -> Unit,
    focusRequester: FocusRequester
) {
    var isFocused by remember { mutableStateOf(false) }
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        color = if (isFocused) Color(0xCC122033) else Color(0x800B1422),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) AmberGold else Color.White.copy(alpha = 0.16f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { evt ->
                if (evt.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val repeat = evt.nativeKeyEvent.repeatCount
                when (evt.key) {
                    Key.DirectionLeft -> {
                        onSeekRelative(-TvSeekStepAccelerator.computeSeekStepSeconds(repeat))
                        true
                    }
                    Key.DirectionRight -> {
                        onSeekRelative(+TvSeekStepAccelerator.computeSeekStepSeconds(repeat))
                        true
                    }
                    else -> false
                }
            }
            .testTag("player_timeline_slider")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatTime(positionMs),
                    color = if (isFocused) AmberGold else Champagne,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.Bold
                )
                if (isFocused) {
                    Text(
                        text = "◀ ▶ Scrub (±10s / Hold 30s–60s)",
                        color = PaleGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = formatTime(durationMs),
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                color = AmberGold,
                trackColor = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isFocused) 8.dp else 5.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun TvActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    Surface(
        color = if (emphasized) AmberGold else Color(0xD9121F32),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (emphasized) AmberGold else Color.White.copy(alpha = 0.18f)
        ),
        modifier = modifier.tvFocusableControl(
            accentColor = AmberGold,
            shape = RoundedCornerShape(14.dp),
            onClick = onClick
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (emphasized) Color.Black else AmberGold,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = if (emphasized) Color.Black else Champagne,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = if (emphasized) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TvInPlayerEpisodeStrip(
    episodes: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectEpisode: (StreamEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    val currentIdx = remember(episodes, currentStream?.streamId) {
        episodes.indexOfFirst { it.streamId == currentStream?.streamId }.coerceAtLeast(0)
    }
    val currentEpisodeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(currentIdx) {
        listState.scrollToItem(currentIdx)
        runCatching { currentEpisodeFocusRequester.requestFocus() }
    }

    Surface(
        color = Color(0xF008101C),
        border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { evt ->
                if (evt.type == KeyEventType.KeyDown &&
                    (evt.key == Key.Back || evt.key == Key.Escape || evt.key == Key.DirectionUp)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .testTag("tv_player_episode_strip")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Episodes (${episodes.size})",
                    color = AmberGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "▲ or Back to close",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = TV_MIN_BODY_SP.sp
                )
            }

            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(
                    items = episodes,
                    key = { _, ep -> "${ep.id}_${ep.streamId}" }
                ) { idx, ep ->
                    val isCurrent = ep.streamId == currentStream?.streamId
                    val parsed = EpisodeResolver.parseEpisode(ep)
                    Surface(
                        color = if (isCurrent) AmberGold.copy(alpha = 0.22f) else Color(0xFF101D30),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isCurrent) 1.5.dp else 1.dp,
                            color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.12f)
                        ),
                        modifier = Modifier
                            .width(240.dp)
                            .then(
                                if (idx == currentIdx) Modifier.focusRequester(currentEpisodeFocusRequester)
                                else Modifier
                            )
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(14.dp),
                                onClick = { onSelectEpisode(ep) }
                            )
                            .testTag("tv_episode_strip_item_${ep.streamId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (parsed.seasonNumber > 0 && parsed.episodeNumber > 0) {
                                    "S${parsed.seasonNumber.toString().padStart(2, '0')}E${parsed.episodeNumber.toString().padStart(2, '0')}"
                                } else {
                                    "Episode ${idx + 1}"
                                },
                                color = if (isCurrent) Color(0xFF4ADE80) else AmberGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = cleanEpisodeDisplayTitle(
                                    rawName = ep.name,
                                    seasonNumber = parsed.seasonNumber.coerceAtLeast(1),
                                    episodeNumber = if (parsed.episodeNumber in 1..9999) parsed.episodeNumber else (idx + 1)
                                ),
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isCurrent) {
                                Text(
                                    text = "● Now playing",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvDrawerOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(12.dp),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = if (selected) AmberGold else Champagne,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Text(
                    text = "●",
                    color = AmberGold,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun TvChannelSourceRow(
    source: ResolvedChannelSource,
    isCurrent: Boolean,
    showRegionPrefix: Boolean,
    onClick: () -> Unit
) {
    val cleanTitle = remember(source.stream.name) {
        StreamMetadataParser.cleanDisplayTitle(source.stream.name)
            .ifBlank { source.stream.name }
    }
    val dotColor = when (source.archetype) {
        BouquetArchetype.SPORTS -> Color(0xFF10B981)
        BouquetArchetype.CINEMA -> AmberGold
        BouquetArchetype.KIDS -> Color(0xFF38BDF8)
        BouquetArchetype.NEWS -> LiveRed
        BouquetArchetype.CONTINUOUS_24_7 -> Color(0xFFA78BFA)
        BouquetArchetype.REGIONAL -> Color(0xFF94A3B8)
    }
    val baseBouquet = source.bouquetName.ifBlank { "Live Bouquet" }
    val bouquetSubtitle = if (showRegionPrefix && source.regionLabel.isNotBlank()) {
        "${source.regionLabel} • $baseBouquet"
    } else {
        baseBouquet
    }
    Surface(
        color = if (isCurrent) AmberGold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isCurrent) 1.dp else 0.75.dp,
            color = if (isCurrent) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(12.dp),
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            FramelessChannelLogo(
                logoUrl = source.stream.streamIcon,
                channelName = source.stream.name,
                width = 44.dp,
                height = 26.dp,
                isPlaying = isCurrent
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanTitle,
                    color = if (isCurrent) AmberGold else Color.White,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(dotColor, CircleShape)
                    )
                    Text(
                        text = bouquetSubtitle,
                        color = Champagne.copy(alpha = 0.82f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isCurrent) {
                        Text(
                            text = "• ON AIR",
                            color = LiveRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = source.qualityBadge ?: "LIVE",
                        color = if (isCurrent) Color.Black else AmberGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                if (!source.codecBadge.isNullOrBlank()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = source.codecBadge,
                            color = Champagne.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

