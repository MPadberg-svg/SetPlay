package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

/**
 * 10-foot Android TV readability floors (ADR-005 / ADR-007).
 * Body text and labels on TV must remain >= 14sp; compact status badges >= 12sp.
 */
const val TV_MIN_BODY_SP: Float = 14f
const val TV_MIN_BADGE_SP: Float = 12f

/**
 * Deterministic 6-layer Android TV Back-button precedence outcomes (ADR-006).
 */
enum class TvBackResolution {
    CLOSE_OVERLAY,
    STOP_TV_PLAYER,
    POP_SUBVIEW,
    FOCUS_LEFT_RAIL,
    NAVIGATE_HOME,
    SHOW_EXIT_DIALOG,
    SYSTEM_BACK
}

/**
 * Pure, deterministic 6-layer TV Back-button precedence resolver:
 * 1) Any open modal/drawer/dialog overlay -> CLOSE_OVERLAY
 * 2) Active fullscreen TV video player -> STOP_TV_PLAYER (stops & releases ExoPlayer cleanly)
 * 3) Active in-screen detail subview (e.g. Match Center dossier) -> POP_SUBVIEW
 * 4) Focus currently in main content area (not left rail) -> FOCUS_LEFT_RAIL
 * 5) Focus already in left rail, but not on Home -> NAVIGATE_HOME
 * 6) Focus in left rail on Home with no overlays -> SHOW_EXIT_DIALOG
 */
fun resolveTvBackAction(
    hasOpenOverlay: Boolean,
    isFullScreenPlayer: Boolean,
    hasSubView: Boolean,
    isFocusInLeftRail: Boolean,
    isOnHomeScreen: Boolean
): TvBackResolution = when {
    hasOpenOverlay -> TvBackResolution.CLOSE_OVERLAY
    isFullScreenPlayer -> TvBackResolution.STOP_TV_PLAYER
    hasSubView -> TvBackResolution.POP_SUBVIEW
    !isFocusInLeftRail -> TvBackResolution.FOCUS_LEFT_RAIL
    !isOnHomeScreen -> TvBackResolution.NAVIGATE_HOME
    else -> TvBackResolution.SHOW_EXIT_DIALOG
}

/**
 * 120ms directional hold-scroll coalescer so rapid D-Pad key repeats on Android TV remotes
 * never outrun Compose layout measurement or detach focus from grids/rows.
 * Direction changes are always accepted immediately so reversals stay crisp.
 */
class TvDpadThrottle(
    private val minIntervalMs: Long = 120L,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastKeyCode: Int = Int.MIN_VALUE
    private var lastAcceptedAtMs: Long = Long.MIN_VALUE

    fun shouldAccept(keyCode: Int): Boolean {
        val now = nowMs()
        if (lastAcceptedAtMs == Long.MIN_VALUE || keyCode != lastKeyCode) {
            lastKeyCode = keyCode
            lastAcceptedAtMs = now
            return true
        }
        val elapsed = now - lastAcceptedAtMs
        if (elapsed >= minIntervalMs) {
            lastAcceptedAtMs = now
            return true
        }
        return false
    }

    fun reset() {
        lastKeyCode = Int.MIN_VALUE
        lastAcceptedAtMs = Long.MIN_VALUE
    }
}

/**
 * Semantic alias for [TvDpadThrottle] used across PH-20 D-pad repeat filtering helpers.
 */
typealias TvKeyDebounceGate = TvDpadThrottle

/**
 * TV-optimized focusable action modifier supporting:
 * - Touch click + D-Pad Center / Enter / Numpad Enter tap (`onClick`)
 * - 500ms Long-Press OK (`repeatCount >= 3` or press duration >= 500ms) for TV context menus (`onLongPress`)
 * - Smooth spring focus scale (`focusedScale = 1.04f`) + 2.dp luminous focus border ring
 * - Safe passthrough (`false`) for all unhandled OEM remote keys
 */
