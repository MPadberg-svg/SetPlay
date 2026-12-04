package com.example.ui.player.phone

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.StreamEntity
import com.example.ui.player.PlayerViewModel
import com.example.ui.theme.AmberGold
import com.example.ui.theme.LiveRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Pure 16:9 video-only floating mini-player card for Phone & Tablet touch edition (PH-13 Phase 3 / T-050).
 * - Fixed 216.dp x 122.dp (16:9) video surface with zero separate footer bar and zero buttons outside card bounds.
 * - Safe-area corner docking respecting top bar/search bar and bottom navigation bar insets.
 * - Tap-to-reveal >=48.dp controls (Expand, Play/Pause, Close) with 3000ms auto-hide.
 * - Velocity-projected corner spring snap and horizontal edge fling-to-dismiss.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayerCard(
    playerViewModel: PlayerViewModel,
    stream: StreamEntity,
    isLive: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    maxContainerWidthPx: Float,
    maxContainerHeightPx: Float,
    topSafeInsetPx: Float,
    bottomSafeInsetPx: Float,
    onExpandFullScreen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val densityScalar = density.density
    val coroutineScope = rememberCoroutineScope()

    val pipWidthDp = 216.dp
    val pipHeightDp = 122.dp
    val cardShape = RoundedCornerShape(14.dp)

    val pipWidthPx = with(density) { pipWidthDp.toPx() }
    val pipHeightPx = with(density) { pipHeightDp.toPx() }
    val marginPx = with(density) { 12.dp.toPx() }

    var snappedCornerName by rememberSaveable {
        mutableStateOf(MiniPlayerCorner.BOTTOM_END.name)
    }
    val snappedCorner = runCatching {
        MiniPlayerCorner.valueOf(snappedCornerName)
    }.getOrDefault(MiniPlayerCorner.BOTTOM_END)

    val targetOffset = MiniPlayerHost.resolveSafeCornerOffsetPx(
        corner = snappedCorner,
        pipWidthPx = pipWidthPx,
        pipHeightPx = pipHeightPx,
        containerWidthPx = maxContainerWidthPx,
        containerHeightPx = maxContainerHeightPx,
        marginPx = marginPx,
        topInsetPx = topSafeInsetPx,
        bottomInsetPx = bottomSafeInsetPx
    )

    val offsetX = remember { Animatable(targetOffset.xPx) }
    val offsetY = remember { Animatable(targetOffset.yPx) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(
        targetOffset.xPx,
        targetOffset.yPx,
        maxContainerWidthPx,
        maxContainerHeightPx
    ) {
        if (!isDragging) {
            launch {
                offsetX.animateTo(
                    targetValue = targetOffset.xPx,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                offsetY.animateTo(
                    targetValue = targetOffset.yPx,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
    }

    var showControls by remember { mutableStateOf(false) }
    LaunchedEffect(showControls, isPlaying) {
        if (showControls) {
            delay(3000L)
            showControls = false
        }
    }

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
        modifier = Modifier
            .offset {
                IntOffset(
                    x = offsetX.value.roundToInt(),
                    y = offsetY.value.roundToInt()
                )
            }
            .size(width = pipWidthDp, height = pipHeightDp)
            .clip(cardShape)
            .clipToBounds()
            .pointerInput(
                maxContainerWidthPx,
                maxContainerHeightPx,
                topSafeInsetPx,
                bottomSafeInsetPx
            ) {
                val velocityTracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        isDragging = true
                    },
                    onDragCancel = {
                        isDragging = false
                        val fallback = MiniPlayerHost.resolveSafeCornerOffsetPx(
                            corner = snappedCorner,
                            pipWidthPx = pipWidthPx,
                            pipHeightPx = pipHeightPx,
                            containerWidthPx = maxContainerWidthPx,
                            containerHeightPx = maxContainerHeightPx,
                            marginPx = marginPx,
                            topInsetPx = topSafeInsetPx,
                            bottomInsetPx = bottomSafeInsetPx
                        )
                        coroutineScope.launch {
                            launch {
                                offsetX.animateTo(
                                    targetValue = fallback.xPx,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            launch {
                                offsetY.animateTo(
                                    targetValue = fallback.yPx,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    },
                    onDragEnd = {
                        val velocity = velocityTracker.calculateVelocity()
                        val currentX = offsetX.value
                        val currentY = offsetY.value
                        isDragging = false

                        val shouldDismiss = MiniPlayerHost.shouldFlingDismiss(
                            currentX = currentX,
                            velocityXPxPerSec = velocity.x,
                            pipWidthPx = pipWidthPx,
                            containerWidthPx = maxContainerWidthPx,
                            density = densityScalar
                        )
                        if (shouldDismiss) {
                            onDismiss()
                        } else {
                            val nextCorner = MiniPlayerHost.resolveCornerWithVelocity(
                                currentX = currentX,
                                currentY = currentY,
                                velocityXPxPerSec = velocity.x,
                                velocityYPxPerSec = velocity.y,
                                pipWidthPx = pipWidthPx,
                                pipHeightPx = pipHeightPx,
                                containerWidthPx = maxContainerWidthPx,
                                containerHeightPx = maxContainerHeightPx
                            )
                            snappedCornerName = nextCorner.name
                            val snappedTarget = MiniPlayerHost.resolveSafeCornerOffsetPx(
                                corner = nextCorner,
                                pipWidthPx = pipWidthPx,
                                pipHeightPx = pipHeightPx,
                                containerWidthPx = maxContainerWidthPx,
                                containerHeightPx = maxContainerHeightPx,
                                marginPx = marginPx,
                                topInsetPx = topSafeInsetPx,
                                bottomInsetPx = bottomSafeInsetPx
                            )
                            coroutineScope.launch {
                                launch {
                                    offsetX.animateTo(
                                        targetValue = snappedTarget.xPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                                launch {
                                    offsetY.animateTo(
                                        targetValue = snappedTarget.yPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val minDragX = -pipWidthPx * 0.65f
                        val maxDragX = (maxContainerWidthPx - pipWidthPx * 0.35f).coerceAtLeast(0f)
                        val minDragY = topSafeInsetPx.coerceAtLeast(0f)
                        val maxDragY = (maxContainerHeightPx - bottomSafeInsetPx - pipHeightPx)
                            .coerceAtLeast(minDragY)

                        val newX = (offsetX.value + dragAmount.x).coerceIn(minDragX, maxDragX)
                        val newY = (offsetY.value + dragAmount.y).coerceIn(minDragY, maxDragY)
                        coroutineScope.launch {
                            offsetX.snapTo(newX)
                            offsetY.snapTo(newY)
                        }
                    }
                )
            }
            .testTag("mini_player_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    showControls = !showControls
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = playerViewModel.player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                },
                update = { playerView ->
                    playerView.player = playerViewModel.player
                },
                onRelease = { playerView ->
                    playerView.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Resting state overlays (when controls are hidden)
            if (!showControls) {
                when {
                    !isPlaying -> {
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "PAUSED",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    isLive -> {
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "●",
                                    color = LiveRed,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // Bottom edge: thin 2.dp AmberGold progress track for VOD (!isLive && durationMs > 0L)
            if (!isLive && durationMs > 0L) {
                val fraction = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .background(AmberGold)
                    )
                }
            }

            // Tap-to-reveal controls overlay with 3 cleanly spaced 48.dp touch targets inside the 16:9 card
            androidx.compose.animation.AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                ) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Expand fullscreen button (48.dp Box)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { onExpandFullScreen() }
                                .semantics {
                                    contentDescription = "Expand player"
                                    role = Role.Button
                                }
                                .testTag("mini_player_expand_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Play/Pause button (48.dp Box)
                        val playPauseLabel = if (isPlaying) "Pause" else "Play"
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(AmberGold)
                                .clickable { onTogglePlayPause() }
                                .semantics {
                                    contentDescription = playPauseLabel
                                    role = Role.Button
                                }
                                .testTag("mini_player_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        // Close button (48.dp Box)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { onDismiss() }
                                .semantics {
                                    contentDescription = "Close mini-player"
                                    role = Role.Button
                                }
                                .testTag("mini_player_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
