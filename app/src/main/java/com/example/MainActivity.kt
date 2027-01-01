package com.example

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import android.view.KeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TvBackResolution
import com.example.ui.theme.resolveTvBackAction
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.ui.components.SetPlayBrandLogo
import com.example.ui.components.SetPlayCompactEmblem
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.AppUpdateState
import com.example.data.remote.GitHubUpdateChecker
import com.example.ui.components.TvModalHost
import com.example.ui.components.SetPlaySectionNavIcon
import com.example.ui.components.resolveSetPlayLogoSpec
import com.example.ui.favorites.FavoritesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.home.KickoffSettingsHexGearIcon
import com.example.ui.livetv.LiveTvScreen
import com.example.ui.livetv.LiveTvViewModel
import com.example.ui.player.phone.MiniPlayerCard
import com.example.ui.parental.ParentalControlsScreen
import com.example.ui.parental.TvNumericPinPad
import com.example.ui.player.PlayerScreen
import com.example.ui.player.PlayerViewModel
import com.example.ui.playlists.PlaylistsScreen
import com.example.data.sync.SyncRole
import com.example.ui.sync.TvSyncCompanionBar
import com.example.ui.sync.TvSyncModalSheet
import com.example.ui.theme.AmberGold
import com.example.ui.theme.LocalBottomOverlayPadding
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.rememberReducedMotionState
import com.example.ui.theme.rememberSectionThemeState
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.theme.shouldShowPhoneBottomNav
import com.example.ui.theme.ArenaFloodlightLime
import com.example.ui.theme.Champagne
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.FavoritesBotanicalBorder
import com.example.ui.theme.FavoritesEvergreenSurface
import com.example.ui.theme.FavoritesObsidianBase
import com.example.ui.theme.FavoritesPaleMint
import com.example.ui.theme.FavoritesSagePrimary
import com.example.ui.theme.KickoffCeruleanBlue
import com.example.ui.theme.KickoffCoralRed
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffOceanBase
import com.example.ui.theme.KickoffOceanSurface
import com.example.ui.theme.KickoffPeachCream
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.data.repository.MatchStatus
import com.example.ui.theme.KickoffTropicalTeal
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.LiveRed
import com.example.ui.theme.MetalCharcoal
import com.example.ui.theme.MoviesAquamarine
import com.example.ui.theme.MoviesAtlanticTeal
import com.example.ui.theme.MoviesCyanTeal
import com.example.ui.theme.MoviesMintSpring
import com.example.ui.theme.MoviesSapphireNavy
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.PaleGold
import com.example.ui.theme.SeriesEmerald
import com.example.ui.theme.SeriesForestSurface
import com.example.ui.theme.SeriesIceAqua
import com.example.ui.theme.SeriesMistTeal
import com.example.ui.theme.SeriesPineBase
import com.example.ui.theme.SeriesSeaJade
import com.example.ui.theme.TvBroadcastScarlet
import com.example.ui.theme.TvCrimsonRose
import com.example.ui.theme.TvMidnightSlate
import com.example.ui.theme.TvPlumMagenta
import com.example.ui.theme.TvTwilightIndigo
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.vod.VodScreen
import com.example.ui.vod.VodTab
import com.example.ui.vod.VodViewModel
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.example.util.SecurityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val liveTvViewModel: LiveTvViewModel by viewModels()
    private val vodViewModel: VodViewModel by viewModels()

    private val isInSystemPipModeFlow = MutableStateFlow(false)

    @kotlin.OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val isInSystemPip by isInSystemPipModeFlow.collectAsStateWithLifecycle()
            MyApplicationTheme {
                MainAppContent(
                    mainViewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    liveTvViewModel = liveTvViewModel,
                    vodViewModel = vodViewModel,
                    isInSystemPipMode = isInSystemPip
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mainViewModel.refreshSyncedTvStatusOnResume()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val editionPolicy = com.example.util.EditionResolver.resolvePolicy(this)
        val playerState = playerViewModel.uiState.value
        val hasActiveStream = playerState.currentStream != null && playerState.isPlaying
        // On Android 12+ (API >= 31), setAutoEnterEnabled(true) handles seamless PiP entry;
        // on Android 8..11 (API 26..30), enter PiP via onUserLeaveHint fallback.
        if (editionPolicy.allowSystemPip &&
            hasActiveStream &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        ) {
            val videoSize = runCatching { playerViewModel.player.videoSize }.getOrNull()
            com.example.ui.player.phone.PipController.enterSystemPipNow(
                activity = this,
                editionPolicy = editionPolicy,
                hasActiveStream = true,
                isPlaying = playerState.isPlaying,
                videoWidth = videoSize?.width ?: 0,
                videoHeight = videoSize?.height ?: 0
            )
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInSystemPipModeFlow.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            playerViewModel.pausePlayback()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return runCatching {
            super.onKeyDown(keyCode, event)
        }.getOrDefault(false)
    }
}

/**
 * Clean Android TV exit policy (ADR-006):
 * Releases active ExoPlayer IPTV connection and stops LAN Sync transport before finishing the Activity,
 * leaving Room persistence and WorkManager jobs completely intact.
 */
fun executeTvCleanExit(
    stopPlayer: () -> Unit,
    shutdownSync: () -> Unit,
    finishActivity: () -> Unit
) {
    runCatching { stopPlayer() }
    runCatching { shutdownSync() }
    runCatching { finishActivity() }
}

internal fun isRemotePlayBlockedByParentalLock(
    streamIsLocked: Boolean,
    categoryIsLocked: Boolean,
    isParentalUnlocked: Boolean
): Boolean = (streamIsLocked || categoryIsLocked) && !isParentalUnlocked

@OptIn(UnstableApi::class)
@ExperimentalMaterial3Api
@Composable
fun MainAppContent(
    mainViewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    liveTvViewModel: LiveTvViewModel,
    vodViewModel: VodViewModel,
    isInSystemPipMode: Boolean = false
) {
    val currentScreen by mainViewModel.currentScreen.collectAsStateWithLifecycle()
    val activePlaylist by mainViewModel.activePlaylist.collectAsStateWithLifecycle()
    val isParentalUnlocked by mainViewModel.isParentalUnlockedThisSession.collectAsStateWithLifecycle()
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val activeGoalAlert by mainViewModel.activeGoalAlert.collectAsStateWithLifecycle()
    val tvSyncState by mainViewModel.tvSyncState.collectAsStateWithLifecycle()
    val tvSyncErrorMessage by mainViewModel.tvSyncErrorMessage.collectAsStateWithLifecycle()
    val tvStateSnapshot by mainViewModel.tvSyncManager.tvStateSnapshot.collectAsStateWithLifecycle()
    val tvSyncLifecycleState by mainViewModel.tvSyncManager.lifecycleState.collectAsStateWithLifecycle()
    val syncDiagnostics by mainViewModel.syncDiagnostics.collectAsStateWithLifecycle()
    val appUpdateState by mainViewModel.appUpdateState.collectAsStateWithLifecycle()
    val pairedPhoneDevices by mainViewModel.pairedDevices.collectAsStateWithLifecycle()
    val activeTvPairingSession by mainViewModel.activePairingSession.collectAsStateWithLifecycle()
    val pendingIncomingAccountImport by mainViewModel.pendingIncomingAccountImport.collectAsStateWithLifecycle()

    val selectedMatchDay by mainViewModel.selectedMatchDay.collectAsStateWithLifecycle()
    val matchesByDay by mainViewModel.matchesByDay.collectAsStateWithLifecycle()
    val todayMatches by mainViewModel.todayMatches.collectAsStateWithLifecycle()
    val favorites by mainViewModel.favorites.collectAsStateWithLifecycle()
    val recentlyWatched by mainViewModel.recentlyWatched.collectAsStateWithLifecycle()
    val liveCategories by liveTvViewModel.categories.collectAsStateWithLifecycle()
    val movieCategories by vodViewModel.movieCategories.collectAsStateWithLifecycle()
    val seriesCategories by vodViewModel.seriesCategories.collectAsStateWithLifecycle()
    val kickoffSourceHealth by mainViewModel.kickoffSourceHealth.collectAsStateWithLifecycle()
    val kickoffSourceAlert by mainViewModel.kickoffSourceAlert.collectAsStateWithLifecycle()
    val showCountryZoneModal by mainViewModel.showCountryZoneModal.collectAsStateWithLifecycle()
    val showCustomizeTeamsModal by mainViewModel.showCustomizeTeamsModal.collectAsStateWithLifecycle()
    val selectedMatchDossier by mainViewModel.selectedMatchDossier.collectAsStateWithLifecycle()
    val beinChannelMatcherState by mainViewModel.beinChannelMatcherState.collectAsStateWithLifecycle()
    val hasKickoffSourceIssue = remember(kickoffSourceAlert, kickoffSourceHealth) {
        val customKeyBroken = kickoffSourceHealth.any {
            it.isUsingCustomKey && it.status == com.example.data.repository.SourceHealthStatus.KEY_INVALID_OR_EXPIRED
        }
        val healthyCount = kickoffSourceHealth.count {
            it.status == com.example.data.repository.SourceHealthStatus.HEALTHY
        }
        kickoffSourceAlert != null || customKeyBroken || healthyCount < 2
    }

    val liveMatchesCount = remember(todayMatches) {
        todayMatches.count { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }
    }
    val activeDayMatches = remember(matchesByDay, selectedMatchDay) {
        matchesByDay[selectedMatchDay].orEmpty()
    }
    val activeDayLeaguesCount = remember(activeDayMatches) {
        activeDayMatches.map { it.tournamentId }.distinct().size
    }
    val topSectionDetailText = remember(
        currentScreen,
        selectedMatchDay,
        activeDayMatches.size,
        activeDayLeaguesCount,
        activePlaylist,
        liveCategories.size,
        movieCategories.size,
        seriesCategories.size,
        favorites.size
    ) {
        when (currentScreen) {
            AppScreen.HOME -> {
                val dayLabel = selectedMatchDay.getDynamicTitle()
                if (activeDayMatches.isNotEmpty()) {
                    "$dayLabel • ${activeDayMatches.size} Games • $activeDayLeaguesCount Leagues"
                } else {
                    "$dayLabel • Live Match Center"
                }
            }
            AppScreen.LIVE_TV -> {
                if (activePlaylist != null && activePlaylist!!.channelCount > 0) {
                    "%,d Channels • ${liveCategories.size} Categories".format(activePlaylist!!.channelCount)
                } else {
                    "Live Channels & EPG"
                }
            }
            AppScreen.MOVIES -> {
                if (activePlaylist != null && activePlaylist!!.vodCount > 0) {
                    "%,d Movies • ${movieCategories.size} Genres".format(activePlaylist!!.vodCount)
                } else {
                    "Cinema VOD Library"
                }
            }
            AppScreen.SERIES -> {
                if (activePlaylist != null && activePlaylist!!.seriesCount > 0) {
                    "%,d Series • ${seriesCategories.size} Genres".format(activePlaylist!!.seriesCount)
                } else {
                    "Complete Seasons & Episodes"
                }
            }
            AppScreen.FAVORITES -> {
                val liveFavs = favorites.count { it.streamType.equals("live", ignoreCase = true) }
                "${favorites.size} Saved • $liveFavs Live TV"
            }
            AppScreen.PLAYLISTS -> activePlaylist?.name ?: "Account Management"
            AppScreen.PARENTAL_SETTINGS -> "PIN & Category Locks"
        }
    }

    var isFullScreenPlayer by rememberSaveable { mutableStateOf(false) }
    val effectiveFullScreenPlayer = isFullScreenPlayer && playerUiState.currentStream != null
    var showNavigationMenuSheet by remember { mutableStateOf(false) }
    var showAppUpdateDialog by remember { mutableStateOf(false) }
    var showTvSyncSheet by remember { mutableStateOf(false) }
    var openTvSyncSheetOnHostTab by remember { mutableStateOf(false) }
    var pendingStreamToPlay by remember { mutableStateOf<StreamEntity?>(null) }
    var pendingUnlockCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val editionOverride by mainViewModel.editionOverride.collectAsStateWithLifecycle()
    val activeEdition = remember(editionOverride, context) {
        com.example.util.EditionResolver.resolveEdition(context)
    }
    val editionPolicy = remember(activeEdition) {
        com.example.util.EditionResolver.policyFor(activeEdition)
    }

    // DEF-13: Persist active AppScreen across process death & restore on Activity recreation
    var savedScreenName by rememberSaveable { mutableStateOf(mainViewModel.currentScreen.value.name) }
    var hasRestoredSavedScreen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val restoredScreen = runCatching { AppScreen.valueOf(savedScreenName) }.getOrNull()
        if (restoredScreen != null && restoredScreen != mainViewModel.currentScreen.value) {
            mainViewModel.setScreen(restoredScreen)
        }
        hasRestoredSavedScreen = true
    }
    var lastPrimaryScreenName by rememberSaveable { mutableStateOf(AppScreen.HOME.name) }
    val previousPrimaryScreen = remember(lastPrimaryScreenName) {
        runCatching { AppScreen.valueOf(lastPrimaryScreenName) }
            .getOrNull()
            ?.takeIf { shouldShowPhoneBottomNav(it) }
            ?: AppScreen.HOME
    }
    LaunchedEffect(currentScreen, hasRestoredSavedScreen) {
        if (hasRestoredSavedScreen) {
            savedScreenName = currentScreen.name
        }
        if (shouldShowPhoneBottomNav(currentScreen)) {
            lastPrimaryScreenName = currentScreen.name
        }
    }

    var showTvExitDialog by remember { mutableStateOf(false) }
    var isFocusInTvLeftRail by remember { mutableStateOf(false) }
    val tvRailFocusRequester = remember { FocusRequester() }

    val latestIsInSystemPip by rememberUpdatedState(isInSystemPipMode)
    val latestActiveEdition by rememberUpdatedState(activeEdition)
    DisposableEffect(lifecycleOwner, mainViewModel, playerViewModel, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val isInPip = latestIsInSystemPip ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity?.isInPictureInPictureMode == true)
                    val isChangingConfigs = activity?.isChangingConfigurations == true
                    val allowBackgroundLiveAudio =
                        latestActiveEdition == com.example.util.SetPlayEdition.PHONE &&
                            playerViewModel.isBackgroundLiveAudioPermitted()
                    if (mainViewModel.shouldPauseOnStop(isInPip, isChangingConfigs) && !allowBackgroundLiveAudio) {
                        playerViewModel.pausePlayback()
                    }
                    mainViewModel.onAppBackgrounded(isInPip)
                }
                Lifecycle.Event.ON_START -> {
                    mainViewModel.onAppForegrounded(latestActiveEdition == com.example.util.SetPlayEdition.TV)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(editionPolicy) {
        if (editionPolicy.enableTvHostAutoStart && tvSyncState.role != SyncRole.TV_HOST) {
            mainViewModel.startTvHostMode()
        }
    }

    LaunchedEffect(playerUiState.currentStream) {
        if (playerUiState.currentStream == null && isFullScreenPlayer) {
            isFullScreenPlayer = false
        }
    }

    LaunchedEffect(effectiveFullScreenPlayer) {
        mainViewModel.isTvInFullScreenPlayback = effectiveFullScreenPlayer
    }

    LaunchedEffect(
        editionPolicy.allowSystemPip,
        playerUiState.currentStream?.id,
        playerUiState.isPlaying,
        playerUiState.resolutionLabel
    ) {
        if (editionPolicy.allowSystemPip) {
            val videoSize = runCatching { playerViewModel.player.videoSize }.getOrNull()
            com.example.ui.player.phone.PipController.updateActivityPipParams(
                activity = activity,
                editionPolicy = editionPolicy,
                hasActiveStream = playerUiState.currentStream != null,
                isPlaying = playerUiState.isPlaying,
                videoWidth = videoSize?.width ?: 0,
                videoHeight = videoSize?.height ?: 0
            )
        }
    }

    DisposableEffect(mainViewModel.tvSyncManager, playerViewModel) {
        val syncManager = mainViewModel.tvSyncManager
        syncManager.tvPlaybackStatusProvider = {
            val latestPlayerState = playerViewModel.uiState.value
            mainViewModel.tvSyncState.value.copy(
                tvNowPlayingTitle = latestPlayerState.currentStream?.name.orEmpty(),
                tvNowPlayingStreamId = latestPlayerState.currentStream?.streamId?.toString().orEmpty(),
                tvNowPlayingType = latestPlayerState.currentStream?.streamType.orEmpty(),
                tvNowPlayingPositionMs = latestPlayerState.currentPositionMs,
                tvIsPlaying = latestPlayerState.isPlaying,
                tvActiveSubtitleLang = (latestPlayerState.selectedWyzieLanguageCode ?: latestPlayerState.lastSelectedSubtitleLanguageCode).orEmpty()
            )
        }
        syncManager.onControlCommandReceived = { cmd ->
            if (mainViewModel.tvSyncState.value.role == SyncRole.TV_HOST) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    when (cmd.action.uppercase()) {
                        "TOGGLE_PLAY_PAUSE" -> playerViewModel.togglePlayPause()
                        "STOP" -> {
                            playerViewModel.stopAndClosePlayer()
                            isFullScreenPlayer = false
                        }
                        "ZAP_NEXT" -> playerViewModel.zapChannelOffset(1)
                        "ZAP_PREV" -> playerViewModel.zapChannelOffset(-1)
                        "SEEK_RELATIVE" -> {
                            if (cmd.seekSeconds != 0) {
                                playerViewModel.seekRelative(cmd.seekSeconds.toLong())
                            }
                        }
                        "SET_SUBTITLE_LANG" -> {
                            val lang = cmd.value.takeIf { !it.equals("off", ignoreCase = true) && it.isNotBlank() }
                            playerViewModel.chooseSubtitleLanguageFromPrompt(lang)
                        }
                    }
                }
            }
        }
        syncManager.onV2StopAndReleaseCurrent = {
            if (activeEdition == com.example.util.SetPlayEdition.TV || mainViewModel.tvSyncState.value.role == SyncRole.TV_HOST) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    playerViewModel.stopAndClosePlayer()
                    isFullScreenPlayer = false
                }
            }
        }
        syncManager.onV2StartStream = { playCmd ->
            if (activeEdition != com.example.util.SetPlayEdition.TV && mainViewModel.tvSyncState.value.role != SyncRole.TV_HOST) {
                com.example.data.sync.SyncPlaybackErrorCode.TV_BUSY
            } else {
                val resolved = mainViewModel.resolveOrBuildStreamForTvCommand(playCmd)
                if (resolved == null) {
                    com.example.data.sync.SyncPlaybackErrorCode.STREAM_UNAVAILABLE
                } else {
                    val (stream, playlist) = resolved
                    val categoryIsLocked = mainViewModel.repository.isCategoryLocked(stream.categoryId)
                    val parentalUnlockedNow = mainViewModel.isParentalUnlockedThisSession.value
                    if (isRemotePlayBlockedByParentalLock(stream.isLocked, categoryIsLocked, parentalUnlockedNow)) {
                        com.example.data.sync.SyncPlaybackErrorCode.PROVIDER_REJECTED
                    } else {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                            isFullScreenPlayer = true
                            playerViewModel.playStream(stream, playlist)
                            if (playCmd.preferredSubtitleLang.isNotBlank()) {
                                playerViewModel.chooseSubtitleLanguageFromPrompt(playCmd.preferredSubtitleLang)
                            }
                        }
                        val settledState = withTimeoutOrNull(4_500L) {
                            playerViewModel.uiState.first { state ->
                                state.isPlaying || !state.error.isNullOrBlank()
                            }
                        }
                        val err = settledState?.error ?: playerViewModel.uiState.value.error
                        when {
                            settledState == null -> com.example.data.sync.SyncPlaybackErrorCode.TIMEOUT
                            settledState.isPlaying && err.isNullOrBlank() ->
                                com.example.data.sync.SyncPlaybackErrorCode.NONE
                            err.isNullOrBlank() -> com.example.data.sync.SyncPlaybackErrorCode.NONE
                            err.contains("401") || err.contains("403") || err.contains("reject", ignoreCase = true) ->
                                com.example.data.sync.SyncPlaybackErrorCode.PROVIDER_REJECTED
                            err.contains("timeout", ignoreCase = true) ->
                                com.example.data.sync.SyncPlaybackErrorCode.TIMEOUT
                            else -> com.example.data.sync.SyncPlaybackErrorCode.STREAM_UNAVAILABLE
                        }
                    }
                }
            }
        }
        syncManager.onV2NonPlayCommand = { envelope ->
            if (activeEdition != com.example.util.SetPlayEdition.TV && mainViewModel.tvSyncState.value.role != SyncRole.TV_HOST) {
                com.example.data.sync.SyncPlaybackErrorCode.TV_BUSY
            } else {
                val payloadObj = runCatching { org.json.JSONObject(envelope.payloadJson) }.getOrNull()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    when (envelope.type) {
                        com.example.data.sync.SyncCommandType.CMD_PAUSE -> playerViewModel.pausePlayback()
                        com.example.data.sync.SyncCommandType.CMD_RESUME -> {
                            if (!playerViewModel.uiState.value.isPlaying) {
                                playerViewModel.togglePlayPause()
                            }
                        }
                        com.example.data.sync.SyncCommandType.CMD_ZAP_NEXT -> playerViewModel.zapChannelOffset(1)
                        com.example.data.sync.SyncCommandType.CMD_ZAP_PREV -> playerViewModel.zapChannelOffset(-1)
                        com.example.data.sync.SyncCommandType.CMD_SEEK -> {
                            val seekSeconds = payloadObj?.optLong("seekSeconds", 0L) ?: 0L
                            val positionMs = payloadObj?.optLong("positionMs", -1L) ?: -1L
                            when {
                                positionMs >= 0L -> playerViewModel.seekToPosition(positionMs)
                                seekSeconds != 0L -> playerViewModel.seekRelative(seekSeconds)
                            }
                        }
                        com.example.data.sync.SyncCommandType.CMD_SUBTITLE -> {
                            val rawLang = payloadObj?.optString("lang", "").orEmpty()
                            val lang = rawLang.takeIf { !it.equals("off", ignoreCase = true) && it.isNotBlank() }
                            playerViewModel.chooseSubtitleLanguageFromPrompt(lang)
                        }
                        com.example.data.sync.SyncCommandType.CMD_NAVIGATE_EXPLICIT -> {
                            val isCurrentlyFullScreen = isFullScreenPlayer && playerViewModel.uiState.value.currentStream != null
                            if (payloadObj != null && !isCurrentlyFullScreen) {
                                val navCmd = com.example.data.sync.RemoteNavMirrorCommand.fromJson(payloadObj)
                                syncManager.onNavMirrorReceived?.invoke(navCmd)
                            }
                        }
                        com.example.data.sync.SyncCommandType.CMD_SWITCH_PROFILE -> {
                            if (payloadObj != null) {
                                val reqPlaylistId = payloadObj.optLong("playlistId", -1L)
                                val reqUrl = payloadObj.optString("serverUrl", "").trim()
                                val reqUser = payloadObj.optString("username", "").trim()
                                val matched = mainViewModel.allPlaylists.value.firstOrNull {
                                    (reqUrl.isNotEmpty() && reqUser.isNotEmpty() &&
                                        it.serverUrl.equals(reqUrl, ignoreCase = true) &&
                                        it.username.equals(reqUser, ignoreCase = true)) ||
                                        (reqPlaylistId > 0L && it.id == reqPlaylistId)
                                }
                                if (matched != null) {
                                    mainViewModel.switchPlaylist(matched.id)
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                com.example.data.sync.SyncPlaybackErrorCode.NONE
            }
        }
        onDispose {
            syncManager.tvPlaybackStatusProvider = null
            syncManager.onControlCommandReceived = null
            syncManager.onV2StopAndReleaseCurrent = null
            syncManager.onV2StartStream = null
            syncManager.onV2NonPlayCommand = null
        }
    }

    LaunchedEffect(
        activeEdition,
        tvSyncState.role,
        currentScreen,
        playerUiState.isPlaying,
        playerUiState.currentStream?.streamId,
        playerUiState.currentStream?.name,
        playerUiState.currentStream?.streamType,
        playerUiState.durationMs,
        playerUiState.selectedWyzieLanguageCode,
        playerUiState.lastSelectedSubtitleLanguageCode,
        playerUiState.error
    ) {
        if (activeEdition == com.example.util.SetPlayEdition.TV || tvSyncState.role == SyncRole.TV_HOST) {
            val activeStream = playerUiState.currentStream
            if (activeStream != null && mainViewModel.tvSyncManager.playbackSwitchCoordinator.getActiveStream()?.streamId != activeStream.streamId.toString()) {
                mainViewModel.tvSyncManager.playbackSwitchCoordinator.seedActiveStream(
                    com.example.data.sync.RemotePlayCommand(
                        streamId = activeStream.streamId.toString(),
                        streamName = activeStream.name,
                        streamType = activeStream.streamType,
                        categoryId = activeStream.categoryId,
                        streamIcon = activeStream.streamIcon,
                        epgChannelId = activeStream.epgChannelId,
                        containerExtension = activeStream.containerExtension,
                        resumePositionMs = playerUiState.currentPositionMs
                    )
                )
            }
            val errMsg = playerUiState.error.orEmpty()
            val errCode = when {
                errMsg.isBlank() -> com.example.data.sync.SyncPlaybackErrorCode.NONE
                errMsg.contains("401") || errMsg.contains("403") || errMsg.contains("reject", ignoreCase = true) ->
                    com.example.data.sync.SyncPlaybackErrorCode.PROVIDER_REJECTED
                errMsg.contains("timeout", ignoreCase = true) ->
                    com.example.data.sync.SyncPlaybackErrorCode.TIMEOUT
                else -> com.example.data.sync.SyncPlaybackErrorCode.STREAM_UNAVAILABLE
            }
            mainViewModel.tvSyncManager.publishTvStateSnapshot(
                activeScreen = currentScreen.name,
                isPlaying = playerUiState.isPlaying,
                streamId = activeStream?.streamId?.toString().orEmpty(),
                streamName = activeStream?.name.orEmpty(),
                streamType = activeStream?.streamType.orEmpty(),
                positionMs = playerUiState.currentPositionMs,
                durationMs = playerUiState.durationMs,
                activeSubtitleLang = (playerUiState.selectedWyzieLanguageCode ?: playerUiState.lastSelectedSubtitleLanguageCode).orEmpty(),
                lastErrorCode = errCode,
                lastErrorMessage = errMsg
            )
        }
    }

    LaunchedEffect(mainViewModel.tvSyncManager) {
        mainViewModel.tvSyncManager.incomingPlayCommands.collect { cmd ->
            if (mainViewModel.tvSyncState.value.role == SyncRole.TV_HOST) {
                val resolved = mainViewModel.resolveOrBuildStreamForTvCommand(cmd)
                if (resolved != null) {
                    val (stream, playlist) = resolved
                    val categoryIsLocked = mainViewModel.repository.isCategoryLocked(stream.categoryId)
                    val parentalUnlockedNow = mainViewModel.isParentalUnlockedThisSession.value
                    if (!isRemotePlayBlockedByParentalLock(stream.isLocked, categoryIsLocked, parentalUnlockedNow)) {
                        isFullScreenPlayer = true
                        playerViewModel.playStream(stream, playlist)
                        if (cmd.preferredSubtitleLang.isNotBlank()) {
                            playerViewModel.chooseSubtitleLanguageFromPrompt(cmd.preferredSubtitleLang)
                        }
                    }
                }
            }
        }
    }

    // If Android System PiP is active, show only the clean video surface
    if (isInSystemPipMode && playerUiState.currentStream != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = playerViewModel.player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { view ->
                    view.player = playerViewModel.player
                },
                onRelease = { view ->
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    // Handle back press:
    // - On SetPlayEdition.TV: deterministic 6-layer TV Back precedence (ADR-006):
    //   1) Close active overlay/dialog -> 2) Stop TV player cleanly (zero audio leak) ->
    //   3) Pop subview -> 4) Focus Left Navigation Rail -> 5) Navigate Home -> 6) Show Clean Exit Dialog
    // - On SetPlayEdition.PHONE: minimize fullscreen player to Floating In-App PiP, or return to Home
    BackHandler(
        enabled = effectiveFullScreenPlayer ||
            currentScreen != AppScreen.HOME ||
            activeEdition == com.example.util.SetPlayEdition.TV
    ) {
        if (activeEdition == com.example.util.SetPlayEdition.TV) {
            val hasOpenOverlay = showTvExitDialog ||
                showPinDialog ||
                showTvSyncSheet ||
                showNavigationMenuSheet ||
                showAppUpdateDialog ||
                beinChannelMatcherState != null ||
                showCustomizeTeamsModal ||
                showCountryZoneModal
            val hasSubView = selectedMatchDossier != null
            when (
                resolveTvBackAction(
                    hasOpenOverlay = hasOpenOverlay,
                    isFullScreenPlayer = effectiveFullScreenPlayer,
                    hasSubView = hasSubView,
                    isFocusInLeftRail = isFocusInTvLeftRail,
                    isOnHomeScreen = currentScreen == AppScreen.HOME
                )
            ) {
                TvBackResolution.CLOSE_OVERLAY -> {
                    when {
                        showTvExitDialog -> showTvExitDialog = false
                        showPinDialog -> {
                            showPinDialog = false
                            pendingStreamToPlay = null
                            pendingUnlockCallback = null
                            enteredPin = ""
                            pinError = null
                        }
                        showTvSyncSheet -> showTvSyncSheet = false
                        showNavigationMenuSheet -> showNavigationMenuSheet = false
                        showAppUpdateDialog -> showAppUpdateDialog = false
                        beinChannelMatcherState != null -> mainViewModel.dismissBeinChannelMatcher()
                        showCustomizeTeamsModal -> mainViewModel.closeCustomizeTeamsModal()
                        showCountryZoneModal -> mainViewModel.closeCountryZoneModal()
                    }
                }
                TvBackResolution.STOP_TV_PLAYER -> {
                    playerViewModel.stopAndClosePlayer()
                    isFullScreenPlayer = false
                }
                TvBackResolution.POP_SUBVIEW -> {
                    mainViewModel.closeMatchCenterDossier()
                }
                TvBackResolution.FOCUS_LEFT_RAIL -> {
                    runCatching { tvRailFocusRequester.requestFocus() }
                }
                TvBackResolution.NAVIGATE_HOME -> {
                    mainViewModel.setScreen(AppScreen.HOME)
                    runCatching { tvRailFocusRequester.requestFocus() }
                }
                TvBackResolution.SHOW_EXIT_DIALOG -> {
                    showTvExitDialog = true
                }
                TvBackResolution.SYSTEM_BACK -> Unit
            }
        } else {
            if (effectiveFullScreenPlayer) {
                isFullScreenPlayer = false
            } else if (!shouldShowPhoneBottomNav(currentScreen)) {
                mainViewModel.setScreen(previousPrimaryScreen)
            } else if (currentScreen != AppScreen.HOME) {
                mainViewModel.setScreen(AppScreen.HOME)
            }
        }
    }

    // Function to safely attempt playback with parental check & Single-Connection Safe TV Sync routing
    val requestPlayStream: (StreamEntity) -> Unit = { stream ->
        scope.launch {
            val isLocked = stream.isLocked || mainViewModel.repository.isCategoryLocked(stream.categoryId)
            if (isLocked && !isParentalUnlocked) {
                pendingUnlockCallback = null
                pendingStreamToPlay = stream
                showPinDialog = true
            } else if (tvSyncState.role == SyncRole.PHONE_CONTROLLER && tvSyncState.isSyncActive) {
                // Single-Connection Safe: stop local phone player and wait 300ms for socket release BEFORE delegating stream to TV Host
                val wasLocalPlayerActive = playerUiState.currentStream != null
                playerViewModel.stopAndClosePlayer()
                isFullScreenPlayer = false
                if (wasLocalPlayerActive) {
                    kotlinx.coroutines.delay(300L)
                }
                mainViewModel.playStreamOnSyncedTv(stream, activePlaylist)
            } else {
                isFullScreenPlayer = true
                activePlaylist?.let { playlist ->
                    playerViewModel.playStream(stream, playlist)
                }
            }
        }
    }

    // Function to gate browsing a locked category behind Parental PIN when Parental Lock is active
    val requestUnlockCategory: (String, () -> Unit) -> Unit = { _, onUnlocked ->
        if (!isParentalUnlocked) {
            pendingStreamToPlay = null
            pendingUnlockCallback = onUnlocked
            showPinDialog = true
        } else {
            onUnlocked()
        }
    }

    // Fullscreen Media3 Player Overlay
    if (effectiveFullScreenPlayer && activePlaylist != null) {
        PlayerScreen(
            viewModel = playerViewModel,
            playlist = activePlaylist!!,
            onBack = {
                if (activeEdition == com.example.util.SetPlayEdition.TV) {
                    playerViewModel.stopAndClosePlayer()
                }
                isFullScreenPlayer = false
            },
            onEnterInAppPip = {
                if (activeEdition == com.example.util.SetPlayEdition.TV) {
                    playerViewModel.stopAndClosePlayer()
                }
                isFullScreenPlayer = false
            },
            onToggleFavorite = { stream ->
                scope.launch {
                    mainViewModel.repository.toggleFavorite(stream.id, !stream.isFavorite)
                }
            },
            activeGoalAlert = activeGoalAlert,
            onWatchGoalMatch = { match ->
                mainViewModel.dismissGoalAlert()
                mainViewModel.onWatchMatchOnBeinClicked(
                    match = match,
                    onAutoPlaySingleStream = { stream ->
                        requestPlayStream(stream)
                    }
                )
            },
            onDismissGoalAlert = {
                mainViewModel.dismissGoalAlert()
            },
            canSendToTv = activeEdition == com.example.util.SetPlayEdition.PHONE &&
                (tvSyncState.isSyncActive || mainViewModel.tvSyncManager.hasSavedTvHost()),
            activeEdition = activeEdition,
            onSendToTv = {
                val streamToHandover = playerUiState.currentStream?.copy(
                    lastPositionMs = playerUiState.currentPositionMs
                )
                playerViewModel.stopAndClosePlayer()
                isFullScreenPlayer = false
                if (streamToHandover != null) {
                    scope.launch {
                        // Strict 300ms socket release mutex before TV connects to IPTV server
                        kotlinx.coroutines.delay(300L)
                        if (tvSyncState.role == SyncRole.PHONE_CONTROLLER && tvSyncState.isSyncActive) {
                            mainViewModel.playStreamOnSyncedTv(streamToHandover, activePlaylist)
                        } else if (mainViewModel.tvSyncManager.hasSavedTvHost()) {
                            mainViewModel.reconnectToLastTv {
                                mainViewModel.playStreamOnSyncedTv(streamToHandover, activePlaylist)
                            }
                        } else {
                            openTvSyncSheetOnHostTab = false
                            showTvSyncSheet = true
                        }
                    }
                }
            }
        )
    } else {
        val isTvShell = activeEdition == com.example.util.SetPlayEdition.TV
        val reducedMotion = rememberReducedMotionState()
        val sectionTheme = rememberSectionThemeState(
            currentScreen = currentScreen,
            isTv = isTvShell,
            reducedMotion = reducedMotion
        )
        val sectionBaseColor = sectionTheme.baseSurface
        val saveableStateHolder = rememberSaveableStateHolder()

        CompositionLocalProvider(
            LocalReducedMotion provides reducedMotion,
            LocalSectionTheme provides sectionTheme
        ) {
        val renderMainScreenContent: @Composable (Modifier) -> Unit = { containerModifier ->
            BoxWithConstraints(
                modifier = containerModifier.fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(animationSpec = tween(durationMillis = 0)) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 0))
                        } else {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val enterSlide = slideInHorizontally(
                                animationSpec = tween(durationMillis = 240),
                                initialOffsetX = { fullWidth -> if (forward) fullWidth / 14 else -fullWidth / 14 }
                            ) + fadeIn(animationSpec = tween(durationMillis = 220))
                            val exitSlide = slideOutHorizontally(
                                animationSpec = tween(durationMillis = 180),
                                targetOffsetX = { fullWidth -> if (forward) -fullWidth / 18 else fullWidth / 18 }
                            ) + fadeOut(animationSpec = tween(durationMillis = 150))
                            enterSlide togetherWith exitSlide
                        }
                    },
                    label = "luxury_section_transition",
                    modifier = Modifier.fillMaxSize()
                ) { targetScreen ->
                    saveableStateHolder.SaveableStateProvider(key = targetScreen) {
                    when (targetScreen) {
                        AppScreen.HOME -> HomeScreen(
                            mainViewModel = mainViewModel,
                            onStreamClick = requestPlayStream,
                            onNavigateScreen = { screen ->
                                mainViewModel.setScreen(screen)
                            }
                        )
                        AppScreen.LIVE_TV -> LiveTvScreen(
                            viewModel = liveTvViewModel,
                            activePlaylist = activePlaylist,
                            onChannelClick = requestPlayStream,
                            isParentalUnlocked = isParentalUnlocked,
                            onRequestUnlockCategory = { category, onUnlocked ->
                                requestUnlockCategory(category.categoryId, onUnlocked)
                            },
                            currentlyPlayingStreamId = playerUiState.currentStream?.id
                        )
                        AppScreen.MOVIES -> VodScreen(
                            sectionTab = VodTab.MOVIES,
                            viewModel = vodViewModel,
                            activePlaylist = activePlaylist,
                            onItemClick = requestPlayStream,
                            isParentalUnlocked = isParentalUnlocked,
                            onRequestUnlockCategory = requestUnlockCategory,
                            recentlyWatched = recentlyWatched
                        )
                        AppScreen.SERIES -> VodScreen(
                            sectionTab = VodTab.SERIES,
                            viewModel = vodViewModel,
                            activePlaylist = activePlaylist,
                            onItemClick = requestPlayStream,
                            isParentalUnlocked = isParentalUnlocked,
                            onRequestUnlockCategory = requestUnlockCategory,
                            recentlyWatched = recentlyWatched,
                            onSeriesEpisodeQueueBuilt = { queue ->
                                playerViewModel.setSeriesEpisodeQueue(queue)
                            }
                        )
                        AppScreen.FAVORITES -> FavoritesScreen(
                            viewModel = mainViewModel,
                            activePlaylist = activePlaylist,
                            onStreamClick = requestPlayStream,
                            onToggleFavorite = { stream ->
                                scope.launch {
                                    mainViewModel.repository.toggleFavorite(stream.id, !stream.isFavorite)
                                }
                            }
                        )
                        AppScreen.PLAYLISTS -> PlaylistsScreen(
                            viewModel = mainViewModel,
                            onOpenPhoneSync = {
                                mainViewModel.startTvHostMode()
                                openTvSyncSheetOnHostTab = true
                                showTvSyncSheet = true
                            },
                            onPlayAccountInfoStream = requestPlayStream
                        )
                        AppScreen.PARENTAL_SETTINGS -> ParentalControlsScreen(
                            viewModel = mainViewModel,
                            activePlaylist = activePlaylist
                        )
                    }
                    }
                }

                // Floating Draggable In-App Picture-in-Picture (PiP) Video Window (Phone & Tablet touch edition only)
                if (editionPolicy.allowInAppPip && playerUiState.currentStream != null) {
                    val density = LocalDensity.current
                    val topSafeInsetPx = WindowInsets.statusBars.getTop(density).toFloat() +
                        with(density) { 76.dp.toPx() }
                    val bottomSafeInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat() +
                        with(density) { 84.dp.toPx() }
                    MiniPlayerCard(
                        playerViewModel = playerViewModel,
                        stream = playerUiState.currentStream!!,
                        isLive = playerUiState.isLive,
                        isPlaying = playerUiState.isPlaying,
                        positionMs = playerUiState.currentPositionMs,
                        durationMs = playerUiState.durationMs,
                        maxContainerWidthPx = constraints.maxWidth.toFloat(),
                        maxContainerHeightPx = constraints.maxHeight.toFloat(),
                        topSafeInsetPx = topSafeInsetPx,
                        bottomSafeInsetPx = bottomSafeInsetPx,
                        onExpandFullScreen = { isFullScreenPlayer = true },
                        onTogglePlayPause = { playerViewModel.togglePlayPause() },
                        onDismiss = {
                            playerViewModel.stopAndClosePlayer()
                            isFullScreenPlayer = false
                        }
                    )
                }
            }
        }

        if (isTvShell) {
            // =========================================================================
            // 10-FOOT WIDESCREEN ANDROID TV SHELL (`SetPlayEdition.TV`)
            // - 5% Overscan Safe Container (`48.dp` H / `27.dp` V)
            // - `LocalBottomOverlayPadding` = `0.dp` (reclaims 112dp mobile void)
            // - Zero-reflow Box overlay rail expanding `76.dp` -> `248.dp` over scrim
            // =========================================================================
            CompositionLocalProvider(LocalBottomOverlayPadding provides 0.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(sectionBaseColor)
                        .testTag("main_scaffold")
                ) {
                    TvOverscanContainer(modifier = Modifier.fillMaxSize()) {
                        // Fixed start clearance (`76.dp`) — main TV content NEVER reflows on rail focus
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 76.dp)
                        ) {
                            renderMainScreenContent(Modifier.fillMaxSize())
                        }

                        // Subtle dim scrim over content when the TV Prism Rail expands
                        AnimatedVisibility(
                            visible = isFocusInTvLeftRail,
                            enter = fadeIn(tween(durationMillis = if (reducedMotion) 0 else 180)),
                            exit = fadeOut(tween(durationMillis = if (reducedMotion) 0 else 140)),
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f))
                            )
                        }

                        TvLeftNavigationRail(
                            currentScreen = currentScreen,
                            liveMatchesCount = liveMatchesCount,
                            favoritesCount = favorites.size,
                            tvSyncState = tvSyncState,
                            onScreenSelected = { screen ->
                                mainViewModel.setScreen(screen)
                            },
                            onOpenTvSyncQr = {
                                mainViewModel.startTvHostMode()
                                openTvSyncSheetOnHostTab = true
                                showTvSyncSheet = true
                            },
                            hasKickoffSourceIssue = hasKickoffSourceIssue,
                            onOpenKickoffSettings = {
                                mainViewModel.openKickoffSettingsCenter(if (hasKickoffSourceIssue) 3 else 0)
                            },
                            hasAppUpdateAvailable = appUpdateState is AppUpdateState.UpdateAvailable,
                            onOpenAppUpdates = {
                                showAppUpdateDialog = true
                            },
                            activeRailItemFocusRequester = tvRailFocusRequester,
                            onRailFocusChanged = { hasFocus ->
                                isFocusInTvLeftRail = hasFocus
                            },
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .zIndex(2f)
                        )
                    }
                }
            }
        } else {
            // =========================================================================
            // TOUCH-FIRST LUXURY PHONE & TABLET SHELL (`SetPlayEdition.PHONE`)
            // =========================================================================
            val showBottomNav = shouldShowPhoneBottomNav(currentScreen)
            val showSyncBar = tvSyncState.role == SyncRole.PHONE_CONTROLLER && tvSyncState.isSyncActive
            val density = LocalDensity.current
            var measuredBottomOverlayDp by remember { mutableStateOf(96.dp) }

            Scaffold(
                containerColor = sectionBaseColor,
                topBar = {
                    TopStreamingBar(
                        currentScreen = currentScreen,
                        activePlaylist = activePlaylist,
                        sectionDetailSummary = topSectionDetailText,
                        liveMatchesCount = liveMatchesCount,
                        isTvSyncActive = tvSyncState.isSyncActive,
                        hasKickoffSourceIssue = hasKickoffSourceIssue,
                        onDrawerMenuClick = { showNavigationMenuSheet = true },
                        onNavigateBack = { mainViewModel.setScreen(previousPrimaryScreen) },
                        onNavigateHome = { mainViewModel.setScreen(AppScreen.HOME) },
                        onTvSyncClick = {
                            openTvSyncSheetOnHostTab = false
                            showTvSyncSheet = true
                        },
                        onCastOrAccountsClick = { mainViewModel.setScreen(AppScreen.PLAYLISTS) },
                        onKickoffSettingsClick = {
                            mainViewModel.openKickoffSettingsCenter(if (hasKickoffSourceIssue) 3 else 0)
                        }
                    )
                },
                bottomBar = {},
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("main_scaffold")
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                ) {
                    val effectiveOverlayPadding = if (showBottomNav || showSyncBar) {
                        measuredBottomOverlayDp
                    } else {
                        0.dp
                    }
                    CompositionLocalProvider(LocalBottomOverlayPadding provides effectiveOverlayPadding) {
                        renderMainScreenContent(Modifier.fillMaxSize())
                    }

                    // Primary-tab soft vertical fade scrim (64dp) so content glides cleanly under the floating bottom dock
                    if (showBottomNav) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(64.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            sectionBaseColor.copy(alpha = 0.88f)
                                        )
                                    )
                                )
                        )
                    }

                    if (showBottomNav || showSyncBar) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    val heightDp = with(density) { coords.size.height.toDp() }
                                    if (heightDp > 0.dp) {
                                        measuredBottomOverlayDp = heightDp
                                    }
                                }
                        ) {
                            if (showSyncBar) {
                                TvSyncCompanionBar(
                                    syncState = tvSyncState,
                                    tvStateSnapshot = tvStateSnapshot,
                                    lifecycleState = tvSyncLifecycleState,
                                    onTogglePlayPauseOnTv = {
                                        mainViewModel.sendControlToSyncedTv(action = "TOGGLE_PLAY_PAUSE")
                                    },
                                    onStopPlaybackOnTv = {
                                        mainViewModel.sendControlToSyncedTv(action = "STOP")
                                    },
                                    onRollbackPreviousOnTv = {
                                        mainViewModel.requestTvRollbackPreviousStream()
                                    },
                                    onZapPrevOnTv = {
                                        mainViewModel.sendControlToSyncedTv(action = "ZAP_PREV")
                                    },
                                    onZapNextOnTv = {
                                        mainViewModel.sendControlToSyncedTv(action = "ZAP_NEXT")
                                    },
                                    onPullStreamToPhone = {
                                        mainViewModel.pullStreamFromTvToPhone { pulledStream, playlist ->
                                            isFullScreenPlayer = true
                                            playerViewModel.playStream(pulledStream, playlist)
                                        }
                                    },
                                    onLeaveSyncMode = {
                                        mainViewModel.leaveTvSyncMode()
                                    },
                                    onOpenSyncSheet = {
                                        openTvSyncSheetOnHostTab = false
                                        showTvSyncSheet = true
                                    }
                                )
                            }
                            if (showBottomNav) {
                                BottomStreamingNav(
                                    currentScreen = currentScreen,
                                    isStreamPlaying = playerUiState.currentStream != null && playerUiState.isPlaying,
                                    liveMatchesCount = liveMatchesCount,
                                    favoritesCount = favorites.size,
                                    onScreenSelected = { screen ->
                                        mainViewModel.setScreen(screen)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // Account & Tools Quick Navigation Sheet (Accounts, Parental Controls, Edition Switcher)
    if (showNavigationMenuSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNavigationMenuSheet = false },
            containerColor = MetalCharcoal
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "Account & Tools",
                            color = PaleGold,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = activePlaylist?.let { "Active Server: ${it.name}" } ?: "No Xtream account connected",
                            color = Champagne,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                DrawerMenuOptionRow(
                    title = "IPTV Sources & Servers",
                    subtitle = "AES-256-GCM encrypted credentials & catalog sync",
                    icon = Icons.Default.Dns,
                    onClick = {
                        showNavigationMenuSheet = false
                        mainViewModel.setScreen(AppScreen.PLAYLISTS)
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                DrawerMenuOptionRow(
                    title = "App Updates",
                    subtitle = "v${BuildConfig.VERSION_NAME} · ${if (activeEdition == com.example.util.SetPlayEdition.TV) "TV" else "Phone"}",
                    icon = Icons.Default.Refresh,
                    badgeText = if (appUpdateState is AppUpdateState.UpdateAvailable) "Update" else null,
                    onClick = {
                        showNavigationMenuSheet = false
                        showAppUpdateDialog = true
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                DrawerMenuOptionRow(
                    title = "Parental Lock & PIN Controls",
                    subtitle = "Salted SHA-256 PIN protection & category locks",
                    icon = Icons.Default.Security,
                    onClick = {
                        showNavigationMenuSheet = false
                        mainViewModel.setScreen(AppScreen.PARENTAL_SETTINGS)
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                DrawerMenuOptionRow(
                    title = "Wi-Fi Phone ↔ TV QR Companion",
                    subtitle = if (tvSyncState.isSyncActive) {
                        "Connected (${tvSyncState.role.name}) • 1-Connection Safe"
                    } else {
                        "Pair phone & Android TV over local Wi-Fi via QR or 6-digit PIN"
                    },
                    icon = Icons.Default.Tv,
                    onClick = {
                        showNavigationMenuSheet = false
                        openTvSyncSheetOnHostTab = false
                        showTvSyncSheet = true
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showTvSyncSheet) {
        val effectiveQrPayload = if (activeEdition == com.example.util.SetPlayEdition.TV || openTvSyncSheetOnHostTab) {
            mainViewModel.tvSyncManager.buildQrPairingPayloadV2()
        } else {
            mainViewModel.tvSyncManager.buildQrPairingPayload()
        }
        TvSyncModalSheet(
            syncState = tvSyncState,
            qrPayload = effectiveQrPayload,
            hasSavedTvHost = mainViewModel.tvSyncManager.hasSavedTvHost(),
            savedTvHostName = mainViewModel.tvSyncManager.getSavedTvHostName(),
            savedTvHostSummary = mainViewModel.tvSyncManager.getSavedTvHostSummary(),
            statusErrorMessage = tvSyncErrorMessage,
            activeEdition = activeEdition,
            defaultToTvHostTab = openTvSyncSheetOnHostTab,
            tvStateSnapshot = tvStateSnapshot,
            lifecycleState = tvSyncLifecycleState,
            activePairingSession = activeTvPairingSession,
            pairedDevices = pairedPhoneDevices,
            currentPhoneScreenName = currentScreen.name,
            onStartTvHostMode = { mainViewModel.startTvHostMode() },
            onStartPhoneDiscovery = { mainViewModel.startPhoneSyncDiscovery() },
            onConnectToTv = { ip, port, pin ->
                mainViewModel.connectPhoneToTv(
                    ip = ip,
                    port = port,
                    pin = pin,
                    onSuccess = {
                        playerViewModel.stopAndClosePlayer()
                        isFullScreenPlayer = false
                        showTvSyncSheet = false
                    }
                )
            },
            onReconnectLastTv = {
                mainViewModel.reconnectToLastTv(
                    onSuccess = {
                        playerViewModel.stopAndClosePlayer()
                        isFullScreenPlayer = false
                        showTvSyncSheet = false
                    }
                )
            },
            onControlTvPlayback = { action, value, seekSeconds ->
                mainViewModel.sendControlToSyncedTv(action = action, value = value, seekSeconds = seekSeconds)
            },
            onStopTvPlayback = {
                mainViewModel.sendControlToSyncedTv(action = "STOP")
            },
            onSendCurrentPageToTv = {
                mainViewModel.sendCurrentPageToTvExplicitly()
            },
            onRollbackPreviousOnTv = {
                mainViewModel.requestTvRollbackPreviousStream()
            },
            onRequestTakeControlLease = {
                mainViewModel.requestTakeControlLease()
            },
            onDisconnectAndForgetTv = {
                mainViewModel.forgetAndDisconnectTv()
                showTvSyncSheet = false
            },
            onRevokePairedDevice = { deviceId ->
                mainViewModel.revokePairedPhoneDevice(deviceId)
            },
            onRotatePairingSession = {
                mainViewModel.rotateTvPairingSession()
            },
            isV2WebSocketActive = tvSyncState.v2WsPort > 0 || mainViewModel.isTvSyncV2ServerActive(),
            pendingIncomingAccountImport = pendingIncomingAccountImport,
            onConfirmIncomingAccountImport = {
                mainViewModel.confirmIncomingAccountImport()
            },
            onDismissIncomingAccountImport = {
                mainViewModel.dismissIncomingAccountImport()
            },
            onLeaveSyncMode = {
                mainViewModel.leaveTvSyncMode()
            },
            onDismiss = {
                showTvSyncSheet = false
            },
            syncDiagnostics = syncDiagnostics,
            onTriggerManualSyncNow = {
                mainViewModel.triggerManualSyncNow()
            }
        )
    }

    if (showAppUpdateDialog) {
        val currentContext = LocalContext.current
        AppUpdateDialog(
            appUpdateState = appUpdateState,
            activeEdition = activeEdition,
            onCheckNow = { mainViewModel.checkForAppUpdates(force = true) },
            onOpenReleasePage = { release ->
                runCatching {
                    currentContext.startActivity(GitHubUpdateChecker.buildOpenReleasePageIntent(release))
                }
            },
            onDismiss = {
                val state = appUpdateState
                if (state is AppUpdateState.UpdateAvailable) {
                    mainViewModel.dismissUpdateBanner(state.release.versionName)
                } else if (state is AppUpdateState.Error) {
                    mainViewModel.resetUpdateError()
                }
                showAppUpdateDialog = false
            }
        )
    }

    // Salted SHA-256 Parental PIN Challenge Modal with Brute-Force Rate Limiting
    if (showPinDialog) {
        val submitParentalPin: (String) -> Unit = { candidatePin ->
            scope.launch {
                val lockoutSec = SecurityManager.getPinLockoutRemainingSeconds()
                if (lockoutSec > 0) {
                    pinError = "Too many failed attempts. Try again in ${lockoutSec}s."
                    return@launch
                }
                if (mainViewModel.repository.verifyParentalPin(candidatePin)) {
                    mainViewModel.unlockParentalSession()
                    showPinDialog = false
                    pendingStreamToPlay?.let { stream ->
                        if (tvSyncState.role == SyncRole.PHONE_CONTROLLER && tvSyncState.isSyncActive) {
                            playerViewModel.stopAndClosePlayer()
                            isFullScreenPlayer = false
                            mainViewModel.playStreamOnSyncedTv(stream, activePlaylist)
                        } else {
                            isFullScreenPlayer = true
                            activePlaylist?.let { playlist ->
                                playerViewModel.playStream(stream, playlist)
                            }
                        }
                    }
                    pendingUnlockCallback?.invoke()
                    pendingStreamToPlay = null
                    pendingUnlockCallback = null
                    enteredPin = ""
                    pinError = null
                } else {
                    val newLockout = SecurityManager.getPinLockoutRemainingSeconds()
                    pinError = if (newLockout > 0) {
                        "PIN locked for ${newLockout}s due to repeated failures."
                    } else {
                        "Incorrect PIN. Try again."
                    }
                    if (activeEdition == com.example.util.SetPlayEdition.TV) {
                        enteredPin = ""
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = {
                showPinDialog = false
                pendingStreamToPlay = null
                pendingUnlockCallback = null
                enteredPin = ""
                pinError = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = AmberGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Parental PIN Required", color = PaleGold, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column {
                    Text(
                        if (pendingStreamToPlay != null) {
                            "This stream belongs to a locked category. Enter your 4-digit PIN to watch (Default: 0000):"
                        } else {
                            "This category is protected by Parental Lock. Enter your 4-digit PIN to browse (Default: 0000):"
                        },
                        color = Champagne,
                        fontSize = if (activeEdition == com.example.util.SetPlayEdition.TV) 14.sp else 13.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (activeEdition == com.example.util.SetPlayEdition.TV) {
                        TvNumericPinPad(
                            pin = enteredPin,
                            onPinChange = {
                                enteredPin = it
                                pinError = null
                            },
                            errorMessage = pinError,
                            accentColor = AmberGold,
                            onPinComplete = { completedPin ->
                                submitParentalPin(completedPin)
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = enteredPin,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) enteredPin = it },
                            placeholder = { Text("4 Digits", color = Champagne.copy(alpha = 0.6f)) },
                            singleLine = true,
                            isError = pinError != null,
                            supportingText = pinError?.let { { Text(it, color = LiveRed) } },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberGold,
                                unfocusedBorderColor = Champagne.copy(alpha = 0.4f),
                                focusedContainerColor = DarkGraphite,
                                unfocusedContainerColor = DarkGraphite,
                                focusedTextColor = PaleGold,
                                unfocusedTextColor = PaleGold
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pin_input_field")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { submitParentalPin(enteredPin) },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = DarkGraphite),
                    modifier = Modifier.testTag("pin_submit_button")
                ) {
                    Text(
                        if (pendingStreamToPlay != null) "Unlock & Play" else "Unlock Category",
                        color = DarkGraphite,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPinDialog = false
                    pendingStreamToPlay = null
                    pendingUnlockCallback = null
                    enteredPin = ""
                    pinError = null
                }) {
                    Text("Cancel", color = Champagne)
                }
            },
            containerColor = MetalCharcoal
        )
    }

    // Clean 10-Foot TV Exit Confirmation Dialog (ADR-006)
    if (showTvExitDialog && activeEdition == com.example.util.SetPlayEdition.TV) {
        TvExitConfirmationDialog(
            onCancel = {
                showTvExitDialog = false
                runCatching { tvRailFocusRequester.requestFocus() }
            },
            onConfirmExit = {
                showTvExitDialog = false
                executeTvCleanExit(
                    stopPlayer = { playerViewModel.stopAndClosePlayer() },
                    shutdownSync = { mainViewModel.tvSyncManager.shutdown() },
                    finishActivity = { activity?.finish() }
                )
            }
        )
    }
}

/**
 * Clean D-Pad-focusable 2-button Android TV Exit Confirmation Dialog (ADR-006):
 * - "Cancel" receives initial focus by default to prevent accidental app exits.
 * - "Exit SetPlay" cleanly stops playback, shuts down LAN Sync, and finishes the Activity.
 */
@Composable
fun TvExitConfirmationDialog(
    onCancel: () -> Unit,
    onConfirmExit: () -> Unit
) {
    val cancelFocusRequester = remember { FocusRequester() }

    TvModalHost(
        visible = true,
        title = "Exit SetPlay TV?",
        maxWidthDp = 520.dp,
        initialFocusRequester = cancelFocusRequester,
        modalTestTag = "tv_exit_confirm_dialog",
        onDismiss = onCancel
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Tv,
                contentDescription = null,
                tint = AmberGold,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = "Active streams will stop cleanly and your playlists, favorites, and sync pairing will remain saved.",
                color = Champagne,
                fontSize = TV_MIN_BODY_SP.sp,
                lineHeight = 20.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF1A2538),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Champagne.copy(alpha = 0.35f)),
                modifier = Modifier
                    .focusRequester(cancelFocusRequester)
                    .tvFocusableAction(
                        accentColor = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        focusedScale = 1.05f,
                        onClick = onCancel
                    )
                    .testTag("tv_exit_cancel_btn")
            ) {
                Text(
                    text = "Cancel",
                    color = Color.White,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }

            Surface(
                color = LiveCrimson,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier
                    .tvFocusableAction(
                        accentColor = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        focusedScale = 1.05f,
                        onClick = onConfirmExit
                    )
                    .testTag("tv_exit_confirm_btn")
            ) {
                Text(
                    text = "Exit SetPlay",
                    color = Color.White,
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun AppUpdateDialog(
    appUpdateState: AppUpdateState,
    activeEdition: com.example.util.SetPlayEdition,
    onCheckNow: () -> Unit,
    onOpenReleasePage: (AppReleaseInfo?) -> Unit,
    onDismiss: () -> Unit
) {
    val editionLabel = if (activeEdition == com.example.util.SetPlayEdition.TV) "TV" else "Phone"
    val primaryFocusRequester = remember { FocusRequester() }
    val activeRelease = (appUpdateState as? AppUpdateState.UpdateAvailable)?.release
    val truncatedNotes = remember(activeRelease?.releaseNotes) {
        val notes = activeRelease?.releaseNotes?.trim().orEmpty()
        if (notes.length > 420) notes.take(420).trimEnd() + "…" else notes
    }

    @Composable
    fun DialogBodyContent() {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Installed: v${BuildConfig.VERSION_NAME} · $editionLabel Edition",
                color = Champagne,
                fontSize = if (activeEdition == com.example.util.SetPlayEdition.TV) TV_MIN_BODY_SP.sp else 13.sp,
                fontWeight = FontWeight.Medium
            )

            when (appUpdateState) {
                is AppUpdateState.Checking -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        CircularProgressIndicator(
                            color = AmberGold,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Checking GitHub Releases for $editionLabel updates…",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }
                is AppUpdateState.UpToDate -> {
                    Surface(
                        color = Color(0xFF0A221E),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "You're up to date on SetPlay v${appUpdateState.currentVersion}.",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AppUpdateState.UpdateAvailable -> {
                    val release = appUpdateState.release
                    Surface(
                        color = Color(0xFF1A2234),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "New version available: v${release.versionName}",
                                color = PaleGold,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Edition build: ${release.apkFileName}",
                                color = Champagne,
                                fontSize = 12.sp
                            )
                            if (truncatedNotes.isNotEmpty()) {
                                Text(
                                    text = truncatedNotes,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
                is AppUpdateState.Error -> {
                    Surface(
                        color = Color(0xFF2B1316),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = appUpdateState.message,
                            color = Color(0xFFFFC7C7),
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                AppUpdateState.Idle -> {
                    Text(
                        text = "Tap Check Now to verify whether a newer SetPlay $editionLabel release is published on GitHub.",
                        color = Champagne,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF1A2538),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Champagne.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .tvFocusableAction(
                            accentColor = AmberGold,
                            shape = RoundedCornerShape(12.dp),
                            onClick = onDismiss
                        )
                ) {
                    Text(
                        text = "Dismiss",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                if (appUpdateState !is AppUpdateState.Checking) {
                    Surface(
                        color = Color(0xFF152936),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.7f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (activeRelease == null) Modifier.focusRequester(primaryFocusRequester) else Modifier
                            )
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = onCheckNow
                            )
                    ) {
                        Text(
                            text = "Check Now",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                if (activeRelease != null) {
                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .focusRequester(primaryFocusRequester)
                            .tvFocusableAction(
                                accentColor = PaleGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { onOpenReleasePage(activeRelease) }
                            )
                            .testTag("app_update_download_btn")
                    ) {
                        Text(
                            text = "Open Release Page",
                            color = DarkGraphite,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }

    if (activeEdition == com.example.util.SetPlayEdition.TV) {
        TvModalHost(
            visible = true,
            title = "App Updates",
            subtitle = "SetPlay GitHub Releases",
            maxWidthDp = 620.dp,
            initialFocusRequester = primaryFocusRequester,
            modalTestTag = "app_update_dialog",
            onDismiss = onDismiss
        ) {
            DialogBodyContent()
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = MetalCharcoal,
            titleContentColor = PaleGold,
            textContentColor = Color.White,
            modifier = Modifier.testTag("app_update_dialog"),
            title = {
                Text(
                    text = "App Updates",
                    color = PaleGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                DialogBodyContent()
            },
            confirmButton = {}
        )
    }
}

@Composable
private fun DrawerMenuOptionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = DarkGraphite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Champagne.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(AmberGold, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = DarkGraphite, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = PaleGold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(text = subtitle, color = Champagne, fontSize = 11.sp)
            }
            if (!badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = AmberGold.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.9.dp, AmberGold)
                ) {
                    Text(
                        text = badgeText,
                        color = PaleGold,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TopStreamingBar(
    currentScreen: AppScreen = AppScreen.HOME,
    activePlaylist: PlaylistEntity?,
    sectionDetailSummary: String = "",
    liveMatchesCount: Int = 0,
    isTvSyncActive: Boolean = false,
    hasKickoffSourceIssue: Boolean = false,
    onDrawerMenuClick: () -> Unit,
    onNavigateBack: () -> Unit = onDrawerMenuClick,
    onNavigateHome: () -> Unit = {},
    onTvSyncClick: () -> Unit = {},
    onCastOrAccountsClick: () -> Unit,
    onKickoffSettingsClick: () -> Unit = {}
) {
    val logoSpec = remember(currentScreen) { resolveSetPlayLogoSpec(currentScreen) }
    val sectionTheme = LocalSectionTheme.current
    val fallbackPalette = remember(currentScreen) { resolveSectionPalette(currentScreen) }
    val barSurfaceColor = if (sectionTheme.screen == currentScreen) {
        sectionTheme.baseSurface
    } else {
        fallbackPalette.baseSurface
    }
    val sectionPrimaryAccent = if (sectionTheme.screen == currentScreen) {
        sectionTheme.primaryAccent
    } else {
        fallbackPalette.primaryAccent
    }
    val sectionBadgeTitle = logoSpec.sectionLabel
    val isPrimaryTab = shouldShowPhoneBottomNav(currentScreen)

    Surface(
        color = barSurfaceColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isPrimaryTab) {
                    GhostTopBarIconButton(
                        icon = Icons.Default.Menu,
                        contentDescription = "Navigation Drawer Menu",
                        iconTint = Color.White.copy(alpha = 0.92f),
                        accentColor = sectionPrimaryAccent,
                        onClick = onDrawerMenuClick,
                        testTag = "top_drawer_menu_btn"
                    )
                } else {
                    GhostTopBarIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        iconTint = Color.White.copy(alpha = 0.92f),
                        accentColor = sectionPrimaryAccent,
                        onClick = onNavigateBack,
                        testTag = "top_back_btn"
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                if (isPrimaryTab) {
                    SetPlayBrandLogo(
                        currentScreen = currentScreen,
                        isTv = false,
                        showUnderline = true,
                        onClick = {
                            if (currentScreen != AppScreen.HOME) {
                                onNavigateHome()
                            }
                        }
                    )
                } else {
                    val utilityTitle = when (currentScreen) {
                        AppScreen.PLAYLISTS -> "IPTV Sources"
                        AppScreen.PARENTAL_SETTINGS -> "Parental Controls"
                        else -> sectionBadgeTitle
                    }
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier.testTag("top_utility_page_title")
                    ) {
                        Text(
                            text = utilityTitle,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (sectionDetailSummary.isNotBlank()) {
                            Text(
                                text = sectionDetailSummary,
                                color = Champagne.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                GhostTopBarIconButton(
                    icon = Icons.Default.Tv,
                    contentDescription = "Wi-Fi Phone to TV QR Sync",
                    iconTint = if (isTvSyncActive) ArenaFloodlightLime else Color.White.copy(alpha = 0.88f),
                    accentColor = if (isTvSyncActive) ArenaFloodlightLime else sectionPrimaryAccent,
                    showStatusDot = isTvSyncActive,
                    statusDotColor = ArenaFloodlightLime,
                    onClick = onTvSyncClick,
                    testTag = "top_tv_sync_btn"
                )

                if (currentScreen != AppScreen.PLAYLISTS) {
                    Spacer(modifier = Modifier.width(6.dp))

                    GhostTopBarIconButton(
                        icon = Icons.Default.Dns,
                        contentDescription = "IPTV Sources & Servers",
                        iconTint = if (activePlaylist != null) AmberGold else Color.White.copy(alpha = 0.88f),
                        accentColor = sectionPrimaryAccent,
                        showStatusDot = activePlaylist != null,
                        statusDotColor = sectionPrimaryAccent,
                        onClick = onCastOrAccountsClick,
                        testTag = "top_playlists_btn"
                    )
                }

                if (currentScreen == AppScreen.HOME) {
                    Spacer(modifier = Modifier.width(6.dp))

                    val settingsIconTint = if (hasKickoffSourceIssue) KickoffTrophyGold else KickoffFloodlightVolt
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(
                                width = 0.8.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.18f),
                                        KickoffPitchEmerald.copy(alpha = 0.30f)
                                    )
                                ),
                                shape = CircleShape
                            )
                            .tvFocusableControl(
                                accentColor = KickoffPitchEmerald,
                                shape = CircleShape,
                                onClick = onKickoffSettingsClick
                            )
                            .padding(7.dp)
                            .testTag("top_kickoff_settings_btn")
                    ) {
                        KickoffSettingsHexGearIcon(
                            modifier = Modifier.size(19.dp),
                            tint = settingsIconTint
                        )
                        if (hasKickoffSourceIssue) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(6.5.dp)
                                    .clip(CircleShape)
                                    .background(KickoffLiveCrimson)
                            )
                        }
                    }
                }
            }

            // Crisp 1.dp hairline bottom divider for upper scroll boundary
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            )
        }
    }
}

@Composable
private fun GhostTopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color,
    accentColor: Color = KickoffTropicalTeal,
    showStatusDot: Boolean = false,
    statusDotColor: Color = AmberGold,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.18f),
                        accentColor.copy(alpha = 0.22f)
                    )
                ),
                shape = CircleShape
            )
            .tvFocusableControl(
                accentColor = accentColor,
                shape = CircleShape,
                onClick = onClick
            )
            .padding(7.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(19.dp)
        )
        if (showStatusDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(6.5.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
            )
        }
    }
}

private data class LiquidPrismNavSpec(
    val screen: AppScreen,
    val label: String,
    val dockGlassTint: Color,
    val accentPrimary: Color,
    val accentHighlight: Color,
    val labelColor: Color
)

/**
 * SetPlay "Liquid Prism Beam" Floating Glass Dock (`BottomStreamingNav`):
 * - Zero-seam floating hardware-glass capsule (`height = 60.dp`, `RoundedCornerShape(30.dp)`).
 * - Smooth 280ms adaptive color cross-fade across KickOff, Live TV, Movies, Series, and Favorites.
 * - Gliding `2.5.dp` top prismatic light-beam + soft inner radial ambient spotlight synced to the
 *   morphing expanding horizontal active pill (`1.95f` active weight vs `1.0f` inactive icon slots).
 * - Bespoke Compose Canvas navigation icons (`SetPlaySectionNavIcon`) + horizontal swipe-to-glide.
 */
@Composable
fun BottomStreamingNav(
    currentScreen: AppScreen,
    isStreamPlaying: Boolean = false,
    liveMatchesCount: Int = 0,
    favoritesCount: Int = 0,
    onScreenSelected: (AppScreen) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reducedMotion = LocalReducedMotion.current
    val sectionTheme = LocalSectionTheme.current

    val navItems = remember {
        listOf(
            AppScreen.HOME to "KickOff",
            AppScreen.LIVE_TV to "Live TV",
            AppScreen.MOVIES to "Movies",
            AppScreen.SERIES to "Series",
            AppScreen.FAVORITES to "Favorites"
        ).map { (screen, label) ->
            val palette = resolveSectionPalette(screen)
            LiquidPrismNavSpec(
                screen = screen,
                label = label,
                dockGlassTint = palette.dockGlassSurface,
                accentPrimary = palette.primaryAccent,
                accentHighlight = palette.highlightAccent,
                labelColor = if (screen == AppScreen.FAVORITES) FavoritesPaleMint else Color.White
            )
        }
    }

    val selectedIndex = remember(currentScreen, navItems) {
        navItems.indexOfFirst { it.screen == currentScreen }.coerceAtLeast(0)
    }
    val activeSpec = navItems[selectedIndex]
    val useUnifiedTheme = sectionTheme.screen == currentScreen
    val colorDurationMs = if (reducedMotion) 0 else 240

    val dockGlassTint by animateColorAsState(
        targetValue = if (useUnifiedTheme) sectionTheme.dockGlassSurface else activeSpec.dockGlassTint,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "prism_dock_glass_tint"
    )
    val accentPrimary by animateColorAsState(
        targetValue = if (useUnifiedTheme) sectionTheme.primaryAccent else activeSpec.accentPrimary,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "prism_accent_primary"
    )
    val accentHighlight by animateColorAsState(
        targetValue = if (useUnifiedTheme) sectionTheme.highlightAccent else activeSpec.accentHighlight,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "prism_accent_highlight"
    )
    val activeLabelColor by animateColorAsState(
        targetValue = activeSpec.labelColor,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "prism_active_label_color"
    )

    // Active tab center normalized across expanded active weight (1.95f) + 4 inactive slots (1.0f each = 5.95f total)
    val targetCenterFraction = (selectedIndex + 0.975f) / 5.95f
    val activeCenterFraction by animateFloatAsState(
        targetValue = targetCenterFraction,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.76f,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "prism_beam_center_fraction"
    )

    val swipeStepPx = with(density) { 36.dp.toPx() }

    Surface(
        color = dockGlassTint.copy(alpha = 0.92f),
        shape = RoundedCornerShape(30.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.22f),
                    accentPrimary.copy(alpha = 0.34f)
                )
            )
        ),
        shadowElevation = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(62.dp)
            .testTag("bottom_nav")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(currentScreen) {
                    var dragAccumPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumPx = 0f },
                        onDragEnd = { dragAccumPx = 0f },
                        onDragCancel = { dragAccumPx = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumPx += dragAmount
                            if (dragAccumPx >= swipeStepPx) {
                                val nextIdx = (selectedIndex + 1).coerceAtMost(navItems.lastIndex)
                                if (nextIdx != selectedIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScreenSelected(navItems[nextIdx].screen)
                                }
                                dragAccumPx = 0f
                            } else if (dragAccumPx <= -swipeStepPx) {
                                val prevIdx = (selectedIndex - 1).coerceAtLeast(0)
                                if (prevIdx != selectedIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScreenSelected(navItems[prevIdx].screen)
                                }
                                dragAccumPx = 0f
                            }
                        }
                    )
                }
        ) {
            // 1. Symmetric Gliding Top Prismatic Light-Beam & Inner Radial Ambient Spotlight
            Canvas(modifier = Modifier.fillMaxSize()) {
                val insetPx = 6.dp.toPx()
                val usableW = (size.width - insetPx * 2f).coerceAtLeast(1f)
                val activeCenterX = insetPx + usableW * activeCenterFraction

                // Soft inner radial ambient spotlight behind the active expanding pill
                val spotlightRadius = size.height * 1.15f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentPrimary.copy(alpha = 0.22f),
                            accentHighlight.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(activeCenterX, size.height * 0.5f),
                        radius = spotlightRadius
                    ),
                    radius = spotlightRadius,
                    center = Offset(activeCenterX, size.height * 0.5f)
                )

                // Symmetric 5-stop Top Prismatic Light-Beam inset cleanly from 30.dp outer capsule corners
                val beamHalfW = 18.dp.toPx()
                val cornerSafeInsetPx = 30.dp.toPx() + beamHalfW
                val maxSafeCenterX = (size.width - cornerSafeInsetPx).coerceAtLeast(cornerSafeInsetPx)
                val beamCenterX = activeCenterX.coerceIn(cornerSafeInsetPx, maxSafeCenterX)
                val beamY = 1.25.dp.toPx()
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentPrimary.copy(alpha = 0.55f),
                            accentHighlight,
                            accentPrimary.copy(alpha = 0.55f),
                            Color.Transparent
                        ),
                        startX = beamCenterX - beamHalfW,
                        endX = beamCenterX + beamHalfW
                    ),
                    start = Offset(beamCenterX - beamHalfW, beamY),
                    end = Offset(beamCenterX + beamHalfW, beamY),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 2. Morphing Expanding Horizontal Active Pill + Icon-Only Inactive Slots (>=48dp touch height)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                navItems.forEach { item ->
                    val isSelected = currentScreen == item.screen
                    val slotWeight by animateFloatAsState(
                        targetValue = if (isSelected) 1.95f else 1.0f,
                        animationSpec = if (reducedMotion) {
                            snap()
                        } else {
                            spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        },
                        label = "prism_slot_weight_${item.screen.name}"
                    )

                    LiquidPrismNavTabSlot(
                        item = item,
                        isSelected = isSelected,
                        accentPrimary = accentPrimary,
                        accentHighlight = accentHighlight,
                        activeLabelColor = activeLabelColor,
                        showKickoffLiveDot = item.screen == AppScreen.HOME && !isSelected && liveMatchesCount > 0,
                        showLiveTvDot = item.screen == AppScreen.LIVE_TV && !isSelected && isStreamPlaying,
                        favoritesBadgeCount = if (item.screen == AppScreen.FAVORITES && !isSelected && favoritesCount > 0) {
                            favoritesCount.coerceAtMost(99)
                        } else {
                            0
                        },
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onScreenSelected(item.screen)
                        },
                        modifier = Modifier
                            .weight(slotWeight)
                            .fillMaxHeight()
                            .testTag("nav_${item.screen.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidPrismNavTabSlot(
    item: LiquidPrismNavSpec,
    isSelected: Boolean,
    accentPrimary: Color,
    accentHighlight: Color,
    activeLabelColor: Color,
    showKickoffLiveDot: Boolean,
    showLiveTvDot: Boolean,
    favoritesBadgeCount: Int,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    var isTvFocused by remember { mutableStateOf(false) }

    val pillShape = RoundedCornerShape(24.dp)
    val pillDurationMs = if (reducedMotion) 0 else 220
    val pillBackground by animateColorAsState(
        targetValue = if (isSelected) accentPrimary.copy(alpha = 0.20f) else Color.Transparent,
        animationSpec = tween(durationMillis = pillDurationMs),
        label = "prism_pill_bg_${item.screen.name}"
    )
    val pillBorderColor by animateColorAsState(
        targetValue = when {
            isTvFocused -> AmberGold
            isSelected -> accentPrimary.copy(alpha = 0.62f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = pillDurationMs),
        label = "prism_pill_border_${item.screen.name}"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .background(pillBackground, pillShape)
            .then(
                if (isSelected || isTvFocused) {
                    Modifier.border(
                        width = if (isTvFocused) 1.5.dp else 1.dp,
                        color = pillBorderColor,
                        shape = pillShape
                    )
                } else {
                    Modifier
                }
            )
            .semantics { contentDescription = item.label }
            .onFocusChanged { isTvFocused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect
            )
            .padding(horizontal = if (isSelected) 10.dp else 4.dp)
    ) {
        if (isSelected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                SetPlaySectionNavIcon(
                    screen = item.screen,
                    isSelected = true,
                    tint = accentHighlight,
                    accentTint = accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = item.label,
                    color = activeLabelColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Box(contentAlignment = Alignment.Center) {
                SetPlaySectionNavIcon(
                    screen = item.screen,
                    isSelected = false,
                    tint = Color.White.copy(alpha = 0.58f),
                    accentTint = Color.Transparent,
                    modifier = Modifier.size(21.dp)
                )

                if (showKickoffLiveDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(KickoffLiveCrimson)
                    )
                } else if (showLiveTvDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(LiveRed)
                    )
                } else if (favoritesBadgeCount > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 8.dp, y = (-4).dp)
                            .background(
                                color = KickoffTurfSurface.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(50)
                            )
                            .border(
                                width = 0.75.dp,
                                color = item.accentPrimary.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(50)
                            )
                            .padding(horizontal = 4.dp, vertical = 0.5.dp)
                    ) {
                        Text(
                            text = favoritesBadgeCount.toString(),
                            color = item.accentHighlight,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private data class TvRailNavEntry(
    val label: String,
    val testTag: String,
    val targetScreen: AppScreen? = null,
    val systemIcon: ImageVector? = null,
    val badgeText: String? = null,
    val hasCollapsedDot: Boolean = false,
    val dotColor: Color = KickoffLiveCrimson,
    val isPrimaryMedia: Boolean = true,
    val customAction: (() -> Unit)? = null
)

/**
 * 5% Overscan-safe container for Android TV (`48.dp` horizontal / `27.dp` vertical on 1080p).
 */
@Composable
fun TvOverscanContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .padding(horizontal = 48.dp, vertical = 27.dp)
            .testTag("tv_overscan_container"),
        content = content
    )
}

/**
 * Dedicated 10-Foot Widescreen Android TV "Zero-Reflow Overlay Prism Glass Rail" (`testTag("tv_left_navigation_rail")`):
 * - Expand-on-focus overlay geometry (`76.dp` collapsed <-> `248.dp` expanded in 180ms / 0ms reducedMotion).
 * - Driven by unified `LocalSectionTheme` WCAG-verified tokens.
 * - Clean 2-zone hierarchy with >= 14.sp labels and >= 12.sp badges and zero double-focus chaining.
 */
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvLeftNavigationRail(
    currentScreen: AppScreen,
    liveMatchesCount: Int,
    favoritesCount: Int,
    tvSyncState: com.example.data.sync.TvSyncSessionState,
    onScreenSelected: (AppScreen) -> Unit,
    onOpenTvSyncQr: () -> Unit,
    modifier: Modifier = Modifier,
    hasKickoffSourceIssue: Boolean = false,
    onOpenKickoffSettings: () -> Unit = {},
    hasAppUpdateAvailable: Boolean = false,
    onOpenAppUpdates: () -> Unit = {},
    activeRailItemFocusRequester: FocusRequester = remember { FocusRequester() },
    onRailFocusChanged: (Boolean) -> Unit = {}
) {
    val reducedMotion = LocalReducedMotion.current
    val sectionTheme = LocalSectionTheme.current
    val fallbackPalette = remember(currentScreen) { resolveSectionPalette(currentScreen) }
    var isRailFocused by remember { mutableStateOf(false) }

    val railAnimDurationMs = if (reducedMotion) 0 else 180
    val railWidth by animateDpAsState(
        targetValue = if (isRailFocused) 248.dp else 76.dp,
        animationSpec = tween(durationMillis = railAnimDurationMs),
        label = "tv_prism_rail_width"
    )

    val useUnifiedTheme = sectionTheme.screen == currentScreen
    val railGlassTint = if (useUnifiedTheme) sectionTheme.dockGlassSurface else fallbackPalette.dockGlassSurface
    val railAccentPrimary = if (useUnifiedTheme) sectionTheme.primaryAccent else fallbackPalette.primaryAccent
    val railAccentHighlight = if (useUnifiedTheme) sectionTheme.highlightAccent else fallbackPalette.highlightAccent

    val primaryEntries = remember(liveMatchesCount, favoritesCount) {
        listOf(
            TvRailNavEntry(
                label = "KickOff",
                testTag = "nav_home",
                targetScreen = AppScreen.HOME,
                badgeText = if (liveMatchesCount > 0) "$liveMatchesCount LIVE" else null,
                hasCollapsedDot = liveMatchesCount > 0,
                dotColor = KickoffLiveCrimson,
                isPrimaryMedia = true
            ),
            TvRailNavEntry(
                label = "Live TV",
                testTag = "nav_live_tv",
                targetScreen = AppScreen.LIVE_TV,
                isPrimaryMedia = true
            ),
            TvRailNavEntry(
                label = "Movies",
                testTag = "nav_movies",
                targetScreen = AppScreen.MOVIES,
                isPrimaryMedia = true
            ),
            TvRailNavEntry(
                label = "Series",
                testTag = "nav_series",
                targetScreen = AppScreen.SERIES,
                isPrimaryMedia = true
            ),
            TvRailNavEntry(
                label = "Favorites",
                testTag = "nav_favorites",
                targetScreen = AppScreen.FAVORITES,
                badgeText = if (favoritesCount > 0) favoritesCount.coerceAtMost(99).toString() else null,
                isPrimaryMedia = true
            )
        )
    }

    val utilityEntries = remember(currentScreen, hasKickoffSourceIssue, hasAppUpdateAvailable) {
        buildList {
            if (currentScreen == AppScreen.HOME) {
                add(
                    TvRailNavEntry(
                        label = "KickOff Settings",
                        testTag = "top_kickoff_settings_btn",
                        systemIcon = Icons.Default.Tune,
                        badgeText = if (hasKickoffSourceIssue) "ALERT" else null,
                        hasCollapsedDot = hasKickoffSourceIssue,
                        dotColor = KickoffTrophyGold,
                        isPrimaryMedia = false,
                        customAction = onOpenKickoffSettings
                    )
                )
            }
            add(
                TvRailNavEntry(
                    label = "Phone Sync QR",
                    testTag = "top_tv_sync_btn",
                    systemIcon = Icons.Default.Tv,
                    isPrimaryMedia = false,
                    customAction = onOpenTvSyncQr
                )
            )
            add(
                TvRailNavEntry(
                    label = "Xtream Servers",
                    testTag = "top_playlists_btn",
                    targetScreen = AppScreen.PLAYLISTS,
                    systemIcon = Icons.Default.Dns,
                    isPrimaryMedia = false
                )
            )
            add(
                TvRailNavEntry(
                    label = "App Updates",
                    testTag = "tv_rail_app_updates_btn",
                    systemIcon = Icons.Default.Refresh,
                    badgeText = if (hasAppUpdateAvailable) "UPDATE" else null,
                    hasCollapsedDot = hasAppUpdateAvailable,
                    dotColor = AmberGold,
                    isPrimaryMedia = false,
                    customAction = onOpenAppUpdates
                )
            )
            add(
                TvRailNavEntry(
                    label = "Parental Lock",
                    testTag = "tv_rail_parental_lock_btn",
                    targetScreen = AppScreen.PARENTAL_SETTINGS,
                    systemIcon = Icons.Default.Security,
                    isPrimaryMedia = false
                )
            )
        }
    }

    val isPhonePaired = tvSyncState.connectedPeerName.isNotBlank()
    val pinDisplay = tvSyncState.pairingPin.ifBlank { "READY" }
    val ipDisplay = tvSyncState.localIpAddress.ifBlank { "LAN Wi-Fi" }
    val allEntries = primaryEntries + utilityEntries
    val hasMatchingTarget = allEntries.any { it.targetScreen != null && it.targetScreen == currentScreen }

    var hasRequestedInitialRailFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasRequestedInitialRailFocus) {
            hasRequestedInitialRailFocus = true
            runCatching { activeRailItemFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(currentScreen, isRailFocused) {
        if (isRailFocused) {
            runCatching { activeRailItemFocusRequester.requestFocus() }
        }
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .onFocusChanged { focusState ->
                isRailFocused = focusState.hasFocus
                onRailFocusChanged(focusState.hasFocus)
            }
    ) {
        Column(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .background(railGlassTint.copy(alpha = 0.95f))
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .focusGroup()
                .focusProperties {
                    enter = { activeRailItemFocusRequester }
                }
                .testTag("tv_left_navigation_rail"),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Brand Header: Compact SetPlay ▶ emblem when collapsed; full "Set ▶ Play" wordmark when expanded
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isRailFocused) Arrangement.Start else Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                SetPlayCompactEmblem(currentScreen = currentScreen)

                AnimatedVisibility(
                    visible = isRailFocused,
                    enter = fadeIn(tween(railAnimDurationMs)) + expandHorizontally(expandFrom = Alignment.Start),
                    exit = fadeOut(tween(if (reducedMotion) 0 else 140)) + shrinkHorizontally(shrinkTowards = Alignment.Start)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            SetPlayBrandLogo(
                                currentScreen = currentScreen,
                                isTv = true,
                                showUnderline = false,
                                onClick = null
                            )
                            Text(
                                text = "TV EDITION",
                                color = railAccentHighlight,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2. Clean 2-Zone Navigation Stack (Top Zone: 5 Primary Media + Divider + Bottom Zone: 4 System Utilities)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Top Zone: 5 Primary Media Destinations
                primaryEntries.forEachIndexed { index, entry ->
                    val isSelected = entry.targetScreen != null && entry.targetScreen == currentScreen
                    val isInitialFocusTarget = isSelected || (!hasMatchingTarget && index == 0)
                    TvPrismRailRow(
                        entry = entry,
                        isSelected = isSelected,
                        isRailExpanded = isRailFocused,
                        railAccentPrimary = railAccentPrimary,
                        railAccentHighlight = railAccentHighlight,
                        focusRequester = if (isInitialFocusTarget) activeRailItemFocusRequester else null,
                        onClick = {
                            if (entry.customAction != null) {
                                entry.customAction.invoke()
                            } else if (entry.targetScreen != null) {
                                onScreenSelected(entry.targetScreen)
                            }
                        }
                    )
                }

                // Clean Visual Separator between Primary Media and System Utilities
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.10f))
                )

                // Bottom Zone: 4 Quieter System Utilities
                utilityEntries.forEach { entry ->
                    val isSelected = entry.targetScreen != null && entry.targetScreen == currentScreen
                    TvPrismRailRow(
                        entry = entry,
                        isSelected = isSelected,
                        isRailExpanded = isRailFocused,
                        railAccentPrimary = railAccentPrimary,
                        railAccentHighlight = railAccentHighlight,
                        focusRequester = if (isSelected) activeRailItemFocusRequester else null,
                        onClick = {
                            if (entry.customAction != null) {
                                entry.customAction.invoke()
                            } else if (entry.targetScreen != null) {
                                onScreenSelected(entry.targetScreen)
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Bottom Live Sync Telemetry Pod (`tv_rail_sync_status_pod`)
            var isSyncPodFocused by remember { mutableStateOf(false) }
            val syncPodScale by animateFloatAsState(
                targetValue = if (isSyncPodFocused) 1.04f else 1.0f,
                animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "tv_sync_pod_scale"
            )
            Surface(
                color = Color.White.copy(alpha = if (isSyncPodFocused) 0.11f else 0.05f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = if (isSyncPodFocused) 2.dp else 0.9.dp,
                    color = when {
                        isSyncPodFocused -> railAccentHighlight
                        isPhonePaired -> ArenaFloodlightLime.copy(alpha = 0.75f)
                        else -> railAccentPrimary.copy(alpha = 0.35f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = syncPodScale
                        scaleY = syncPodScale
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .onFocusChanged { isSyncPodFocused = it.isFocused }
                    .clickable(onClick = onOpenTvSyncQr)
                    .testTag("tv_rail_sync_status_pod")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isRailFocused) Arrangement.Start else Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isRailFocused) 10.dp else 6.dp, vertical = 9.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Cast,
                            contentDescription = "Wi-Fi Phone Sync",
                            tint = if (isPhonePaired) ArenaFloodlightLime else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 3.dp, y = (-2).dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isPhonePaired) ArenaFloodlightLime else railAccentHighlight)
                        )
                    }

                    AnimatedVisibility(
                        visible = isRailFocused,
                        enter = fadeIn(tween(railAnimDurationMs)) + expandHorizontally(expandFrom = Alignment.Start),
                        exit = fadeOut(tween(if (reducedMotion) 0 else 130)) + shrinkHorizontally(shrinkTowards = Alignment.Start)
                    ) {
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(
                                text = if (isPhonePaired) "Phone Connected" else "Sync PIN: $pinDisplay",
                                color = if (isPhonePaired) ArenaFloodlightLime else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isPhonePaired) {
                                    tvSyncState.connectedPeerName
                                } else {
                                    "$ipDisplay:${tvSyncState.serverPort}"
                                },
                                color = Color.White.copy(alpha = 0.70f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Right-edge 1.dp Specular Adaptive Border
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(railAccentPrimary.copy(alpha = 0.30f))
        )
    }
}

@Composable
private fun TvPrismRailRow(
    entry: TvRailNavEntry,
    isSelected: Boolean,
    isRailExpanded: Boolean,
    railAccentPrimary: Color,
    railAccentHighlight: Color,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    var isItemFocused by remember { mutableStateOf(false) }

    val focusScale by animateFloatAsState(
        targetValue = if (isItemFocused) 1.04f else 1.0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "tv_rail_item_scale_${entry.testTag}"
    )

    val rowBackground by animateColorAsState(
        targetValue = when {
            isSelected -> railAccentPrimary.copy(alpha = 0.20f)
            isItemFocused -> Color.White.copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
        label = "tv_rail_item_bg_${entry.testTag}"
    )

    val rowShape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .clip(rowShape)
            .background(rowBackground, rowShape)
            .then(
                if (isItemFocused) {
                    Modifier.border(
                        width = 2.dp,
                        color = railAccentHighlight,
                        shape = rowShape
                    )
                } else if (isSelected) {
                    Modifier.border(
                        width = 0.9.dp,
                        color = railAccentPrimary.copy(alpha = 0.45f),
                        shape = rowShape
                    )
                } else {
                    Modifier
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { isItemFocused = it.isFocused }
            .semantics { contentDescription = entry.label }
            .clickable(onClick = onClick)
            .testTag(entry.testTag)
    ) {
        // Active Section Indicator: 3.dp × 24.dp glowing vertical left prismatic light-beam
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .width(3.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(railAccentHighlight, railAccentPrimary)
                        )
                    )
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isRailExpanded) Arrangement.Start else Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isRailExpanded) 12.dp else 4.dp)
        ) {
            // Icon + Collapsed Micro Status Dot
            Box(contentAlignment = Alignment.Center) {
                if (entry.isPrimaryMedia && entry.targetScreen != null) {
                    val iconTint = when {
                        isSelected -> railAccentHighlight
                        isItemFocused -> Color.White
                        else -> Color.White.copy(alpha = 0.68f)
                    }
                    SetPlaySectionNavIcon(
                        screen = entry.targetScreen,
                        isSelected = isSelected,
                        tint = iconTint,
                        accentTint = if (isSelected) railAccentPrimary else Color.Transparent,
                        modifier = Modifier.size(23.dp)
                    )
                } else if (entry.systemIcon != null) {
                    val utilTint = when {
                        isSelected -> railAccentHighlight
                        isItemFocused -> Color.White
                        else -> Color.White.copy(alpha = 0.70f)
                    }
                    Icon(
                        imageVector = entry.systemIcon,
                        contentDescription = null,
                        tint = utilTint,
                        modifier = Modifier.size(19.dp)
                    )
                }

                if (!isRailExpanded && entry.hasCollapsedDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(entry.dotColor)
                    )
                }
            }

            // Expanded Label + Optional Live / Favorites / Alert Badge Pill
            AnimatedVisibility(
                visible = isRailExpanded,
                enter = fadeIn(tween(if (reducedMotion) 0 else 180)) + expandHorizontally(expandFrom = Alignment.Start),
                exit = fadeOut(tween(if (reducedMotion) 0 else 130)) + shrinkHorizontally(shrinkTowards = Alignment.Start)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp)
                ) {
                    Text(
                        text = entry.label,
                        color = when {
                            isItemFocused -> Color.White
                            isSelected -> Color.White
                            entry.isPrimaryMedia -> Color.White.copy(alpha = 0.84f)
                            else -> Color.White.copy(alpha = 0.74f)
                        },
                        fontSize = if (entry.isPrimaryMedia) 15.sp else 14.sp,
                        fontWeight = when {
                            isItemFocused -> FontWeight.ExtraBold
                            isSelected -> FontWeight.Bold
                            else -> FontWeight.Medium
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (!entry.badgeText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = if (entry.hasCollapsedDot) {
                                entry.dotColor.copy(alpha = 0.24f)
                            } else {
                                railAccentPrimary.copy(alpha = 0.22f)
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 0.8.dp,
                                color = if (entry.hasCollapsedDot) entry.dotColor else railAccentPrimary
                            )
                        ) {
                            Text(
                                text = entry.badgeText,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}