fun Modifier.tvFocusableAction(
    accentColor: Color = AmberGold,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.04f,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    var okPressDownAtMs by remember { mutableLongStateOf(0L) }
    var longPressConsumed by remember { mutableStateOf(false) }
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongPress by rememberUpdatedState(onLongPress)

    val isReducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (isFocused && !isReducedMotion) focusedScale else 1.0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "tv_focus_action_scale"
    )

    this
        .onFocusChanged { focusState ->
            val focusedNow = focusState.isFocused || focusState.hasFocus
            isFocused = focusedNow
            if (!focusedNow) {
                okPressDownAtMs = 0L
                longPressConsumed = false
            }
        }
        .onPreviewKeyEvent { keyEvent ->
            val isConfirmKey = keyEvent.key == Key.DirectionCenter ||
                keyEvent.key == Key.Enter ||
                keyEvent.key == Key.NumPadEnter
            if (!isConfirmKey) {
                false
            } else {
                when (keyEvent.type) {
                    KeyEventType.KeyDown -> {
                        val now = System.currentTimeMillis()
                        if (okPressDownAtMs == 0L) {
                            okPressDownAtMs = now
                            longPressConsumed = false
                        }
                        val longPressHandler = latestOnLongPress
                        if (longPressHandler != null && !longPressConsumed) {
                            val repeatCount = keyEvent.nativeKeyEvent.repeatCount
                            val heldDurationMs = now - okPressDownAtMs
                            if (repeatCount >= 3 || heldDurationMs >= 500L) {
                                longPressConsumed = true
                                longPressHandler()
                            }
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        if (okPressDownAtMs <= 0L) {
                            longPressConsumed = false
                            true
                        } else {
                            val now = System.currentTimeMillis()
                            val heldDurationMs = now - okPressDownAtMs
                            val wasLongPress = longPressConsumed
                            okPressDownAtMs = 0L
                            longPressConsumed = false
                            if (!wasLongPress) {
                                val longPressHandler = latestOnLongPress
                                if (longPressHandler != null && heldDurationMs >= 500L) {
                                    longPressHandler()
                                } else {
                                    latestOnClick()
                                }
                            }
                            true
                        }
                    }
                    else -> false
                }
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (isFocused) {
                Modifier.border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(accentColor, AmberGold, accentColor)
                    ),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
        // clickable() already provides a single native FocusTargetNode + pointer/semantics click handling.
        .clickable { latestOnClick() }
}

/**
 * Reusable Phone + Android TV D-Pad Focus & Scale Choreography Modifier:
 * - Tracks `.onFocusChanged { isFocused = it.isFocused }`
 * - Animates a `1.04f` scale when focused via an Android TV D-pad remote
 * - Renders a `2.dp` illuminated `accentColor` / `AmberGold` border ring when focused
 * - Triggers `onClick` on both touch tap and D-pad Center / Enter key press
 */
fun Modifier.luxuryFocusableCard(
    accentColor: Color = AmberGold,
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.04f,
    onClick: () -> Unit
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val latestOnClick by rememberUpdatedState(onClick)
    val isReducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (isFocused && !isReducedMotion) focusedScale else 1.0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "tv_focus_scale"
    )

    this
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused || focusState.hasFocus
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (isFocused) {
                Modifier.border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(accentColor, AmberGold, accentColor)
                    ),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
        .clickable { latestOnClick() }
}

/**
 * Reusable Phone + Android TV D-Pad Focus & Scale Choreography Modifier for HUD Pills,
 * Top Bar Controls, Navigation Chambers, and Dossier Tabs:
 * - Tracks `.onFocusChanged { isFocused = it.isFocused }`
 * - Animates a `1.06f` spring scale when focused via an Android TV D-Pad remote
 * - Draws a high-contrast `2.dp` `AmberGold` / `accentColor` focus border ring when focused
 * - Invokes `onClick` on both touch tap and D-Pad Center / Enter key press
 */
fun Modifier.tvFocusableControl(
    accentColor: Color = AmberGold,
    shape: Shape = RoundedCornerShape(50),
    focusedScale: Float = 1.06f,
    onClick: () -> Unit
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val latestOnClick by rememberUpdatedState(onClick)
    val isReducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (isFocused && !isReducedMotion) focusedScale else 1.0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "tv_focus_control_scale"
    )

    this
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused || focusState.hasFocus
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (isFocused) {
                Modifier.border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(accentColor, AmberGold, accentColor)
                    ),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
        .clickable { latestOnClick() }
}

/**
 * Alias for pill-shaped controls on Android TV and Phone.
 */
fun Modifier.tvFocusablePill(
    accentColor: Color = AmberGold,
    shape: Shape = RoundedCornerShape(50),
    focusedScale: Float = 1.06f,
    onClick: () -> Unit
): Modifier = tvFocusableControl(
    accentColor = accentColor,
    shape = shape,
    focusedScale = focusedScale,
    onClick = onClick
)

/**
 * Adaptive VOD Poster minimum cell width (`dp`) across Phone, Tablet, and 10-foot Android TV:
 * - Phone (`< 600dp`): `112dp` (fast 3-column poster density on handheld screens)
 * - Medium Tablet (`600..839dp`): `136dp`
 * - Expanded Tablet / Widescreen Android TV (`>= 840dp`): `156dp`
 */
fun calculateVodPosterMinCellDp(screenWidthDp: Int): Int {
    return when {
        screenWidthDp >= 840 -> 156
        screenWidthDp >= 600 -> 136
        else -> 112
    }
}

/**
 * Adaptive Live TV channel grid column count across Phone, Tablet, and 10-foot Android TV:
 * - Phone (`< 600dp`): `1` column (clean broadcast row list)
 * - Medium Tablet / Landscape (`600..839dp`): `2` columns
 * - Widescreen Android TV (`>= 840dp`): `3` columns (prevents stretching single rows across 55" TV)
 */
fun calculateLiveTvGridColumns(screenWidthDp: Int): Int {
    return when {
        screenWidthDp >= 840 -> 3
        screenWidthDp >= 600 -> 2
        else -> 1
    }
}

/**
 * Pure multi-resolution pane width calculator for 720p / 1080p / 4K Android TV layouts (PH-20 Phase 1).
 * Scales proportionally by [fraction] while clamping strictly within `[minDp, maxDp]`.
 */
fun resolveClampedTvPaneWidthDp(
    availableWidthDp: Int,
    fraction: Float,
    minDp: Int,
    maxDp: Int
): Int = (availableWidthDp * fraction).toInt().coerceIn(minDp, maxDp)

/**
 * Reusable Android TV focus region wrapper (PH-20 Phase 1):
 * Binds [regionRequester], groups descendants into a logical [focusGroup], and restores the last
 * focused child via [focusRestorer] (falling back to [fallbackChildRequester] when provided).
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.tvFocusRegion(
    regionRequester: FocusRequester,
    fallbackChildRequester: FocusRequester? = null
): Modifier = this
    .focusRequester(regionRequester)
    .focusGroup()
    .then(
        if (fallbackChildRequester != null) {
            Modifier.focusRestorer { fallbackChildRequester }
        } else {
            Modifier.focusRestorer()
        }
    )
