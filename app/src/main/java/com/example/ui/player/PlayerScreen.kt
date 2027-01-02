package com.example.ui.player

import android.app.Activity
import android.os.Build
import android.view.KeyEvent
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onKeyEvent
import com.example.ui.theme.tvFocusableControl
import com.example.ui.theme.tvFocusablePill
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.player.core.PlayerTrackManager
import com.example.player.core.SubtitleAppearancePreset
import coil.compose.AsyncImage
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.repository.FootballMatch
import androidx.compose.ui.platform.LocalDensity
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.player.common.buildChannelPanelItems
import com.example.ui.player.phone.DoubleTapSeekAccumulator
import com.example.ui.player.phone.GestureZones
import com.example.ui.player.phone.MinimalSunHudIcon
import com.example.ui.player.phone.MinimalVolumeHudIcon
import com.example.ui.player.phone.PhoneBackAction
import com.example.ui.player.phone.PhoneChannelPanel
import com.example.ui.player.phone.PhoneEdgeLevelBarHud
import com.example.ui.player.phone.PhoneEpisodePanel
import com.example.ui.player.phone.PhoneHoldSpeedBoostPill
import com.example.ui.player.phone.PhonePanel
import com.example.ui.player.phone.PhonePanelHost
import com.example.ui.player.phone.PhonePlayerBottomActionBar
import com.example.ui.player.phone.PhonePlayerBottomScrim
import com.example.ui.player.phone.PhonePlayerTopScrim
import com.example.ui.player.phone.PhoneSettingsPanel
import com.example.ui.player.phone.PhoneSubtitlePanel
import com.example.ui.player.phone.PhoneTouchLockOverlay
import com.example.ui.player.phone.RememberAndRestoreWindowBrightnessEffect
import com.example.ui.player.phone.phoneHoldSpeedGesture
import com.example.ui.player.phone.phoneSafeDragGestures
import com.example.ui.player.phone.resolveBrightnessHudLevel
import com.example.ui.player.phone.resolvePhoneBackAction
import com.example.ui.player.phone.resolvePhoneBottomChips
import com.example.ui.player.phone.resolveVolumeHudLevel
import com.example.ui.theme.AmberGold
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.LiveRed
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusableAction
import com.example.ui.components.FramelessChannelLogo
import com.example.ui.viewmodel.LiveGoalAlertEvent
import com.example.util.BouquetArchetype
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PlayerTextPrimary = Color(0xFFFFFFFF)
private val PlayerTextSecondary = Color(0xB8FFFFFF)
private val PlayerTextMuted = Color(0x80FFFFFF)
private val PlayerSheetBg = Color(0xFF10131A)
private val PlayerSheetCardBg = Color(0xFF181C26)

private fun sourceArchetypeDotColor(archetype: BouquetArchetype): Color = when (archetype) {
    BouquetArchetype.SPORTS -> Color(0xFF10B981)
    BouquetArchetype.CINEMA -> AmberGold
    BouquetArchetype.KIDS -> Color(0xFF06B6D4)
    BouquetArchetype.NEWS -> LiveRed
    BouquetArchetype.CONTINUOUS_24_7 -> Color(0xFFA855F7)
    BouquetArchetype.REGIONAL -> Color(0xFF94A3B8)
}

/**
 * Pure helper gating mobile-only player chrome (In-App PiP, System PiP, Rotate, Touch-Lock)
 * so Android TV never displays non-TV touch controls (ADR-007).
 */
fun shouldShowMobilePlayerControls(edition: SetPlayEdition): Boolean =
    edition != SetPlayEdition.TV

