package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusableAction

/**
 * Reusable 10-foot Android TV Right-Side Leanback Drawer (ADR-005 / ADR-006):
 * - Semi-transparent dark backdrop scrim strictly behind a right-docked dark Liquid Prism glass panel.
 * - Clamps drawer width to `minOf(widthDp, maxWidth * 0.92f)` via `BoxWithConstraints` so narrow
 *   viewports never clip click coordinates off-screen.
 * - Traps D-Pad focus inside the drawer via `focusGroup()` + `FocusRequester.Cancel` directional guards
 *   and post-bubble key consumption so Left/Up/Down events never escape behind the scrim.
 * - Requests initial focus on the first focusable drawer control when opened.
 * - Handles Back button cleanly via `BackHandler(enabled = visible) { onDismiss() }`.
 * - Enforces >= 14sp body/subtitle readability for 10-foot viewing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRightSideDrawer(
    visible: Boolean,
    title: String,
    subtitle: String = "",
    widthDp: Dp = 420.dp,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val drawerFocusRequester = remember { FocusRequester() }
    val closeButtonFocusRequester = remember { FocusRequester() }

    LaunchedEffect(visible) {
        if (visible) {
            // Prefer moving focus into the drawer content container; fall back to the close control.
            val focusedContent = runCatching {
                drawerFocusRequester.requestFocus()
                true
            }.getOrDefault(false)
            if (!focusedContent) {
                runCatching { closeButtonFocusRequester.requestFocus() }
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .testTag("tv_right_side_drawer")
                .semantics {
                    contentDescription = "TV Side Drawer: $title"
                }
        ) {
            val clampedPanelWidth = minOf(widthDp, maxWidth * 0.92f)

            // Backdrop scrim strictly behind the right-side drawer panel so it never intercepts
            // clicks targeted at drawer children or merges drawer semantics.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.64f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("tv_right_side_drawer_scrim")
            )

            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                color = Color(0xF50B131E),
                border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.45f)),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .then(
                        with(this@AnimatedVisibility) {
                            Modifier.animateEnterExit(
                                enter = slideInHorizontally(initialOffsetX = { it }),
                                exit = slideOutHorizontally(targetOffsetX = { it })
                            )
                        }
                    )
                    .width(clampedPanelWidth)
                    .fillMaxHeight()
                    // Consume unconsumed background taps in Main pass (after children run)
                    // without attaching a competing clickable/semantics modifier to the panel.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { change ->
                                    if (!change.isConsumed) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    }
                    .focusGroup()
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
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
                                // Swallow directional events that reach the drawer boundary
                                // so focus cannot leak behind the scrim onto background screens.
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
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF121D2E),
                                        Color(0xFF0A111B),
                                        Color(0xFF070C14)
                                    )
                                )
                            )
                            .padding(horizontal = 24.dp, vertical = 22.dp)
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
                                        color = Champagne.copy(alpha = 0.85f),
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
                                    .testTag("tv_right_side_drawer_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close $title",
                                    tint = PaleGold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = AmberGold.copy(alpha = 0.22f))
                        Spacer(modifier = Modifier.height(16.dp))

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .focusRequester(drawerFocusRequester)
                                .focusGroup()
                                .testTag("tv_right_side_drawer_content"),
                            content = content
                        )
                    }
                }
            }
        }
    }

