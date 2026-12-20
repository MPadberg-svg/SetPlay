package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusableAction

/**
 * Unified 10-foot Android TV Modal Host (PH-20 Phase 1):
 * - Direct in-window full-screen Liquid Prism glass overlay with deterministic post-frame focus (`withFrameNanos`).
 * - Strict 4-way directional focus trapping (`focusGroup()` + `FocusRequester.Cancel`) so D-pad focus
 *   cannot leak behind the backdrop scrim.
 * - Single-Back dismissal (`BackHandler` + `Key.Back` / `Key.Escape`) and automatic focus restoration
 *   to [restoreFocusRequester] on dispose.
 * - Non-scrolling by default (`allowVerticalScroll = false`) so widescreen TV modals keep QR codes
 *   and dual-column content cleanly on-screen without `bringIntoView` top-clipping.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvModalHost(
    visible: Boolean,
    title: String,
    subtitle: String = "",
    maxWidthFraction: Float = 0.78f,
    maxWidthDp: Dp = 760.dp,
    allowVerticalScroll: Boolean = false,
    initialFocusRequester: FocusRequester? = null,
    restoreFocusRequester: FocusRequester? = null,
    modalTestTag: String = "tv_modal_host",
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    if (!visible) return

    val contentFocusRequester = remember { FocusRequester() }
    val closeButtonFocusRequester = remember { FocusRequester() }

    DisposableEffect(visible) {
        onDispose {
            runCatching { restoreFocusRequester?.requestFocus() }
        }
    }

    LaunchedEffect(visible) {
        withFrameNanos { }
        val target = initialFocusRequester ?: contentFocusRequester
        val focusedTarget = runCatching {
            target.requestFocus()
            true
        }.getOrDefault(false)
        if (!focusedTarget) {
            runCatching { closeButtonFocusRequester.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
            .testTag(modalTestTag)
            .semantics {
                contentDescription = "TV Modal: $title"
            }
    ) {
        val clampedModalWidth = minOf(maxWidthDp, maxWidth * maxWidthFraction)
        val clampedMaxHeight = maxHeight * 0.90f

        // Full-screen backdrop scrim strictly behind the modal card
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("${modalTestTag}_scrim")
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF60B131E),
            border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.45f)),
            shadowElevation = 28.dp,
            modifier = Modifier
                .align(Alignment.Center)
                .width(clampedModalWidth)
                .heightIn(max = clampedMaxHeight)
                .focusGroup()
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) {
                        false
                    } else {
                        when (keyEvent.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionLeft,
                            Key.DirectionRight,
                            Key.DirectionUp,
                            Key.DirectionDown -> true
                            else -> false
                        }
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF132033),
                                Color(0xFF0B131E),
                                Color(0xFF070C14)
                            )
                        )
                    )
                    .padding(horizontal = 26.dp, vertical = 22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = title,
                            color = PaleGold,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = subtitle,
                                color = Champagne.copy(alpha = 0.86f),
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .focusRequester(closeButtonFocusRequester)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = CircleShape,
                                focusedScale = 1.06f,
                                onClick = onDismiss
                            )
                            .testTag("${modalTestTag}_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close $title",
                            tint = PaleGold,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = AmberGold.copy(alpha = 0.22f))
                Spacer(modifier = Modifier.height(16.dp))

                val bodyModifier = if (allowVerticalScroll) {
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .focusRequester(contentFocusRequester)
                        .focusGroup()
                        .testTag("${modalTestTag}_content")
                } else {
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(contentFocusRequester)
                        .focusGroup()
                        .testTag("${modalTestTag}_content")
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = bodyModifier,
                    content = content
                )
            }
        }
    }
}