@OptIn(UnstableApi::class)
@ExperimentalMaterial3Api
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    playlist: PlaylistEntity,
    onBack: () -> Unit,
    onEnterInAppPip: () -> Unit = onBack,
    onToggleFavorite: (StreamEntity) -> Unit,
    activeGoalAlert: LiveGoalAlertEvent? = null,
    onWatchGoalMatch: ((FootballMatch) -> Unit)? = null,
    onDismissGoalAlert: (() -> Unit)? = null,
    canSendToTv: Boolean = false,
    onSendToTv: (() -> Unit)? = null,
    activeEdition: SetPlayEdition = EditionResolver.resolveEdition(LocalContext.current),
    modifier: Modifier = Modifier
) {
    if (activeEdition == SetPlayEdition.TV) {
        com.example.ui.player.tv.TvPlayerScreen(
            viewModel = viewModel,
            playlist = playlist,
            onBack = onBack,
            onToggleFavorite = onToggleFavorite,
            activeGoalAlert = activeGoalAlert,
            onWatchGoalMatch = onWatchGoalMatch,
            onDismissGoalAlert = onDismissGoalAlert,
            modifier = modifier
        )
        return
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity

    // True Full-Screen Immersive System Bars Management:
    // Hides both statusBars() and navigationBars() with transient swipe behavior so the
    // phone's 3-button / gesture navigation bar never takes part of the screen during playback.
    DisposableEffect(activity, view) {
        val window = activity?.window
        val insetsController = if (window != null) {
            WindowCompat.getInsetsController(window, view)
        } else {
            null
        }
        val previousKeepScreenOn = view.keepScreenOn
        val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && window != null) {
            window.attributes.layoutInDisplayCutoutMode
        } else {
            0
        }

        viewModel.applyPlayerOrientationPolicy(activity)
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = attrs
            }
        }
        insetsController?.let { controller ->
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            view.keepScreenOn = previousKeepScreenOn
            if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode = previousCutoutMode
                window.attributes = attrs
            }
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            viewModel.resetScreenOrientationToPortrait(activity)
        }
    }

    LaunchedEffect(view, uiState.isPlaying, uiState.isBuffering) {
        view.keepScreenOn = uiState.isPlaying || uiState.isBuffering
    }

    LaunchedEffect(
        uiState.isControlsVisible,
        uiState.isTouchLocked,
        uiState.isAutoRotateEnabled,
        uiState.isLandscapeLocked,
        uiState.isPlaying
    ) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    RememberAndRestoreWindowBrightnessEffect(activity)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.endTemporarySpeedBoost()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.endTemporarySpeedBoost()
        }
    }

    var activePhonePanel by rememberSaveable { mutableStateOf(PhonePanel.NONE) }
    var touchLockPillPeekTick by remember { mutableIntStateOf(0) }
    var isTouchLockPillVisible by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isTouchLocked, touchLockPillPeekTick) {
        if (uiState.isTouchLocked) {
            isTouchLockPillVisible = true
            delay(3_000L)
            isTouchLockPillVisible = false
        } else {
            isTouchLockPillVisible = false
        }
    }

    // Sync viewModel.isChannelZapperOpen (e.g., swipe-up gesture) into activePhonePanel
    LaunchedEffect(uiState.isChannelZapperOpen, uiState.isLive) {
        if (uiState.isChannelZapperOpen && uiState.isLive) {
            activePhonePanel = PhonePanel.CHANNELS
        }
    }

    val zapperChannelList by viewModel.zapperChannelList.collectAsStateWithLifecycle()
    val tvBrowserState by viewModel.tvBrowserState.collectAsStateWithLifecycle()
    val seriesEpisodes by viewModel.seriesEpisodes.collectAsStateWithLifecycle()
    val isSeriesStream = uiState.currentStream?.streamType?.equals("series", ignoreCase = true) == true
    LaunchedEffect(uiState.isLive, uiState.currentStream?.id, activePhonePanel, uiState.isChannelZapperOpen) {
        if (uiState.isLive && (activePhonePanel == PhonePanel.CHANNELS || uiState.isChannelZapperOpen || tvBrowserState.categories.isEmpty())) {
            viewModel.loadTvDualRailBrowser(playlist.id, uiState.currentStream)
        }
    }
    val isSportsLive = remember(uiState.currentStream?.id, uiState.isLive, tvBrowserState.categories.size) {
        viewModel.isCurrentStreamSportsChannel()
    }

    // Strict 3-Step Phone Back Handler: Panel -> Controls -> Exit Player
    val effectiveActivePanel = if (uiState.isChannelZapperOpen && activePhonePanel == PhonePanel.NONE) {
        PhonePanel.CHANNELS
    } else {
        activePhonePanel
    }
    BackHandler {
        when (resolvePhoneBackAction(effectiveActivePanel, uiState.isControlsVisible)) {
            PhoneBackAction.CLOSE_PANEL -> {
                activePhonePanel = PhonePanel.NONE
                if (uiState.isChannelZapperOpen) {
                    viewModel.toggleChannelZapper(false)
                }
            }
            PhoneBackAction.HIDE_CONTROLS -> {
                viewModel.toggleControls()
            }
            PhoneBackAction.EXIT_PLAYER -> {
                onBack()
            }
        }
    }

    // Double-tap left/right VOD ripple state (-1 = left -10s, +1 = right +10s) backed by DoubleTapSeekAccumulator
    val doubleTapAccumulator = remember { DoubleTapSeekAccumulator() }
    var doubleTapRippleSide by remember { mutableStateOf<Int?>(null) }
    var doubleTapAccumulatedSec by remember { mutableIntStateOf(0) }
    var doubleTapRippleTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(doubleTapRippleTick) {
        if (doubleTapRippleSide != null) {
            delay(700L)
            doubleTapRippleSide = null
            doubleTapAccumulatedSec = 0
            doubleTapAccumulator.reset()
        }
    }

    val playerFocusRequester = remember { FocusRequester() }
    var hasFocusedHudChild by remember { mutableStateOf(false) }

    val hasOpenMenuDrawerOrZapper = activePhonePanel != PhonePanel.NONE || uiState.isChannelZapperOpen
    val hasOpenOverlayOrSheet = hasOpenMenuDrawerOrZapper

    LaunchedEffect(activePhonePanel, uiState.isChannelZapperOpen) {
        viewModel.setOverlayDrawerOpen(activePhonePanel != PhonePanel.NONE || uiState.isChannelZapperOpen)
    }

    LaunchedEffect(uiState.isControlsVisible, hasOpenOverlayOrSheet) {
        if (!uiState.isControlsVisible && !hasOpenOverlayOrSheet) {
            hasFocusedHudChild = false
            runCatching { playerFocusRequester.requestFocus() }
        }
    }

    val isLiveMode = uiState.isLive

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                val nativeEvent = keyEvent.nativeKeyEvent
                if (nativeEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                handlePlayerRemoteKeyEvent(
                    keyCode = nativeEvent.keyCode,
                    isLive = isLiveMode,
                    isControlsVisible = uiState.isControlsVisible,
                    isTouchLocked = uiState.isTouchLocked,
                    onShowControlsOrTogglePlay = {
                        if (!uiState.isControlsVisible) {
                            viewModel.showControls()
                        } else {
                            viewModel.togglePlayPause()
                        }
                    },
                    onTogglePlayPause = { viewModel.togglePlayPause() },
                    onZapChannel = { offset -> viewModel.zapChannelOffset(offset) },
                    onSeekRelative = { seconds -> viewModel.seekRelative(seconds.toLong()) },
                    hasOpenOverlayOrSheet = hasOpenOverlayOrSheet,
                    hasFocusedHudChild = hasFocusedHudChild,
                    onOpenLiveChannelZapper = {
                        if (isLiveMode && activePhonePanel != PhonePanel.CHANNELS) {
                            activePhonePanel = PhonePanel.CHANNELS
                        }
                    },
                    onToggleTvSettingsDrawer = null
                )
            }
            .testTag("player_screen")
    ) {
        val screenWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenHeight = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // 1. Edge-to-Edge Media3 Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.player
                    useController = false
                    resizeMode = when (uiState.aspectRatioMode) {
                        AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                    subtitleView?.setFractionalTextSize(
                        androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * uiState.subtitleScaleFactor
                    )
                    subtitleView?.setStyle(uiState.subtitleAppearancePreset.toCaptionStyleCompat())
                }
            },
            update = { playerView ->
                playerView.player = viewModel.player
                playerView.resizeMode = when (uiState.aspectRatioMode) {
                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                playerView.subtitleView?.setFractionalTextSize(
                    androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * uiState.subtitleScaleFactor
                )
                playerView.subtitleView?.setStyle(uiState.subtitleAppearancePreset.toCaptionStyleCompat())
            },
            onRelease = { playerView ->
                playerView.player = null
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = uiState.videoZoomScale,
                    scaleY = uiState.videoZoomScale,
                    translationX = uiState.videoPanOffsetX,
                    translationY = uiState.videoPanOffsetY
                )
        )

        // 2. Gesture Layer (Tap to show/hide controls; Phone-only: Double-Tap +/-10s/+20s/+30s with ripple, Safe GestureZones Brightness/Volume/Scrub, Pinch Zoom)
        val currentVideoZoomScale by rememberUpdatedState(uiState.videoZoomScale)
        val currentIsLive by rememberUpdatedState(uiState.isLive)
        val currentIsTouchLocked by rememberUpdatedState(uiState.isTouchLocked)
        val currentIsChannelZapperOpen by rememberUpdatedState(uiState.isChannelZapperOpen)
        val currentIsHoldSpeedBoostActive by rememberUpdatedState(uiState.isHoldSpeedBoostActive)
        val currentScreenWidth by rememberUpdatedState(screenWidth)
        val densityObj = LocalDensity.current
        val densityValue = densityObj.density
        val layoutDirection = LocalLayoutDirection.current
        val haptic = LocalHapticFeedback.current
        val systemGestureInsets = WindowInsets.systemGestures
        val topSystemGestureInsetPx = systemGestureInsets.getTop(densityObj).toFloat()
        val bottomSystemGestureInsetPx = systemGestureInsets.getBottom(densityObj).toFloat()
        val leftSystemGestureInsetPx = systemGestureInsets.getLeft(densityObj, layoutDirection).toFloat()
        val rightSystemGestureInsetPx = systemGestureInsets.getRight(densityObj, layoutDirection).toFloat()
        val isLandscapeViewport = screenWidth >= screenHeight
        val isVodHoldSpeedEligible = !currentIsLive && (
            uiState.currentStream?.streamType.equals("movie", ignoreCase = true) ||
                uiState.currentStream?.streamType.equals("series", ignoreCase = true)
            )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .phoneHoldSpeedGesture(
                    enabled = activeEdition == SetPlayEdition.PHONE,
                    isEligibleVod = isVodHoldSpeedEligible,
                    isPlaying = uiState.isPlaying,
                    isTouchLocked = currentIsTouchLocked,
                    isZoomedIn = currentVideoZoomScale > 1.05f,
                    hasOpenPanel = hasOpenMenuDrawerOrZapper,
                    isLandscape = isLandscapeViewport,
                    screenWidthPx = screenWidth,
                    screenHeightPx = screenHeight,
                    density = densityValue,
                    topSystemGestureInsetPx = topSystemGestureInsetPx,
                    bottomSystemGestureInsetPx = bottomSystemGestureInsetPx,
                    leftSystemGestureInsetPx = leftSystemGestureInsetPx,
                    rightSystemGestureInsetPx = rightSystemGestureInsetPx,
                    videoBoxTopPx = 0f,
                    videoBoxBottomPx = screenHeight,
                    basePlaybackSpeed = uiState.playbackSpeed,
                    onBoostStart = {
                        val startedSpeed = viewModel.beginTemporarySpeedBoost()
                        if (startedSpeed != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        startedSpeed
                    },
                    onBoostSpeedChange = { speed ->
                        viewModel.updateTemporarySpeedBoost(speed)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onBoostEnd = {
                        viewModel.endTemporarySpeedBoost()
                    }
                )
                .pointerInput(activeEdition) {
                    detectTapGestures(
                        onTap = {
                            if (currentIsHoldSpeedBoostActive) return@detectTapGestures
                            if (currentIsTouchLocked) {
                                touchLockPillPeekTick++
                                isTouchLockPillVisible = true
                            } else if (currentIsChannelZapperOpen) {
                                viewModel.toggleChannelZapper(false)
                            } else {
                                viewModel.toggleControls()
                            }
                        },
                        onDoubleTap = { offset ->
                            if (activeEdition != SetPlayEdition.PHONE) return@detectTapGestures
                            if (currentIsTouchLocked) {
                                touchLockPillPeekTick++
                                isTouchLockPillVisible = true
                                return@detectTapGestures
                            }
                            if (!currentIsLive) {
                                val liveWidth = size.width.toFloat().takeIf { it > 1f } ?: currentScreenWidth
                                val sign = GestureZones.resolveDoubleTapSeekDirection(offset.x, liveWidth)
                                val cumulativeSec = doubleTapAccumulator.onSeekTap(
                                    directionSign = sign,
                                    nowMs = System.currentTimeMillis()
                                )
                                viewModel.seekRelative(if (sign < 0) -10L else 10L, revealControls = false)
                                doubleTapAccumulatedSec = kotlin.math.abs(cumulativeSec.toInt()).coerceAtLeast(10)
                                doubleTapRippleSide = sign
                                doubleTapRippleTick++
                            }
                        }
                    )
                }
                .pointerInput(activeEdition) {
                    if (activeEdition != SetPlayEdition.PHONE) return@pointerInput
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (currentIsTouchLocked) return@detectTransformGestures
                        if (abs(zoom - 1.0f) > 0.01f || currentVideoZoomScale > 1.02f) {
                            viewModel.onTransformGesture(zoom, pan.x, pan.y)
                        }
                    }
                }
                .phoneSafeDragGestures(
                    enabled = activeEdition == SetPlayEdition.PHONE,
                    isTouchLocked = currentIsTouchLocked,
                    isZoomedIn = currentVideoZoomScale > 1.05f,
                    isLive = currentIsLive,
                    isLandscape = isLandscapeViewport,
                    screenWidthPx = screenWidth,
                    screenHeightPx = screenHeight,
                    density = densityValue,
                    topSystemGestureInsetPx = topSystemGestureInsetPx,
                    bottomSystemGestureInsetPx = bottomSystemGestureInsetPx,
                    leftSystemGestureInsetPx = leftSystemGestureInsetPx,
                    rightSystemGestureInsetPx = rightSystemGestureInsetPx,
                    videoBoxTopPx = 0f,
                    videoBoxBottomPx = screenHeight,
                    onBrightnessDelta = { delta ->
                        viewModel.onBrightnessSwipe(delta, activity)
                    },
                    onVolumeDelta = { delta ->
                        viewModel.onVolumeSwipeRatio(delta)
                    },
                    onScrubDeltaSeconds = { sec ->
                        viewModel.onScrubSwipe(sec)
                    },
                    onScrubFinished = {
                        viewModel.onScrubComplete()
                    },
                    isHoldSpeedActive = uiState.isHoldSpeedBoostActive
                )
        )

        // 2b. Double-Tap Left/Right Seek Ripple Indicator (-10s / +10s) on VOD Playback
        AnimatedVisibility(
            visible = !uiState.isLive && doubleTapRippleSide == -1,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp)
                .testTag("player_double_tap_rewind_ripple")
        ) {
            Surface(
                color = Color(0x990A0E17),
                shape = CircleShape,
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastRewind,
                        contentDescription = "Rewind",
                        tint = AmberGold,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "-${doubleTapAccumulatedSec.coerceAtLeast(10)}s",
                        color = PlayerTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !uiState.isLive && doubleTapRippleSide == 1,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 36.dp)
                .testTag("player_double_tap_forward_ripple")
        ) {
            Surface(
                color = Color(0x990A0E17),
                shape = CircleShape,
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastForward,
                        contentDescription = "Forward",
                        tint = AmberGold,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "+${doubleTapAccumulatedSec.coerceAtLeast(10)}s",
                        color = PlayerTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2c. Mobile VOD Hold-and-Slide Temporary Playback Speed Boost Pill (PH-39)
        AnimatedVisibility(
            visible = activeEdition == SetPlayEdition.PHONE && uiState.temporaryBoostSpeed != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        ) {
            PhoneHoldSpeedBoostPill(
                speed = uiState.temporaryBoostSpeed ?: 2.0f
            )
        }

        // 3. Clean Cinema Subtitle Overlay (Movies & Series)
        val subtitleBottomPad by animateDpAsState(
            targetValue = if (uiState.isControlsVisible && !uiState.isTouchLocked) 96.dp else 24.dp,
            animationSpec = tween(200),
            label = "subtitle_bottom_pad"
        )
        if (!uiState.isLive && !uiState.currentSubtitleText.isNullOrBlank()) {
            val isLandscapeSidePanelOpen = effectiveActivePanel != PhonePanel.NONE && isLandscapeViewport
            val subtitleEndPad = if (isLandscapeSidePanelOpen) {
                ((screenWidth / densityValue.coerceAtLeast(1f)) * 0.42f).dp.coerceIn(280.dp, 380.dp)
            } else {
                36.dp
            }
            val effectiveSubtitleBottomPad = if (isLandscapeSidePanelOpen) {
                maxOf(subtitleBottomPad, 24.dp)
            } else {
                subtitleBottomPad
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = subtitleEndPad, bottom = effectiveSubtitleBottomPad)
                    .testTag("player_active_subtitle_overlay")
            ) {
                val preset = uiState.subtitleAppearancePreset
                Surface(
                    color = Color(preset.backgroundColorArgb),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = uiState.currentSubtitleText!!,
                        color = Color(preset.textColorArgb),
                        fontSize = (19f * uiState.subtitleScaleFactor).sp,
                        lineHeight = (25f * uiState.subtitleScaleFactor).sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color(preset.edgeColorArgb),
                                offset = Offset(0f, 1.5f),
                                blurRadius = if (preset == SubtitleAppearancePreset.HIGH_CONTRAST) 2f else 5f
                            )
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // (12s start-of-playback subtitle language prompt removed per T-047: persisted TrackSelectionParameters applied silently)


        // 3c. Brief Confirmation Pill When Online Subtitles Activate
        if (!uiState.isLive && !uiState.subtitleActivationBannerMessage.isNullOrBlank()) {
            Surface(
                color = Color(0xD90A0E17),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        activePhonePanel = PhonePanel.SUBTITLES
                    }
                    .testTag("subtitle_active_confirmation_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ClosedCaption,
                        contentDescription = "Active Subtitles",
                        tint = AmberGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = uiState.subtitleActivationBannerMessage!!,
                        color = PlayerTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 3d. Flagship In-Player Live Goal Alert Banner (strictly Live Sport channels per D4)
        AnimatedVisibility(
            visible = isSportsLive && activeGoalAlert != null,
            enter = fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut(tween(200)) + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .displayCutoutPadding()
                .padding(top = 64.dp, end = 20.dp, start = 20.dp)
                .testTag("player_live_goal_alert_banner")
        ) {
            activeGoalAlert?.let { alert ->
                Surface(
                    color = Color(0xEB0A141E),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.2.dp, AmberGold),
                    shadowElevation = 14.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.widthIn(max = 260.dp)) {
                            Text(
                                text = "⚽ GOAL! ${alert.homeTeamName} ${alert.homeScore} - ${alert.awayScore} ${alert.awayTeamName}",
                                color = PlayerTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${alert.scoringTeamName} scored • ${alert.minuteLabel} • ${alert.match.beinChannel}",
                                color = PaleGold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (onWatchGoalMatch != null) {
                            Surface(
                                color = AmberGold,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Watch",
                                        tint = Color.Black,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "Watch",
                                        color = Color.Black,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3f. 3-Stage Quality-Tier Fallback Notice Pill ("⚡ Quality adjusted to ... for stream stability")
        if (!uiState.qualityFallbackNotice.isNullOrBlank()) {
            Surface(
                color = Color(0xEB0A141E),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.65f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
                    .testTag("player_quality_fallback_notice")
            ) {
                Text(
                    text = uiState.qualityFallbackNotice!!,
                    color = PaleGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // 3g. Series 90% "Up Next" 10-Second Countdown & Auto-Play Card (`player_next_episode_card`)
        val nextEpPlayNowFocusRequester = remember { FocusRequester() }
        LaunchedEffect(uiState.showNextEpisodePrompt, uiState.nextSeriesEpisodeStream?.streamId, activeEdition) {
            if (uiState.showNextEpisodePrompt && uiState.nextSeriesEpisodeStream != null && activeEdition == SetPlayEdition.TV) {
                runCatching { nextEpPlayNowFocusRequester.requestFocus() }
            }
        }
        AnimatedVisibility(
            visible = uiState.showNextEpisodePrompt && uiState.nextSeriesEpisodeStream != null,
            enter = fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut(tween(200)) + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .displayCutoutPadding()
                .padding(
                    end = 24.dp,
                    start = 24.dp,
                    bottom = if (uiState.isControlsVisible && !uiState.isTouchLocked) 104.dp else 32.dp
                )
                .testTag("player_next_episode_card")
        ) {
            uiState.nextSeriesEpisodeStream?.let { nextStream ->
                val cleanNextTitle = remember(nextStream.name) {
                    StreamMetadataParser.cleanDisplayTitle(nextStream.name).ifBlank { nextStream.name }
                }
                Surface(
                    color = Color(0xF20B1622),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.2.dp, AmberGold),
                    shadowElevation = 16.dp,
                    modifier = Modifier.widthIn(max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Up Next (${uiState.nextEpisodeCountdownSec}s): $cleanNextTitle",
                            color = PlayerTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = AmberGold,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .focusRequester(nextEpPlayNowFocusRequester)
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(50),
                                        onClick = { viewModel.playNextSeriesEpisode() }
                                    )
                                    .testTag("player_next_episode_play_now_btn")
                            ) {
                                Text(
                                    text = "▶ Play Now",
                                    color = Color.Black,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }

                            Surface(
                                color = Color.White.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(50),
                                        onClick = { viewModel.cancelNextEpisodePrompt() }
                                    )
                                    .testTag("player_next_episode_cancel_btn")
                            ) {
                                Text(
                                    text = "Cancel",
                                    color = PlayerTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3h. Series Complete / "Back to Episodes" Card (when series finale ends with no next episode)
        val backToEpisodesFocusRequester = remember { FocusRequester() }
        LaunchedEffect(uiState.isSeriesComplete, activeEdition) {
            if (uiState.isSeriesComplete && activeEdition == SetPlayEdition.TV) {
                runCatching { backToEpisodesFocusRequester.requestFocus() }
            }
        }
        AnimatedVisibility(
            visible = uiState.isSeriesComplete && !uiState.showNextEpisodePrompt,
            enter = fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut(tween(200)) + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .displayCutoutPadding()
                .padding(
                    end = 24.dp,
                    start = 24.dp,
                    bottom = if (uiState.isControlsVisible && !uiState.isTouchLocked) 104.dp else 32.dp
                )
                .testTag("player_series_complete_card")
        ) {
            Surface(
                color = Color(0xF20B1622),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.2.dp, AmberGold),
                shadowElevation = 16.dp,
                modifier = Modifier.widthIn(max = 360.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "End of Series",
                        color = PlayerTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .focusRequester(backToEpisodesFocusRequester)
                            .tvFocusablePill(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(50),
                                onClick = onBack
                            )
                            .testTag("player_back_to_episodes_btn")
                    ) {
                        Text(
                            text = "Back to Episodes",
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // 4. Edge-Anchored Vertical Level Bar HUD (Brightness Left / Volume Right) + Center Scrub Pill
        PhoneEdgeLevelBarHud(
            visible = uiState.gestureBrightness != null,
            icon = Icons.Default.BrightnessMedium,
            label = "${uiState.brightnessPercent}%",
            progressFraction = (uiState.brightnessPercent / 100f).coerceIn(0f, 1f),
            isLeftEdge = true,
            customIcon = { MinimalSunHudIcon(resolveBrightnessHudLevel(uiState.brightnessPercent)) },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp)
                .testTag("phone_brightness_level_hud")
        )

        val volPct = (uiState.gestureVolume ?: uiState.volumePercent).coerceIn(0, 100)
        PhoneEdgeLevelBarHud(
            visible = uiState.gestureVolume != null,
            icon = if (volPct == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            label = "$volPct%",
            progressFraction = (volPct / 100f).coerceIn(0f, 1f),
            isLeftEdge = false,
            isMuted = (volPct == 0),
            customIcon = { MinimalVolumeHudIcon(resolveVolumeHudLevel(volPct)) },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 24.dp)
                .testTag("phone_volume_level_hud")
        )

        if (uiState.gestureSeekSeconds != null) {
            val sec = uiState.gestureSeekSeconds!!
            val prefix = if (sec >= 0) "+$sec" else "$sec"
            MinimalGesturePill(
                icon = if (sec >= 0) Icons.Default.FastForward else Icons.Default.FastRewind,
                label = "${prefix}s",
                progress = null,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Pinch-to-Zoom Reset Pill (only visible when zoomed in)
        if (uiState.videoZoomScale > 1.02f) {
            Surface(
                color = Color(0xBF000000),
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
                    .clickable { viewModel.resetZoomAndPan() }
                    .testTag("player_reset_zoom_pill")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ZoomOutMap, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${String.format(Locale.US, "%.1fx", uiState.videoZoomScale)} • Reset",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 5. Clean Buffering Spinner (only rendered standalone when center controls are hidden;
        //    when controls are visible, the spinner renders in place of the center Play/Pause button)
        if (uiState.isBuffering && uiState.error == null && !(uiState.isControlsVisible && !uiState.isTouchLocked)) {
            CircularProgressIndicator(
                color = AmberGold,
                trackColor = Color.White.copy(alpha = 0.18f),
                strokeWidth = 2.8.dp,
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.Center)
            )
        }

        // 6. Subtle Error Banner with Retry
        if (uiState.error != null) {
            Surface(
                color = Color(0xE6180B0D),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, LiveRed.copy(alpha = 0.6f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp, start = 24.dp, end = 24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = uiState.error!!,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    val hasBackupSources = shouldShowMobilePlayerControls(activeEdition) &&
                        uiState.isLive &&
                        (
                            maxOf(uiState.resolvedChannelSources.size, uiState.alternateQualityFeeds.size) > 1 ||
                                uiState.otherRegionChannelSources.isNotEmpty()
                            )
                    if (hasBackupSources) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(6.dp),
                                    onClick = { activePhonePanel = PhonePanel.QUALITY }
                                )
                                .testTag("player_error_switch_source_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Bolt, contentDescription = null, tint = AmberGold, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Switch Source", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusablePill(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(6.dp),
                                onClick = { viewModel.retryCurrentStream() }
                            )
                            .testTag("player_retry_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 7. 600ms Long-Press Touch Lock Capsule (Phone & Tablet touch edition only)
        PhoneTouchLockOverlay(
            visible = shouldShowMobilePlayerControls(activeEdition) &&
                uiState.isTouchLocked &&
                (isTouchLockPillVisible || uiState.isControlsVisible),
            onUnlockControls = {
                viewModel.toggleTouchLock()
            }
        )

        // 8. Clean, Simple, Professional Cinema Player Controls Overlay
        AnimatedVisibility(
            visible = uiState.isControlsVisible && !uiState.isTouchLocked && effectiveActivePanel == PhonePanel.NONE,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { focusState ->
                        hasFocusedHudChild = focusState.hasFocus
                    }
            ) {
                // Dedicated Top and Bottom Vertical Gradient Scrims behind Phone HUD bars
                PhonePlayerTopScrim(
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                PhonePlayerBottomScrim(
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                // =========================================================================
                // A. CLEAN MINIMAL TOP BAR (Frameless on subtle top gradient, >=48dp touch targets)
                // =========================================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .displayCutoutPadding()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusableControl(
                                accentColor = AmberGold,
                                shape = CircleShape,
                                onClick = onBack
                            )
                            .testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = PlayerTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Title + Subtle Single-Line Metadata
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        val rawStreamName = uiState.currentStream?.name ?: "Stream"
                        val cleanedStreamTitle = remember(rawStreamName) {
                            StreamMetadataParser.cleanDisplayTitle(rawStreamName)
                        }
                        val regionBadge = remember(rawStreamName) {
                            StreamMetadataParser.extractRegionOrLangBadge(rawStreamName)
                        }
                        val parsedQualityBadge = remember(rawStreamName) {
                            StreamMetadataParser.extractQualityBadge(rawStreamName)
                        }

                        Text(
                            text = cleanedStreamTitle,
                            color = PlayerTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val subtitleMeta = buildString {
                            if (!uiState.isLive && uiState.activeWyzieOption != null) {
                                append("CC: ${uiState.activeWyzieOption!!.languageDisplay}")
                            } else if (regionBadge != null) {
                                append(regionBadge)
                            }
                            val specs = listOf(
                                uiState.resolutionLabel.ifEmpty { parsedQualityBadge.orEmpty() },
                                uiState.videoCodecLabel,
                                uiState.audioCodecLabel,
                                uiState.fpsLabel
                            ).filter { it.isNotEmpty() }
                            if (specs.isNotEmpty()) {
                                if (isNotEmpty()) append("  •  ")
                                append(specs.joinToString(" • "))
                            }
                        }

                        if (subtitleMeta.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = subtitleMeta,
                                color = PlayerTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Top-Right Clean Utility Icons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // 1-Tap "📺 Send to TV" Handover Pill (Phone Edition ONLY)
                        if (activeEdition == SetPlayEdition.PHONE && canSendToTv && onSendToTv != null) {
                            Surface(
                                color = AmberGold.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, AmberGold),
                                modifier = Modifier
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(50),
                                        onClick = onSendToTv
                                    )
                                    .testTag("player_send_to_tv_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tv,
                                        contentDescription = "Send to TV",
                                        tint = AmberGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "📺 Send to TV",
                                        color = AmberGold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                        // Previous Channel Recall (Live TV only)
                        if (uiState.previousStream != null) {
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(50),
                                        onClick = { viewModel.recallPreviousChannel() }
                                    )
                                    .testTag("player_recall_channel_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Replay,
                                        contentDescription = "Recall",
                                        tint = PlayerTextPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Recall",
                                        color = PlayerTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Top-Right Utility Micro-Backdrop (Channels, Favorite, PiP) for legibility over bright watermarks
                        Surface(
                            color = Color(0x470B0E14),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                                // Channel List Drawer (Live TV only — opens Live Channel browser via PhonePanelHost)
                                if (uiState.isLive && (zapperChannelList.isNotEmpty() || uiState.siblingChannels.isNotEmpty())) {
                                    val isChannelsOpen = activePhonePanel == PhonePanel.CHANNELS || uiState.isChannelZapperOpen
                                    IconButton(
                                        onClick = {
                                            if (isChannelsOpen) {
                                                activePhonePanel = PhonePanel.NONE
                                                viewModel.toggleChannelZapper(false)
                                            } else {
                                                activePhonePanel = PhonePanel.CHANNELS
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .tvFocusableControl(
                                                accentColor = AmberGold,
                                                shape = CircleShape,
                                                onClick = {
                                                    if (isChannelsOpen) {
                                                        activePhonePanel = PhonePanel.NONE
                                                        viewModel.toggleChannelZapper(false)
                                                    } else {
                                                        activePhonePanel = PhonePanel.CHANNELS
                                                    }
                                                }
                                            )
                                            .testTag("player_zapper_drawer_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                                            contentDescription = "Channels",
                                            tint = if (isChannelsOpen) AmberGold else PlayerTextPrimary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }

                                // Favorite Toggle
                                val isFav = uiState.currentStream?.isFavorite == true
                                IconButton(
                                    onClick = { uiState.currentStream?.let { onToggleFavorite(it) } },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .tvFocusableControl(
                                            accentColor = AmberGold,
                                            shape = CircleShape,
                                            onClick = { uiState.currentStream?.let { onToggleFavorite(it) } }
                                        )
                                        .testTag("player_favorite_button")
                                ) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Favorite",
                                        tint = if (isFav) AmberGold else PlayerTextPrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }

                                // In-App Picture-in-Picture (Phone & Tablet touch edition only)
                                if (shouldShowMobilePlayerControls(activeEdition)) {
                                    IconButton(
                                        onClick = { onEnterInAppPip() },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .tvFocusableControl(
                                                accentColor = AmberGold,
                                                shape = CircleShape,
                                                onClick = { onEnterInAppPip() }
                                            )
                                            .testTag("player_pip_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PictureInPictureAlt,
                                            contentDescription = "Picture in Picture",
                                            tint = PlayerTextPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // =========================================================================
                // B. MINIMAL CENTER PLAYBACK CONTROLS (Netflix / Apple TV+ Style)
                // =========================================================================
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.isLive && uiState.siblingChannels.size > 1) {
                        CleanCenterCircleButton(
                            icon = Icons.Default.SkipPrevious,
                            contentDescription = "Previous Channel",
                            sizeDp = 48,
                            iconSizeDp = 24,
                            onClick = { viewModel.zapChannelOffset(-1) },
                            modifier = Modifier.testTag("player_prev_channel")
                        )
                    } else if (!uiState.isLive) {
                        CleanCenterCircleButton(
                            icon = Icons.Default.FastRewind,
                            contentDescription = "Rewind 10 seconds",
                            sizeDp = 48,
                            iconSizeDp = 24,
                            onClick = { viewModel.seekRelative(-10) },
                            modifier = Modifier.testTag("player_rewind_10")
                        )
                    }

                    // Primary Play / Pause Button (replaced in-place by centered spinner while buffering)
                    if (uiState.isBuffering && uiState.error == null) {
                        Box(
                            modifier = Modifier.size(64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = AmberGold,
                                trackColor = Color.White.copy(alpha = 0.18f),
                                strokeWidth = 2.8.dp,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    } else {
                        CleanCenterCircleButton(
                            icon = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                            sizeDp = 64,
                            iconSizeDp = 32,
                            isPrimary = true,
                            onClick = { viewModel.togglePlayPause() },
                            modifier = Modifier.testTag("player_play_pause")
                        )
                    }

                    if (!uiState.isLive) {
                        CleanCenterCircleButton(
                            icon = Icons.Default.FastForward,
                            contentDescription = "Forward 10 seconds",
                            sizeDp = 48,
                            iconSizeDp = 24,
                            onClick = { viewModel.seekRelative(10) },
                            modifier = Modifier.testTag("player_forward_10")
                        )
                    } else if (uiState.isLive && uiState.siblingChannels.size > 1) {
                        CleanCenterCircleButton(
                            icon = Icons.Default.SkipNext,
                            contentDescription = "Next Channel",
                            sizeDp = 48,
                            iconSizeDp = 24,
                            onClick = { viewModel.zapChannelOffset(1) },
                            modifier = Modifier.testTag("player_next_channel")
                        )
                    }
                }

                // =========================================================================
                // C. CLEAN BOTTOM TIMELINE & MAX-4-CHIP + MORE UTILITY BAR
                // =========================================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    // 1. Sleek Cinema Progress Line (VOD) OR Minimal Live Status Line (Live TV)
                    if (!uiState.isLive) {
                        PlayerTimelineHudRow(
                            viewModel = viewModel,
                            fallbackDurationMs = uiState.durationMs
                        )
                    } else {
                        // Clean Live Broadcast Row (Authentic Stream Specs, No EPG Clutter)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(LiveRed, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "LIVE BROADCAST",
                                color = PlayerTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )

                            Spacer(modifier = Modifier.weight(1f))

                            Text(
                                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
                                color = PlayerTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val primarySourcesCount = uiState.resolvedChannelSources.size.coerceAtLeast(
                        uiState.alternateQualityFeeds.size
                    )
                    val hasAnyAlternateSources = primarySourcesCount > 1 ||
                        uiState.otherRegionChannelSources.isNotEmpty()
                    val primaryChips = remember(
                        uiState.isLive,
                        isSeriesStream,
                        seriesEpisodes.size,
                        uiState.audioTracks.size,
                        primarySourcesCount,
                        hasAnyAlternateSources,
                        uiState.currentStream?.tvArchive
                    ) {
                        resolvePhoneBottomChips(
                            isLive = uiState.isLive,
                            isSeries = isSeriesStream,
                            hasEpisodes = seriesEpisodes.isNotEmpty(),
                            audioTrackCount = uiState.audioTracks.size,
                            alternateFeedCount = if (hasAnyAlternateSources) {
                                primarySourcesCount.coerceAtLeast(2)
                            } else {
                                primarySourcesCount
                            },
                            hasCatchupArchive = uiState.currentStream?.tvArchive == 1
                        )
                    }

                    val hasActiveSub = uiState.activeWyzieOption != null ||
                        uiState.subtitleTracks.any { it.isSelected }

                    PhonePlayerBottomActionBar(
                        chips = primaryChips,
                        isSubtitlesActive = hasActiveSub,
                        subtitlesBadgeCode = uiState.activeWyzieOption?.languageCode,
                        playbackSpeed = uiState.playbackSpeed,
                        isSleepTimerActive = uiState.sleepTimerRemainingMinutes != null,
                        episodeCount = seriesEpisodes.size,
                        alternateFeedCount = primarySourcesCount.coerceAtLeast(1),
                        onOpenSubtitles = {
                            activePhonePanel = PhonePanel.SUBTITLES
                            viewModel.onSubtitlesMenuOpened()
                        },
                        onOpenAudio = { activePhonePanel = PhonePanel.AUDIO },
                        onOpenQuality = { activePhonePanel = PhonePanel.QUALITY },
                        onOpenCatchup = { activePhonePanel = PhonePanel.CATCHUP },
                        onOpenEpisodes = { activePhonePanel = PhonePanel.EPISODES },
                        onOpenSpeedOrSettings = { activePhonePanel = PhonePanel.SETTINGS },
                        onEngageTouchLock = { viewModel.toggleTouchLock() },
                        onOpenSettings = { activePhonePanel = PhonePanel.SETTINGS }
                    )
                }
            }
        }

        // 9. Unified Orientation-Aware PhonePanelHost (Floating Translucent Glass Landscape / Portrait Bottom Sheet)
        val liveChannelsFallback = if (zapperChannelList.isNotEmpty()) zapperChannelList else uiState.siblingChannels
        val liveChannelsCount = remember(
            tvBrowserState.channels,
            liveChannelsFallback,
            uiState.currentStream?.streamId,
            tvBrowserState.searchQuery
        ) {
            buildChannelPanelItems(
                channels = tvBrowserState.channels,
                fallbackChannels = liveChannelsFallback,
                currentStream = uiState.currentStream,
                searchQuery = tvBrowserState.searchQuery
            ).count { !StreamMetadataParser.isProviderSeparatorRow(it.name) }
        }
        var retainedPhonePanel by remember { mutableStateOf(effectiveActivePanel) }
        if (effectiveActivePanel != PhonePanel.NONE) {
            retainedPhonePanel = effectiveActivePanel
        }
        val panelTitle = when (effectiveActivePanel) {
            PhonePanel.NONE -> ""
            PhonePanel.CHANNELS -> if (liveChannelsCount > 0) "Live Channels · $liveChannelsCount" else "Live Channels"
            PhonePanel.EPISODES -> "Episodes (${seriesEpisodes.size})"
            PhonePanel.SUBTITLES -> "Subtitles"
            PhonePanel.AUDIO -> "Audio"
            PhonePanel.QUALITY -> {
                val feedsCount = maxOf(
                    uiState.resolvedChannelSources.size,
                    uiState.alternateQualityFeeds.size
                ).coerceAtLeast(1)
                "Sources ($feedsCount)"
            }
            PhonePanel.CATCHUP -> "Catchup & Timeshift"
            PhonePanel.SETTINGS -> "Player settings"
        }

        PhonePanelHost(
            activePanel = effectiveActivePanel,
            isLandscape = isLandscapeViewport,
            title = panelTitle,
            onDismiss = {
                activePhonePanel = PhonePanel.NONE
                if (uiState.isChannelZapperOpen) {
                    viewModel.toggleChannelZapper(false)
                }
            }
        ) {
            when (retainedPhonePanel) {
                PhonePanel.NONE -> Unit

                PhonePanel.CHANNELS -> {
                    PhoneChannelPanel(
                        browserState = tvBrowserState,
                        siblingFallbackChannels = liveChannelsFallback,
                        currentStream = uiState.currentStream,
                        onSelectCategory = { catId ->
                            viewModel.onTvBrowserCategoryFocused(playlist.id, catId, debounceMs = 0L)
                        },
                        onSearchQueryChanged = { query ->
                            viewModel.setTvBrowserSearchQuery(playlist.id, query)
                        },
                        onSelectChannel = { channel ->
                            viewModel.playStream(channel, playlist)
                        },
                        onAutoDismiss = {
                            activePhonePanel = PhonePanel.NONE
                            viewModel.toggleChannelZapper(false)
                        }
                    )
                }

                PhonePanel.EPISODES -> {
                    PhoneEpisodePanel(
                        episodes = seriesEpisodes,
                        currentStream = uiState.currentStream,
                        onSelectEpisode = { episode ->
                            activePhonePanel = PhonePanel.NONE
                            viewModel.playStream(episode, playlist)
                        }
                    )
                }

                PhonePanel.SUBTITLES -> {
                    PhoneSubtitlePanel(
                        uiState = uiState,
                        onSearchCustom = { query, season, episode ->
                            viewModel.searchOnlineSubtitles(query, season, episode)
                        },
                        onSelectLanguage = { langCode ->
                            viewModel.selectOnlineSubtitleLanguage(langCode)
                        },
                        onSelectWyzieOption = { option ->
                            viewModel.applyOnlineSubtitleOption(option) {
                                activePhonePanel = PhonePanel.NONE
                            }
                        },
                        onSelectEmbeddedTrack = { track ->
                            viewModel.selectSubtitleTrack(track)
                            activePhonePanel = PhonePanel.NONE
                        },
                        onTurnSubtitlesOff = {
                            viewModel.selectSubtitleTrack(null)
                            viewModel.clearOnlineSubtitles()
                            activePhonePanel = PhonePanel.NONE
                        },
                        onAdjustSyncOffset = { deltaMs ->
                            viewModel.adjustSubtitleSyncOffset(deltaMs)
                        },
                        onResetSyncOffset = {
                            viewModel.resetSubtitleSyncOffset()
                        },
                        onSelectScaleFactor = { scale ->
                            viewModel.setSubtitleScaleFactor(scale)
                        },
                        onSelectAppearancePreset = { preset ->
                            viewModel.selectSubtitleAppearancePreset(preset)
                        }
                    )
                }

                PhonePanel.AUDIO -> {
                    if (uiState.audioTracks.isEmpty()) {
                        Text(
                            text = uiState.unsupportedAudioNotice ?: "Default Audio Track",
                            color = if (uiState.unsupportedAudioNotice != null) LiveRed else PlayerTextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            items(uiState.audioTracks) { track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .tvFocusableControl(
                                            accentColor = AmberGold,
                                            shape = RoundedCornerShape(10.dp),
                                            onClick = {
                                                viewModel.selectAudioTrack(track)
                                                activePhonePanel = PhonePanel.NONE
                                            }
                                        )
                                        .padding(horizontal = 8.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = track.name,
                                        color = if (track.isSelected) AmberGold else PlayerTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (track.isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    if (track.isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = AmberGold, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                PhonePanel.QUALITY -> {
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
                    val otherRegionSources = uiState.otherRegionChannelSources
                    var showOtherRegions by remember(uiState.currentStream?.id) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_feed_switcher_sheet")
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                        ) {
                            itemsIndexed(
                                items = resolvedSources,
                                key = { _, src -> "primary_${src.stream.streamId}" }
                            ) { index, source ->
                                val isCurrent = source.isCurrent || source.stream.streamId == uiState.currentStream?.streamId
                                PhoneChannelSourceRow(
                                    source = source,
                                    isCurrent = isCurrent,
                                    showRegionPrefix = false,
                                    onClick = {
                                        viewModel.playStream(source.stream, playlist)
                                        activePhonePanel = PhonePanel.NONE
                                    }
                                )
                                if (index < resolvedSources.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.08f)
                                    )
                                }
                            }
                            if (otherRegionSources.isNotEmpty()) {
                                item(key = "other_regions_toggle") {
                                    if (resolvedSources.isNotEmpty()) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = Color.White.copy(alpha = 0.10f),
                                            modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White.copy(alpha = 0.05f))
                                            .tvFocusableControl(
                                                accentColor = AmberGold,
                                                shape = RoundedCornerShape(12.dp),
                                                onClick = { showOtherRegions = !showOtherRegions }
                                            )
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("player_other_regions_toggle"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Other Regions (${otherRegionSources.size})",
                                            color = PlayerTextSecondary,
                                            fontSize = 13.sp,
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
                                            tint = PlayerTextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (showOtherRegions) {
                                    itemsIndexed(
                                        items = otherRegionSources,
                                        key = { _, src -> "other_${src.stream.streamId}" }
                                    ) { index, source ->
                                        val isCurrent = source.isCurrent || source.stream.streamId == uiState.currentStream?.streamId
                                        PhoneChannelSourceRow(
                                            source = source,
                                            isCurrent = isCurrent,
                                            showRegionPrefix = true,
                                            onClick = {
                                                viewModel.playStream(source.stream, playlist)
                                                activePhonePanel = PhonePanel.NONE
                                            }
                                        )
                                        if (index < otherRegionSources.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = Color.White.copy(alpha = 0.08f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                PhonePanel.CATCHUP -> {
                    Button(
                        onClick = {
                            uiState.currentStream?.let { viewModel.playStream(it, playlist) }
                            activePhonePanel = PhonePanel.NONE
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = Color.Black),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Return to Live Broadcast", color = Color.Black, fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (uiState.catchupPrograms.isNotEmpty()) {
                        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            items(uiState.catchupPrograms) { prog ->
                                val durationMin = ((prog.endEpoch - prog.startEpoch) / 60).toInt().coerceAtLeast(15)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(PlayerSheetCardBg)
                                        .tvFocusableControl(
                                            accentColor = AmberGold,
                                            shape = RoundedCornerShape(8.dp),
                                            onClick = {
                                                uiState.currentStream?.let { stream ->
                                                    viewModel.playStream(stream, playlist, prog.startEpoch, durationMin)
                                                }
                                                activePhonePanel = PhonePanel.NONE
                                            }
                                        )
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(prog.title, color = PlayerTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = "${sdf.format(Date(prog.startEpoch * 1000))} ($durationMin min)",
                                            color = PlayerTextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = AmberGold)
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No archive programs available",
                            color = PlayerTextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                }

                PhonePanel.SETTINGS -> {
                    PhoneSettingsPanel(
                        isLive = uiState.isLive,
                        playbackSpeed = uiState.playbackSpeed,
                        sleepTimerRemainingMinutes = uiState.sleepTimerRemainingMinutes,
                        aspectRatioMode = uiState.aspectRatioMode,
                        isLandscapeLocked = uiState.isLandscapeLocked,
                        isAutoRotateEnabled = uiState.isAutoRotateEnabled,
                        onSelectPlaybackSpeed = { speed ->
                            viewModel.setPlaybackSpeed(speed)
                        },
                        onSelectSleepTimerMinutes = { mins ->
                            viewModel.setSleepTimer(mins)
                        },
                        onSelectAspectRatio = { targetMode ->
                            var safety = 0
                            while (viewModel.uiState.value.aspectRatioMode != targetMode && safety < 4) {
                                viewModel.toggleAspectRatio()
                                safety++
                            }
                        },
                        onToggleOrientation = {
                            viewModel.toggleScreenOrientation(activity)
                        },
                        onActivateTouchLock = {
                            activePhonePanel = PhonePanel.NONE
                            viewModel.toggleTouchLock()
                        },
                        audioSyncOffsetMs = uiState.audioSyncOffsetMs,
                        onAdjustAudioSyncOffset = { deltaMs ->
                            viewModel.adjustAudioSyncOffsetMs(deltaMs)
                        },
                        onResetAudioSyncOffset = {
                            viewModel.resetAudioSyncOffset()
                        }
                    )
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerAdaptiveOverlayContainer(
    activeEdition: SetPlayEdition,
    title: String,
    subtitle: String = "",
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (activeEdition == SetPlayEdition.TV) {
        Box(modifier = modifier.fillMaxSize()) {
            TvRightSideDrawer(
                visible = true,
                title = title,
                subtitle = subtitle,
                widthDp = 420.dp,
                onDismiss = onDismiss
            ) {
                content()
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = PlayerSheetBg,
            modifier = modifier
        ) {
            content()
        }
    }
}

/**
 * Isolated 4 Hz playback timeline & timecode HUD: collects `viewModel.playbackProgress` locally
 * so only this Row recomposes every 250ms while `MainAppContent` and `PlayerScreen` stay idle.
 */
@OptIn(UnstableApi::class)
@Composable
private fun PlayerTimelineHudRow(
    viewModel: PlayerViewModel,
    fallbackDurationMs: Long
) {
    val progress by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val effectiveDurationMs = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = formatTime(progress.currentPositionMs),
            color = PlayerTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            style = TabularNumeralTextStyle
        )

        CinemaTimelineScrubber(
            positionMs = progress.currentPositionMs,
            durationMs = effectiveDurationMs,
            onSeekTo = { targetMs -> viewModel.seekToPosition(targetMs) },
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .testTag("player_timeline_slider")
        )

        Text(
            text = formatTime(effectiveDurationMs),
            color = PlayerTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            style = TabularNumeralTextStyle
        )
    }
}

/**
 * Custom thin cinema timeline scrubber (replaces the bulky default Material3 Slider).
 */
@Composable
private fun CinemaTimelineScrubber(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val currentFraction = if (isDragging) {
        dragFraction.coerceIn(0f, 1f)
    } else {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { size ->
                trackWidthPx = size.width.toFloat().coerceAtLeast(1f)
            }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                    onSeekTo((frac * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val target = (dragFraction * safeDuration).toLong()
                        isDragging = false
                        onSeekTo(target)
                    },
                    onDragCancel = {
                        isDragging = false
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackHeight = 3.5.dp.toPx()
            val centerY = size.height / 2f
            val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Unplayed background track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.26f),
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = cornerRadius
            )

            // Active played track
            val activeWidth = (size.width * currentFraction).coerceIn(0f, size.width)
            if (activeWidth > 0f) {
                drawRoundRect(
                    color = AmberGold,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = cornerRadius
                )
            }

            // Sleek circular thumb
            val thumbRadius = if (isDragging) 7.5.dp.toPx() else 5.5.dp.toPx()
            drawCircle(
                color = AmberGold,
                radius = thumbRadius,
                center = Offset(activeWidth, centerY)
            )
        }
    }
}

/**
 * Clean, understated circular center transport button (Netflix / Apple TV+ style).
 */
@Composable
private fun CleanCenterCircleButton(
    icon: ImageVector,
    contentDescription: String,
    sizeDp: Int,
    iconSizeDp: Int,
    isPrimary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = if (isPrimary) 0.44f else 0.28f),
        shape = CircleShape,
        border = BorderStroke(
            width = 1.dp,
            color = Color.White.copy(alpha = if (isPrimary) 0.24f else 0.14f)
        ),
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .tvFocusableControl(
                accentColor = AmberGold,
                shape = CircleShape,
                focusedScale = 1.08f,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(iconSizeDp.dp)
            )
        }
    }
}

/**
 * Left Primary Labeled HUD Pill (Subtitles, Audio, Quality, Catchup).
 */
@Composable
private fun PrimaryLabeledHudPill(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (isActive) AmberGold else PlayerTextPrimary
    Surface(
        color = if (isActive) AmberGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .tvFocusablePill(
                accentColor = AmberGold,
                shape = RoundedCornerShape(50),
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = tint,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/**
 * Right Compact Icon HUD Pill (Aspect Ratio, Speed, Buffer, Sleep, Rotate, Lock).
 */
@Composable
private fun CompactIconHudPill(
    icon: ImageVector,
    contentDescription: String,
    badgeText: String? = null,
    isActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (isActive) AmberGold else PlayerTextPrimary
    Surface(
        color = if (isActive) AmberGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.09f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .tvFocusablePill(
                accentColor = AmberGold,
                shape = RoundedCornerShape(50),
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = if (badgeText != null) 10.dp else 9.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(17.dp)
            )
            if (!badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = badgeText,
                    color = tint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Minimal gesture feedback pill shown only while actively swiping brightness, volume, or timeline.
 */
@Composable
private fun MinimalGesturePill(
    icon: ImageVector,
    label: String,
    progress: Float?,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xCC0D1017),
        shape = RoundedCornerShape(50),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AmberGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (progress != null) {
                Spacer(modifier = Modifier.width(10.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = AmberGold,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier
                        .width(72.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

/**
 * Clean 2-Step Online Subtitles Sheet (Powered by Wyzie Subs API):
 * - Step 1: Choose Language
 * - Step 2: Select Subtitle Option to start watching immediately
 */
@ExperimentalMaterial3Api
@Composable
internal fun WyzieSubtitleStudioSheet(
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onSearchCustom: (String, Int?, Int?) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectWyzieOption: (WyzieSubtitleOption) -> Unit,
    onSelectEmbeddedTrack: (TrackItem) -> Unit,
    onTurnSubtitlesOff: () -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onResetSyncOffset: () -> Unit,
    onSelectScaleFactor: (Float) -> Unit,
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE
) {
    val isSeries = uiState.currentStream?.streamType?.equals("series", ignoreCase = true) == true
    var searchInput by remember(uiState.resolvedMediaQuery?.cleanTitle) {
        mutableStateOf(uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty())
    }
    var seasonInput by remember(uiState.resolvedMediaQuery?.season) {
        mutableStateOf((uiState.resolvedMediaQuery?.season ?: 1).toString())
    }
    var episodeInput by remember(uiState.resolvedMediaQuery?.episode) {
        mutableStateOf((uiState.resolvedMediaQuery?.episode ?: 1).toString())
    }

    val selectedGroup = remember(uiState.wyzieLanguageGroups, uiState.selectedWyzieLanguageCode) {
        uiState.wyzieLanguageGroups.find { it.languageCode == uiState.selectedWyzieLanguageCode }
            ?: uiState.wyzieLanguageGroups.firstOrNull()
    }

    PlayerAdaptiveOverlayContainer(
        activeEdition = activeEdition,
        title = "Subtitles",
        subtitle = uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty(),
        onDismiss = onDismiss
    ) {
        WyzieSubtitleStudioPanelContent(
            uiState = uiState,
            onSearchCustom = onSearchCustom,
            onSelectLanguage = onSelectLanguage,
            onSelectWyzieOption = onSelectWyzieOption,
            onSelectEmbeddedTrack = onSelectEmbeddedTrack,
            onTurnSubtitlesOff = onTurnSubtitlesOff,
            onAdjustSyncOffset = onAdjustSyncOffset,
            onResetSyncOffset = onResetSyncOffset,
            onSelectScaleFactor = onSelectScaleFactor,
            activeEdition = activeEdition
        )
    }
}

@ExperimentalMaterial3Api
@Composable
internal fun WyzieSubtitleStudioPanelContent(
    uiState: PlayerUiState,
    onSearchCustom: (String, Int?, Int?) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectWyzieOption: (WyzieSubtitleOption) -> Unit,
    onSelectEmbeddedTrack: (TrackItem) -> Unit,
    onTurnSubtitlesOff: () -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onResetSyncOffset: () -> Unit,
    onSelectScaleFactor: (Float) -> Unit,
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE
) {
    val isSeries = uiState.currentStream?.streamType?.equals("series", ignoreCase = true) == true
    var searchInput by remember(uiState.resolvedMediaQuery?.cleanTitle) {
        mutableStateOf(uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty())
    }
    var seasonInput by remember(uiState.resolvedMediaQuery?.season) {
        mutableStateOf((uiState.resolvedMediaQuery?.season ?: 1).toString())
    }
    var episodeInput by remember(uiState.resolvedMediaQuery?.episode) {
        mutableStateOf((uiState.resolvedMediaQuery?.episode ?: 1).toString())
    }

    val selectedGroup = remember(uiState.wyzieLanguageGroups, uiState.selectedWyzieLanguageCode) {
        uiState.wyzieLanguageGroups.find { it.languageCode == uiState.selectedWyzieLanguageCode }
            ?: uiState.wyzieLanguageGroups.firstOrNull()
    }

    run {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (activeEdition == SetPlayEdition.TV) 0.dp else 4.dp, vertical = 6.dp)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Subtitles",
                        color = PlayerTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val matchedId = uiState.resolvedMediaQuery?.imdbId
                        ?: uiState.resolvedMediaQuery?.tmdbId?.let { "TMDB:$it" }
                    Text(
                        text = buildString {
                            append(uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name ?: "")
                            if (!matchedId.isNullOrBlank()) append(" • $matchedId")
                        },
                        color = PlayerTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Turn Subtitles Off
                val allOff = uiState.activeWyzieOption == null && uiState.subtitleTracks.none { it.isSelected }
                Surface(
                    color = if (allOff) AmberGold.copy(alpha = 0.2f) else PlayerSheetCardBg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.8.dp, if (allOff) AmberGold else Color.White.copy(alpha = 0.15f)),
                    modifier = Modifier
                        .tvFocusablePill(
                            accentColor = AmberGold,
                            shape = RoundedCornerShape(50),
                            onClick = { onTurnSubtitlesOff() }
                        )
                        .testTag("subtitle_off_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ClosedCaptionDisabled,
                            contentDescription = "Off",
                            tint = if (allOff) AmberGold else PlayerTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Off",
                            color = if (allOff) AmberGold else PlayerTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search Input Bar (for custom title / IMDb ID / Season / Episode)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = {
                        Text("Title or IMDb ID (tt...)", color = PlayerTextMuted, fontSize = 12.sp)
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PlayerTextPrimary,
                        unfocusedTextColor = PlayerTextPrimary,
                        focusedBorderColor = AmberGold,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                        focusedContainerColor = PlayerSheetCardBg,
                        unfocusedContainerColor = PlayerSheetCardBg
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wyzie_search_input")
                )

                if (isSeries) {
                    OutlinedTextField(
                        value = seasonInput,
                        onValueChange = { seasonInput = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("S", fontSize = 10.sp, color = PlayerTextSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlayerTextPrimary,
                            unfocusedTextColor = PlayerTextPrimary,
                            focusedBorderColor = AmberGold,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier.width(54.dp)
                    )
                    OutlinedTextField(
                        value = episodeInput,
                        onValueChange = { episodeInput = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text("E", fontSize = 10.sp, color = PlayerTextSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlayerTextPrimary,
                            unfocusedTextColor = PlayerTextPrimary,
                            focusedBorderColor = AmberGold,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier.width(56.dp)
                    )
                }

                Button(
                    onClick = {
                        onSearchCustom(
                            searchInput,
                            seasonInput.toIntOrNull(),
                            episodeInput.toIntOrNull()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = Color.Black
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier.testTag("wyzie_search_button")
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Search", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Subtitle Sync & Size Bar (visible when an online subtitle is active)
            if (uiState.activeWyzieOption != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PlayerSheetCardBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Sync ${String.format(Locale.US, "%+.1fs", uiState.subtitleSyncOffsetMs / 1000f)}",
                            color = PlayerTextSecondary,
                            fontSize = 12.sp
                        )
                        SmallTextButton(label = "-0.5s", onClick = { onAdjustSyncOffset(-500L) })
                        SmallTextButton(label = "+0.5s", onClick = { onAdjustSyncOffset(500L) })
                        if (uiState.subtitleSyncOffsetMs != 0L) {
                            SmallTextButton(label = "Reset", onClick = onResetSyncOffset)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(0.85f to "S", 1.0f to "M", 1.2f to "L", 1.4f to "XL").forEach { (scale, label) ->
                            val selected = abs(uiState.subtitleScaleFactor - scale) < 0.05f
                            Surface(
                                color = if (selected) AmberGold else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.clickable { onSelectScaleFactor(scale) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.Black else PlayerTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 1 (Language) & Step 2 (Subtitle Options)
            if (uiState.isSearchingOnlineSubtitles || uiState.isDownloadingSubtitle) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AmberGold, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (uiState.isDownloadingSubtitle) "Loading subtitle..." else "Searching subtitles...",
                            color = PlayerTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (uiState.wyzieLanguageGroups.isNotEmpty()) {
                Text(
                    text = "Language",
                    color = PlayerTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wyzie_language_row")
                ) {
                    items(uiState.wyzieLanguageGroups, key = { it.languageCode }) { group ->
                        val isSelected = selectedGroup?.languageCode == group.languageCode
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) AmberGold else PlayerSheetCardBg,
                            label = "lang_${group.languageCode}"
                        )
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) AmberGold else Color.White.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(50),
                                    onClick = { onSelectLanguage(group.languageCode) }
                                )
                                .testTag("wyzie_lang_${group.languageCode}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(text = group.flagEmoji, fontSize = 14.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = group.languageDisplay,
                                    color = if (isSelected) Color.Black else PlayerTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "(${group.options.size})",
                                    color = if (isSelected) Color.Black.copy(alpha = 0.7f) else PlayerTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (selectedGroup != null) {
                    Text(
                        text = "${selectedGroup.languageDisplay} Options",
                        color = PlayerTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .testTag("wyzie_options_list")
                    ) {
                        itemsIndexed(
                            selectedGroup.options,
                            key = { idx, opt -> "${opt.id}_$idx" }
                        ) { idx, option ->
                            val isOptionActive = uiState.activeWyzieOption?.url == option.url
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isOptionActive) AmberGold.copy(alpha = 0.16f) else PlayerSheetCardBg
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isOptionActive) AmberGold else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .tvFocusableControl(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onSelectWyzieOption(option) }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                                    .testTag("wyzie_option_${idx + 1}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${option.languageDisplay} #${idx + 1}  •  ${option.format}",
                                            color = if (isOptionActive) AmberGold else PlayerTextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Surface(
                                            color = when {
                                                option.source.equals("SubDL", ignoreCase = true) -> Color(0x2629D9C2)
                                                option.source.equals("OpenSubtitles", ignoreCase = true) -> Color(0x2663B3ED)
                                                else -> AmberGold.copy(alpha = 0.18f)
                                            },
                                            shape = RoundedCornerShape(4.dp),
                                            border = BorderStroke(
                                                width = 0.6.dp,
                                                color = when {
                                                    option.source.equals("SubDL", ignoreCase = true) -> Color(0x8829D9C2)
                                                    option.source.equals("OpenSubtitles", ignoreCase = true) -> Color(0x8863B3ED)
                                                    else -> AmberGold.copy(alpha = 0.55f)
                                                }
                                            )
                                        ) {
                                            Text(
                                                text = option.source.ifBlank { "Wyzie" },
                                                color = when {
                                                    option.source.equals("SubDL", ignoreCase = true) -> Color(0xFF5EEAD4)
                                                    option.source.equals("OpenSubtitles", ignoreCase = true) -> Color(0xFF90CDF4)
                                                    else -> PaleGold
                                                },
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                            )
                                        }
                                        if (option.isHearingImpaired) {
                                            Surface(
                                                color = Color.White.copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = "HI",
                                                    color = PlayerTextSecondary,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = option.mediaName,
                                        color = PlayerTextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                if (isOptionActive) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = AmberGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = "Apply",
                                        color = AmberGold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = uiState.onlineSubtitleStatusMessage
                        ?: "Enter the movie/series title or IMDb ID above and tap Search.",
                    color = PlayerTextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }

            // Embedded Stream Subtitle Tracks (if present in stream)
            if (uiState.subtitleTracks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Embedded Tracks",
                    color = PlayerTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.subtitleTracks) { track ->
                        val selected = track.isSelected && uiState.activeWyzieOption == null
                        Surface(
                            color = if (selected) AmberGold else PlayerSheetCardBg,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.clickable { onSelectEmbeddedTrack(track) }
                        ) {
                            Text(
                                text = track.name,
                                color = if (selected) Color.Black else PlayerTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SmallTextButton(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = PlayerTextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

internal fun formatTime(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

internal fun handlePlayerRemoteKeyEvent(
    keyCode: Int,
    isLive: Boolean,
    isControlsVisible: Boolean,
    isTouchLocked: Boolean,
    onShowControlsOrTogglePlay: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onZapChannel: (Int) -> Unit,
    onSeekRelative: (Int) -> Unit,
    hasOpenOverlayOrSheet: Boolean = false,
    hasFocusedHudChild: Boolean = false,
    onOpenLiveChannelZapper: (() -> Unit)? = null,
    onToggleTvSettingsDrawer: (() -> Unit)? = null
): Boolean {
    if (isTouchLocked) return false
    val delegateDpadToFocusedUi = hasOpenOverlayOrSheet || (isControlsVisible && hasFocusedHudChild)
    return when (keyCode) {
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_INFO -> {
            if (onToggleTvSettingsDrawer != null) {
                onToggleTvSettingsDrawer()
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            if (delegateDpadToFocusedUi) {
                false
            } else {
                onShowControlsOrTogglePlay()
                true
            }
        }
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
            onTogglePlayPause()
            true
        }
        KeyEvent.KEYCODE_CHANNEL_UP -> {
            if (isLive) {
                onZapChannel(1)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_CHANNEL_DOWN -> {
            if (isLive) {
                onZapChannel(-1)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (delegateDpadToFocusedUi) {
                false
            } else if (isLive && !isControlsVisible) {
                onZapChannel(1)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (delegateDpadToFocusedUi) {
                false
            } else if (isLive && !isControlsVisible) {
                onZapChannel(-1)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            if (delegateDpadToFocusedUi) {
                false
            } else if (isLive && !isControlsVisible && onOpenLiveChannelZapper != null) {
                onOpenLiveChannelZapper()
                true
            } else if (!isLive && !isControlsVisible) {
                onSeekRelative(-10)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (delegateDpadToFocusedUi) {
                false
            } else if (!isLive && !isControlsVisible) {
                onSeekRelative(10)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_MEDIA_REWIND -> {
            if (!isLive) {
                onSeekRelative(-10)
                true
            } else {
                false
            }
        }
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            if (!isLive) {
                onSeekRelative(10)
                true
            } else {
                false
            }
        }
        else -> false
    }
}

@Composable
private fun PhoneChannelSourceRow(
    source: ResolvedChannelSource,
    isCurrent: Boolean,
    showRegionPrefix: Boolean,
    onClick: () -> Unit
) {
    val cleanTitle = remember(source.stream.name) {
        StreamMetadataParser.cleanDisplayTitle(source.stream.name)
            .ifBlank { source.stream.name }
    }
    val qualityLabel = source.qualityBadge ?: "LIVE"
    val dotColor = sourceArchetypeDotColor(source.archetype)
    val baseBouquet = source.bouquetName.ifBlank { "Live Bouquet" }
    val bouquetSubtitle = if (showRegionPrefix && source.regionLabel.isNotBlank()) {
        "${source.regionLabel} • $baseBouquet"
    } else {
        baseBouquet
    }
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(rowShape)
            .background(if (isCurrent) AmberGold.copy(alpha = 0.14f) else Color.Transparent)
            .then(
                if (isCurrent) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = AmberGold.copy(alpha = 0.55f),
                        shape = rowShape
                    )
                } else {
                    Modifier
                }
            )
            .tvFocusableControl(
                accentColor = AmberGold,
                shape = rowShape,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FramelessChannelLogo(
            logoUrl = source.stream.streamIcon,
            channelName = source.stream.name,
            width = 46.dp,
            height = 28.dp,
            isPlaying = isCurrent
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cleanTitle,
                color = if (isCurrent) AmberGold else PlayerTextPrimary,
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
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
                    color = PlayerTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isCurrent) {
                    Text(
                        text = "• ON AIR",
                        color = LiveRed,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = qualityLabel,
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
                        color = PlayerTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal fun SubtitleAppearancePreset.toCaptionStyleCompat(): CaptionStyleCompat {
    val edgeType = if (this == SubtitleAppearancePreset.HIGH_CONTRAST) {
        CaptionStyleCompat.EDGE_TYPE_NONE
    } else {
        CaptionStyleCompat.EDGE_TYPE_OUTLINE
    }
    return CaptionStyleCompat(
        textColorArgb,
        backgroundColorArgb,
        android.graphics.Color.TRANSPARENT,
        edgeType,
        edgeColorArgb,
        null
    )
}

/**
 * D-Pad focusable Android TV Cinema Playback Settings controls for Audio Sync Offset
 * (`-500ms..+500ms` in `50ms` steps) and Auto Frame Rate (`Match Content Frame Rate`).
 */
@Composable
fun TvCinemaPlaybackSettingsSection(
    audioSyncOffsetMs: Int,
    tvAutoFrameRateEnabled: Boolean,
    onAdjustAudioSyncOffset: (Int) -> Unit,
    onResetAudioSyncOffset: () -> Unit,
    onToggleTvAutoFrameRate: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Audio Sync Offset Stepper (D-Pad focusable)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_audio_sync_controls"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Audio Sync",
                color = PaleGold,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )
            val isNonZero = audioSyncOffsetMs != 0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvCinemaActionChip(
                    label = "-50ms",
                    selected = false,
                    onClick = { onAdjustAudioSyncOffset(-PlayerTrackManager.AUDIO_SYNC_OFFSET_STEP_MS) },
                    modifier = Modifier.weight(1f)
                )
                TvCinemaActionChip(
                    label = PlayerTrackManager.formatAudioSyncOffsetLabel(audioSyncOffsetMs),
                    selected = isNonZero,
                    onClick = { if (isNonZero) onResetAudioSyncOffset() },
                    modifier = Modifier.weight(1.1f)
                )
                TvCinemaActionChip(
                    label = "+50ms",
                    selected = false,
                    onClick = { onAdjustAudioSyncOffset(PlayerTrackManager.AUDIO_SYNC_OFFSET_STEP_MS) },
                    modifier = Modifier.weight(1f)
                )
                if (isNonZero) {
                    TvCinemaActionChip(
                        label = "Reset",
                        selected = false,
                        onClick = onResetAudioSyncOffset,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }

        // Android TV Auto Frame Rate (AFR) Toggle (D-Pad focusable)
        Surface(
            color = if (tvAutoFrameRateEnabled) AmberGold.copy(alpha = 0.16f) else PlayerSheetCardBg,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (tvAutoFrameRateEnabled) AmberGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .tvFocusableAction(
                    accentColor = AmberGold,
                    shape = RoundedCornerShape(12.dp),
                    onClick = { onToggleTvAutoFrameRate(!tvAutoFrameRateEnabled) }
                )
                .testTag("tv_afr_toggle")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Match Content Frame Rate",
                        color = PlayerTextPrimary,
                        fontSize = TV_MIN_BODY_SP.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (tvAutoFrameRateEnabled) {
                            "Enabled (seamless TV refresh rate matching)"
                        } else {
                            "Off (default TV refresh rate)"
                        },
                        color = PlayerTextSecondary,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = if (tvAutoFrameRateEnabled) "ON" else "OFF",
                    color = if (tvAutoFrameRateEnabled) AmberGold else PlayerTextSecondary,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun TvCinemaActionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.22f) else PlayerSheetCardBg,
        shape = shape,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = shape,
                onClick = onClick
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = if (selected) AmberGold else PlayerTextPrimary,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}




