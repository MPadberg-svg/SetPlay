package com.example.ui.sync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.sync.DiscoveredTvHost
import com.example.data.sync.EphemeralPairingSession
import com.example.data.sync.PairedDeviceRecord
import com.example.data.sync.PairingQrPayloadV2
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncDiagnosticsState
import com.example.data.sync.SyncPairingController
import com.example.data.sync.SyncPlaybackErrorCode
import com.example.data.sync.SyncRole
import com.example.data.sync.SyncSessionLifecycleState
import com.example.data.sync.TvStateSnapshot
import com.example.data.sync.TvSyncManager
import com.example.data.sync.TvSyncSessionState
import com.example.data.sync.VaultSyncPayload
import com.example.data.sync.formatLastSyncedRelativeLabel
import com.example.ui.components.SetPlayOutlinedTextField
import com.example.ui.components.TvModalHost
import com.example.ui.theme.AmberGold
import com.example.ui.theme.ArenaFloodlightLime
import com.example.ui.theme.Champagne
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.KickoffCeruleanBlue
import com.example.ui.theme.KickoffOceanBase
import com.example.ui.theme.KickoffOceanElevated
import com.example.ui.theme.KickoffTropicalTeal
import com.example.ui.theme.LiveRed
import com.example.ui.theme.MetalCharcoal
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import com.example.ui.theme.tvFocusablePill
import com.example.util.SetPlayEdition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale

data class ParsedPairingUri(
    val ip: String,
    val port: Int,
    val codeOrPin: String,
    val v2Payload: PairingQrPayloadV2? = null
)

/**
 * Accepts BOTH Sync v2 (`setplay://pair?v=2&...`) and legacy v1 (`setplay://sync?...`) URIs.
 */
fun parseAnyPairingUri(raw: String): ParsedPairingUri? {
    val v2 = SyncPairingController.parsePairingUriV2(raw)
    if (v2 != null) {
        return ParsedPairingUri(
            ip = v2.ip,
            port = v2.port,
            codeOrPin = v2.code,
            v2Payload = v2
        )
    }
    val legacy = TvSyncManager.parseQrPairingPayload(raw) ?: return null
    return ParsedPairingUri(
        ip = legacy.first,
        port = legacy.second,
        codeOrPin = legacy.third,
        v2Payload = null
    )
}

/**
 * Sleek, unobtrusive Persistent TV Playback Pill (`testTag("tv_sync_companion_bar")`) for `SetPlayEdition.PHONE`:
 * - Leaves 100% of the screen above completely free for independent phone browsing (ADR-003).
 * - Displays TV Now Playing title, live/playing indicator (or subtle amber "Reconnecting..." badge when
 *   [lifecycleState] is DISCONNECTED/RECONNECTING), quick Play/Pause, Stop, optional Live Zap, Watch Here, and Leave Sync.
 * - Shows a compact inline error strip with a 1-tap "Resume Previous" button when [tvStateSnapshot.lastErrorCode] != NONE
 *   and [tvStateSnapshot.hasRollbackStream] is true.
 */
@Composable
fun TvSyncCompanionBar(
    syncState: TvSyncSessionState,
    onTogglePlayPauseOnTv: () -> Unit,
    onZapPrevOnTv: () -> Unit = {},
    onZapNextOnTv: () -> Unit = {},
    onPullStreamToPhone: () -> Unit = {},
    onLeaveSyncMode: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    modifier: Modifier = Modifier,
    tvStateSnapshot: TvStateSnapshot = TvStateSnapshot.empty(),
    lifecycleState: SyncSessionLifecycleState = if (syncState.isSyncActive) {
        SyncSessionLifecycleState.CONNECTED
    } else {
        SyncSessionLifecycleState.UNPAIRED
    },
    onStopPlaybackOnTv: () -> Unit = {},
    onRollbackPreviousOnTv: () -> Unit = {}
) {
    val effectiveTitle = tvStateSnapshot.streamName.ifBlank { syncState.tvNowPlayingTitle }
    val effectiveStreamId = tvStateSnapshot.streamId.ifBlank { syncState.tvNowPlayingStreamId }
    val effectiveType = tvStateSnapshot.streamType.ifBlank { syncState.tvNowPlayingType }
    val effectiveIsPlaying = if (tvStateSnapshot.stateVersion > 0L) {
        tvStateSnapshot.isPlaying
    } else {
        syncState.tvIsPlaying
    }
    val hasActiveTvStream = effectiveStreamId.isNotBlank() || effectiveTitle.isNotBlank()
    val isLiveTvOnTv = effectiveType.equals("live", ignoreCase = true)
    val peerLabel = syncState.connectedPeerName.ifBlank { "Smart TV" }
    val isReconnecting = lifecycleState == SyncSessionLifecycleState.DISCONNECTED ||
        lifecycleState == SyncSessionLifecycleState.RECONNECTING
    val hasPlaybackError = tvStateSnapshot.lastErrorCode != SyncPlaybackErrorCode.NONE

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .testTag("tv_sync_companion_bar"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            color = Color(0xF5071722),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.horizontalGradient(
                    if (isReconnecting) {
                        listOf(AmberGold, AmberGold.copy(alpha = 0.55f), KickoffCeruleanBlue)
                    } else {
                        listOf(ArenaFloodlightLime, KickoffTropicalTeal, AmberGold)
                    }
                )
            ),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Live/Playing or Amber Reconnecting Indicator + TV Now Playing Title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenSyncSheet() }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    val accentDotColor = when {
                        isReconnecting -> AmberGold
                        effectiveIsPlaying -> ArenaFloodlightLime
                        else -> KickoffTropicalTeal
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accentDotColor.copy(alpha = 0.18f))
                            .border(1.dp, accentDotColor, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = "TV Sync Active",
                            tint = accentDotColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accentDotColor)
                            )
                            Text(
                                text = if (hasActiveTvStream) {
                                    effectiveTitle
                                } else {
                                    "TV Ready • $peerLabel"
                                },
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }

                        if (isReconnecting) {
                            Surface(
                                color = AmberGold.copy(alpha = 0.20f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.7.dp, AmberGold.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .testTag("tv_sync_reconnecting_badge")
                            ) {
                                Text(
                                    text = "Reconnecting...",
                                    color = AmberGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        } else {
                            Text(
                                text = when {
                                    lifecycleState == SyncSessionLifecycleState.SWITCHING_MEDIA ->
                                        "Switching on $peerLabel..."
                                    hasActiveTvStream && effectiveIsPlaying && isLiveTvOnTv ->
                                        "LIVE on $peerLabel • Tap for TV Remote"
                                    hasActiveTvStream && effectiveIsPlaying ->
                                        "Playing on $peerLabel • Browse freely"
                                    hasActiveTvStream ->
                                        "Paused on $peerLabel • Tap for TV Remote"
                                    else ->
                                        "Paired with $peerLabel • Tap any stream to play on TV"
                                },
                                color = ArenaFloodlightLime,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Right: Compact Quick Transport & Session Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isLiveTvOnTv) {
                        Surface(
                            color = KickoffOceanElevated,
                            shape = CircleShape,
                            border = BorderStroke(0.9.dp, PaleGold.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .tvFocusableControl(
                                    accentColor = AmberGold,
                                    shape = CircleShape,
                                    onClick = onZapPrevOnTv
                                )
                                .testTag("tv_sync_zap_prev_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = "Previous TV Channel",
                                    tint = PaleGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            color = KickoffOceanElevated,
                            shape = CircleShape,
                            border = BorderStroke(0.9.dp, PaleGold.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .tvFocusableControl(
                                    accentColor = AmberGold,
                                    shape = CircleShape,
                                    onClick = onZapNextOnTv
                                )
                                .testTag("tv_sync_zap_next_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next TV Channel",
                                    tint = PaleGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Quick Play / Pause Toggle on TV
                    Surface(
                        color = AmberGold,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .tvFocusableControl(
                                accentColor = AmberGold,
                                shape = CircleShape,
                                onClick = onTogglePlayPauseOnTv
                            )
                            .testTag("tv_sync_play_pause_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (effectiveIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (effectiveIsPlaying) "Pause TV" else "Play TV",
                                tint = DarkGraphite,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // Quick Stop Playback on TV
                    Surface(
                        color = KickoffOceanElevated,
                        shape = CircleShape,
                        border = BorderStroke(0.9.dp, Color(0xFFFF8A8A).copy(alpha = 0.70f)),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .tvFocusableControl(
                                accentColor = LiveRed,
                                shape = CircleShape,
                                onClick = onStopPlaybackOnTv
                            )
                            .testTag("tv_sync_stop_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop TV Playback",
                                tint = Color(0xFFFF9E9E),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    // Pull Stream from TV to Phone ("Watch Here")
                    Surface(
                        color = KickoffTropicalTeal.copy(alpha = if (hasActiveTvStream) 0.22f else 0.12f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.9.dp, KickoffTropicalTeal.copy(alpha = if (hasActiveTvStream) 1f else 0.55f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .tvFocusablePill(
                                accentColor = KickoffTropicalTeal,
                                shape = RoundedCornerShape(50),
                                onClick = onPullStreamToPhone
                            )
                            .testTag("tv_sync_pull_to_phone_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = "Watch Here on Phone",
                                tint = KickoffTropicalTeal,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Watch Here",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Leave Sync Mode
                    Surface(
                        color = LiveRed.copy(alpha = 0.18f),
                        shape = CircleShape,
                        border = BorderStroke(0.9.dp, LiveRed.copy(alpha = 0.70f)),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .tvFocusableControl(
                                accentColor = LiveRed,
                                shape = CircleShape,
                                onClick = onLeaveSyncMode
                            )
                            .testTag("tv_sync_leave_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.LinkOff,
                                contentDescription = "Leave Sync",
                                tint = Color(0xFFFF8A8A),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // Compact inline playback error strip with 1-tap "Resume Previous" rollback button
        AnimatedVisibility(visible = hasPlaybackError) {
            Surface(
                color = Color(0xF5260C12),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, LiveRed.copy(alpha = 0.85f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_sync_inline_error_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "TV Playback Error",
                            tint = AmberGold,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tvStateSnapshot.lastErrorMessage.ifBlank {
                                "TV playback issue (${tvStateSnapshot.lastErrorCode.name})"
                            },
                            color = Color(0xFFFFD4D4),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (tvStateSnapshot.hasRollbackStream) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = AmberGold,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(50),
                                    onClick = onRollbackPreviousOnTv
                                )
                                .testTag("tv_sync_resume_previous_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Undo,
                                    contentDescription = "Resume Previous Stream",
                                    tint = DarkGraphite,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Resume Previous",
                                    color = DarkGraphite,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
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
 * Strict Device-Context Separated ModalBottomSheet (`testTag("tv_sync_modal_sheet")`):
 * - On `SetPlayEdition.PHONE`:
 *   • Connected: Expanded TV Control Sheet separating "Control TV Playback" and "Send Current Page to TV",
 *     plus "Disconnect & Forget TV" (keeps TV playback uninterrupted).
 *   • Unpaired: Auto-discovered LAN TVs (NsdManager), 6-character Crockford Base32 input (`XXX-XXX`),
 *     and QR scanner accepting both v2 (`setplay://pair?v=2&...`) and legacy (`setplay://sync?...`) URIs.
 * - On `SetPlayEdition.TV`:
 *   • Displays rotating 90-second Crockford Base32 pairing code (`XXX-XXX`) with countdown, 4-char visual
 *     fingerprint, reversible QR code, and D-pad focusable "Paired Phones" list (up to 5 devices with Revoke).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvSyncModalSheet(
    syncState: TvSyncSessionState,
    qrPayload: String,
    hasSavedTvHost: Boolean,
    savedTvHostName: String,
    savedTvHostSummary: Triple<String, Int, String>?,
    statusErrorMessage: String?,
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE,
    defaultToTvHostTab: Boolean = false,
    isHomeLanConnected: Boolean = TvSyncManager.isHomeLanConnected(androidx.compose.ui.platform.LocalContext.current),
    onStartTvHostMode: () -> Unit,
    onStartPhoneDiscovery: () -> Unit,
    onConnectToTv: (ip: String, port: Int, pin: String) -> Unit,
    onReconnectLastTv: () -> Unit,
    onLeaveSyncMode: () -> Unit,
    onDismiss: () -> Unit,
    tvStateSnapshot: TvStateSnapshot = TvStateSnapshot.empty(),
    lifecycleState: SyncSessionLifecycleState = if (syncState.isSyncActive) {
        SyncSessionLifecycleState.CONNECTED
    } else {
        SyncSessionLifecycleState.UNPAIRED
    },
    activePairingSession: EphemeralPairingSession? = null,
    pairedDevices: List<PairedDeviceRecord> = emptyList(),
    currentPhoneScreenName: String = "HOME",
    onControlTvPlayback: (action: String, value: String, seekSeconds: Int) -> Unit = { _, _, _ -> },
    onStopTvPlayback: () -> Unit = {},
    onSendCurrentPageToTv: () -> Unit = {},
    onRollbackPreviousOnTv: () -> Unit = {},
    onRequestTakeControlLease: () -> Unit = {},
    onDisconnectAndForgetTv: () -> Unit = onLeaveSyncMode,
    onRevokePairedDevice: (deviceId: String) -> Unit = {},
    onRotatePairingSession: () -> Unit = {},
    isV2WebSocketActive: Boolean = false,
    onRotatePin: () -> Unit = onRotatePairingSession,
    pendingIncomingAccountImport: VaultSyncPayload? = null,
    onConfirmIncomingAccountImport: () -> Unit = {},
    onDismissIncomingAccountImport: () -> Unit = {},
    syncDiagnostics: SyncDiagnosticsState = SyncDiagnosticsState(),
    onTriggerManualSyncNow: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveEdition = if (defaultToTvHostTab) SetPlayEdition.TV else activeEdition

    var ipInput by remember(savedTvHostSummary) {
        mutableStateOf(savedTvHostSummary?.first ?: "")
    }
    var pinInput by remember(savedTvHostSummary) {
        mutableStateOf(
            savedTvHostSummary?.third?.let { SyncCryptoEngine.formatCrockfordCode(it) } ?: ""
        )
    }
    var showCameraScanner by remember { mutableStateOf(false) }

    LaunchedEffect(effectiveEdition) {
        if (effectiveEdition == SetPlayEdition.PHONE) {
            onStartPhoneDiscovery()
        } else {
            onStartTvHostMode()
        }
    }

    if (effectiveEdition == SetPlayEdition.TV) {
        val rotateCodeFocusRequester = remember { FocusRequester() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("tv_sync_modal_sheet")
        ) {
            TvModalHost(
                visible = true,
                title = "Phone-to-TV Sync",
                subtitle = "Scan QR or enter pairing code inside the SetPlay Phone app",
                maxWidthFraction = 0.88f,
                maxWidthDp = 820.dp,
                allowVerticalScroll = false,
                initialFocusRequester = rotateCodeFocusRequester,
                modalTestTag = "tv_sync_modal_host",
                onDismiss = onDismiss
            ) {
                TvHostWidescreenSyncContent(
                    syncState = syncState,
                    qrPayload = qrPayload,
                    activePairingSession = activePairingSession,
                    pairedDevices = pairedDevices,
                    isV2WebSocketActive = isV2WebSocketActive,
                    pendingIncomingAccountImport = pendingIncomingAccountImport,
                    rotateCodeFocusRequester = rotateCodeFocusRequester,
                    onRotatePairingSession = onRotatePairingSession,
                    onRotatePin = onRotatePin,
                    onRevokePairedDevice = onRevokePairedDevice,
                    onConfirmIncomingAccountImport = onConfirmIncomingAccountImport,
                    onDismissIncomingAccountImport = onDismissIncomingAccountImport,
                    lifecycleState = lifecycleState,
                    syncDiagnostics = syncDiagnostics,
                    onTriggerManualSyncNow = onTriggerManualSyncNow
                )
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = DarkGraphite,
            modifier = Modifier.testTag("tv_sync_modal_sheet")
        ) {
            TvSyncSheetContent(
                syncState = syncState,
                qrPayload = qrPayload,
                hasSavedTvHost = hasSavedTvHost,
                savedTvHostName = savedTvHostName,
                savedTvHostSummary = savedTvHostSummary,
                statusErrorMessage = statusErrorMessage,
                activeEdition = effectiveEdition,
                isHomeLanConnected = isHomeLanConnected,
                ipInput = ipInput,
                onIpInputChange = { ipInput = it },
                pinInput = pinInput,
                onPinInputChange = { pinInput = it },
                showCameraScanner = showCameraScanner,
                onToggleCameraScanner = { showCameraScanner = !showCameraScanner },
                onConnectToTv = onConnectToTv,
                onReconnectLastTv = onReconnectLastTv,
                onLeaveSyncMode = onLeaveSyncMode,
                onDismiss = onDismiss,
                tvStateSnapshot = tvStateSnapshot,
                lifecycleState = lifecycleState,
                activePairingSession = activePairingSession,
                pairedDevices = pairedDevices,
                currentPhoneScreenName = currentPhoneScreenName,
                onControlTvPlayback = onControlTvPlayback,
                onStopTvPlayback = onStopTvPlayback,
                onSendCurrentPageToTv = onSendCurrentPageToTv,
                onRollbackPreviousOnTv = onRollbackPreviousOnTv,
                onRequestTakeControlLease = onRequestTakeControlLease,
                onDisconnectAndForgetTv = onDisconnectAndForgetTv,
                onRevokePairedDevice = onRevokePairedDevice,
                onRotatePairingSession = onRotatePairingSession,
                isV2WebSocketActive = isV2WebSocketActive,
                onRotatePin = onRotatePin,
                pendingIncomingAccountImport = pendingIncomingAccountImport,
                onConfirmIncomingAccountImport = onConfirmIncomingAccountImport,
                onDismissIncomingAccountImport = onDismissIncomingAccountImport,
                syncDiagnostics = syncDiagnostics,
                onTriggerManualSyncNow = onTriggerManualSyncNow
            )
        }
    }
}

/**
 * Strictly Android TV (`SetPlayEdition.TV`) widescreen 2-column Sync Host layout (PH-20 Phase 2):
 * Keeps 100% of the scannable QR code immediately visible and unclipped on the left while
 * placing the Pairing Code, New Code/Rotate PIN control, and Paired Phones management on the right.
 */
@Composable
private fun TvHostWidescreenSyncContent(
    syncState: TvSyncSessionState,
    qrPayload: String,
    activePairingSession: EphemeralPairingSession?,
    pairedDevices: List<PairedDeviceRecord>,
    isV2WebSocketActive: Boolean,
    pendingIncomingAccountImport: VaultSyncPayload?,
    rotateCodeFocusRequester: FocusRequester,
    onRotatePairingSession: () -> Unit,
    onRotatePin: () -> Unit,
    onRevokePairedDevice: (String) -> Unit,
    onConfirmIncomingAccountImport: () -> Unit,
    onDismissIncomingAccountImport: () -> Unit,
    lifecycleState: SyncSessionLifecycleState = SyncSessionLifecycleState.UNPAIRED,
    syncDiagnostics: SyncDiagnosticsState = SyncDiagnosticsState(),
    onTriggerManualSyncNow: () -> Unit = {}
) {
    val currentV2Session = activePairingSession
    val isV2SessionActive = (isV2WebSocketActive || syncState.v2WsPort > 0) && currentV2Session != null
    var remainingSeconds by remember(isV2SessionActive, currentV2Session?.expiresAtMs) {
        mutableLongStateOf(
            if (isV2SessionActive && currentV2Session != null) {
                ((currentV2Session.expiresAtMs - System.currentTimeMillis()) / 1000L).coerceIn(0L, 90L)
            } else {
                0L
            }
        )
    }

    LaunchedEffect(isV2SessionActive, currentV2Session?.expiresAtMs) {
        if (isV2SessionActive && currentV2Session != null) {
            while (isActive) {
                val rem = ((currentV2Session.expiresAtMs - System.currentTimeMillis()) / 1000L)
                    .coerceAtLeast(0L)
                remainingSeconds = rem
                if (rem <= 0L) {
                    onRotatePairingSession()
                    break
                }
                delay(1000L)
            }
        }
    }

    val rawAuthoritativePin = syncState.pairingPin.trim()
    val formattedHttpPin = if (rawAuthoritativePin.length == 6) {
        "${rawAuthoritativePin.substring(0, 3)}-${rawAuthoritativePin.substring(3)}"
    } else {
        rawAuthoritativePin.ifBlank { "------" }
    }
    val displayFormattedCode = if (isV2SessionActive && currentV2Session != null) {
        currentV2Session.formattedCode
    } else {
        formattedHttpPin
    }
    val qrPinOverride = if (isV2SessionActive && currentV2Session != null) {
        currentV2Session.code
    } else {
        rawAuthoritativePin
    }
    val displayFingerprint = if (isV2SessionActive && currentV2Session != null) {
        currentV2Session.fingerprint
    } else {
        ""
    }
    val hostIpDisplay = syncState.localIpAddress.ifBlank { "Connecting…" }
    val displayedDevices = pairedDevices.take(SyncPairingController.MAX_PAIRED_DEVICES)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Optional compact top banner when a paired phone pushes an account import
        if (pendingIncomingAccountImport != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = KickoffOceanElevated),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, AmberGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_incoming_account_import_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Confirm Account Import",
                            tint = AmberGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Accept account from paired phone?",
                                color = PaleGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pendingIncomingAccountImport.playlistName.ifBlank { "Xtream Account" }} • ${pendingIncomingAccountImport.serverUrl}",
                                color = Champagne,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = KickoffTropicalTeal.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KickoffTropicalTeal),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .tvFocusableAction(
                                    accentColor = KickoffTropicalTeal,
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = onConfirmIncomingAccountImport
                                )
                                .testTag("tv_confirm_account_import_btn")
                        ) {
                            Text(
                                text = "Approve",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .tvFocusableAction(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = onDismissIncomingAccountImport
                                )
                                .testTag("tv_dismiss_account_import_btn")
                        ) {
                            Text(
                                text = "Dismiss",
                                color = Champagne,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        // Widescreen 2-Column TV Layout: Unclipped QR on left (40%), Pairing & Paired Phones on right (60%)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top
        ) {
            // LEFT COLUMN (40%): White quiet-zone QR card + concise 2-line SetPlay Phone app instruction
            Column(
                modifier = Modifier.weight(0.40f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.85f)),
                    shadowElevation = 6.dp
                ) {
                    Box(
                        modifier = Modifier.padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TvQrCodeCanvas(
                            payload = qrPayload,
                            ipOverride = syncState.localIpAddress,
                            portOverride = syncState.serverPort,
                            pinOverride = qrPinOverride,
                            modifier = Modifier
                                .size(196.dp)
                                .testTag("tv_sync_qr_canvas")
                        )
                    }
                }

                Text(
                    text = "Open SetPlay on your phone → Tap TV Sync → Scan this QR code (not a web browser)",
                    color = Champagne,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                if (syncDiagnostics.isConnected || syncDiagnostics.pendingLocalChangesCount > 0) {
                    val tvIsReconnecting = lifecycleState == SyncSessionLifecycleState.DISCONNECTED ||
                        lifecycleState == SyncSessionLifecycleState.RECONNECTING
                    SyncV3DiagnosticsCard(
                        diagnostics = syncDiagnostics,
                        onSyncNow = onTriggerManualSyncNow,
                        isReconnecting = tvIsReconnecting
                    )
                }
            }

            // RIGHT COLUMN (60%): Pairing Code Card + Paired Phones Card
            Column(
                modifier = Modifier.weight(0.60f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Pairing Code Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.2.dp, AmberGold.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isV2SessionActive) "EPHEMERAL PAIRING CODE" else "TV PAIRING PIN",
                                color = Champagne,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                            if (isV2SessionActive) {
                                Surface(
                                    color = KickoffTropicalTeal.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(0.8.dp, KickoffTropicalTeal),
                                    modifier = Modifier.testTag("tv_sync_countdown_label")
                                ) {
                                    Text(
                                        text = "Rotates in ${remainingSeconds}s",
                                        color = KickoffTropicalTeal,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TabularNumeralTextStyle,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = displayFormattedCode,
                            color = AmberGold,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 2.sp,
                            style = TabularNumeralTextStyle,
                            modifier = Modifier.testTag("tv_sync_crockford_code")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isV2SessionActive && displayFingerprint.isNotEmpty()) {
                                Surface(
                                    color = KickoffOceanElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(0.9.dp, PaleGold.copy(alpha = 0.6f)),
                                    modifier = Modifier.testTag("tv_sync_fingerprint_badge")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Security,
                                            contentDescription = "Visual Key Fingerprint",
                                            tint = ArenaFloodlightLime,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Fingerprint: $displayFingerprint",
                                            color = PaleGold,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TabularNumeralTextStyle
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = Color.White.copy(alpha = 0.09f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .focusRequester(rotateCodeFocusRequester)
                                    .tvFocusableAction(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = if (isV2SessionActive) onRotatePairingSession else onRotatePin
                                    )
                                    .testTag("tv_sync_rotate_code_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = if (isV2SessionActive) "New Code" else "Rotate PIN",
                                        tint = PaleGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isV2SessionActive) "New Code" else "Rotate PIN",
                                        color = PaleGold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        Text(
                            text = "SetPlay App IP: $hostIpDisplay:${syncState.serverPort}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 2. Paired Phones Card (internally scrollable ONLY when >2 devices paired)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, KickoffTropicalTeal.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_sync_paired_phones_section")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Devices,
                                contentDescription = null,
                                tint = KickoffTropicalTeal,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Paired Phones (${pairedDevices.size.coerceAtMost(5)}/5)",
                                color = PaleGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        if (displayedDevices.isEmpty()) {
                            Text(
                                text = "No paired phones yet. Scan the QR or enter the code inside the SetPlay Phone app.",
                                color = Champagne,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        } else {
                            val listModifier = if (displayedDevices.size > 2) {
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 132.dp)
                                    .verticalScroll(rememberScrollState())
                            } else {
                                Modifier.fillMaxWidth()
                            }
                            Column(
                                modifier = listModifier,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                displayedDevices.forEach { device ->
                                    Surface(
                                        color = DarkGraphite,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Smartphone,
                                                    contentDescription = null,
                                                    tint = ArenaFloodlightLime,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = device.deviceName.ifBlank { "SetPlay Phone" },
                                                        color = Color.White,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "Trusted • ID ${device.deviceId.take(10)}",
                                                        color = Champagne,
                                                        fontSize = 10.5.sp
                                                    )
                                                }
                                            }

                                            Surface(
                                                color = LiveRed.copy(alpha = 0.22f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, LiveRed),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(50))
                                                    .tvFocusableAction(
                                                        accentColor = LiveRed,
                                                        shape = RoundedCornerShape(50),
                                                        onClick = { onRevokePairedDevice(device.deviceId) }
                                                    )
                                                    .testTag("tv_sync_revoke_device_${device.deviceId}")
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = "Revoke ${device.deviceName}",
                                                        tint = Color(0xFFFFB4B4),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = "Revoke",
                                                        color = Color(0xFFFFB4B4),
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
                    }
                }
            }
        }
    }
}

/**
 * Reusable inner content of `TvSyncModalSheet` so both `ModalBottomSheet` and unit/Robolectric
 * UI tests can verify strict device-context separation and Sync v2 UX deterministically.
 */
@Composable
fun TvSyncSheetContent(
    syncState: TvSyncSessionState,
    qrPayload: String,
    hasSavedTvHost: Boolean,
    savedTvHostName: String,
    savedTvHostSummary: Triple<String, Int, String>?,
    statusErrorMessage: String?,
    activeEdition: SetPlayEdition,
    isHomeLanConnected: Boolean = true,
    ipInput: String = savedTvHostSummary?.first ?: "",
    onIpInputChange: (String) -> Unit = {},
    pinInput: String = savedTvHostSummary?.third ?: "",
    onPinInputChange: (String) -> Unit = {},
    showCameraScanner: Boolean = false,
    onToggleCameraScanner: () -> Unit = {},
    onConnectToTv: (ip: String, port: Int, pin: String) -> Unit,
    onReconnectLastTv: () -> Unit,
    onLeaveSyncMode: () -> Unit,
    onDismiss: () -> Unit,
    tvStateSnapshot: TvStateSnapshot = TvStateSnapshot.empty(),
    lifecycleState: SyncSessionLifecycleState = if (syncState.isSyncActive) {
        SyncSessionLifecycleState.CONNECTED
    } else {
        SyncSessionLifecycleState.UNPAIRED
    },
    activePairingSession: EphemeralPairingSession? = null,
    pairedDevices: List<PairedDeviceRecord> = emptyList(),
    currentPhoneScreenName: String = "HOME",
    onControlTvPlayback: (action: String, value: String, seekSeconds: Int) -> Unit = { _, _, _ -> },
    onStopTvPlayback: () -> Unit = {},
    onSendCurrentPageToTv: () -> Unit = {},
    onRollbackPreviousOnTv: () -> Unit = {},
    onRequestTakeControlLease: () -> Unit = {},
    onDisconnectAndForgetTv: () -> Unit = onLeaveSyncMode,
    onRevokePairedDevice: (deviceId: String) -> Unit = {},
    onRotatePairingSession: () -> Unit = {},
    enableInternalScroll: Boolean = true,
    isV2WebSocketActive: Boolean = false,
    onRotatePin: () -> Unit = onRotatePairingSession,
    pendingIncomingAccountImport: VaultSyncPayload? = null,
    onConfirmIncomingAccountImport: () -> Unit = {},
    onDismissIncomingAccountImport: () -> Unit = {},
    syncDiagnostics: SyncDiagnosticsState = SyncDiagnosticsState(),
    onTriggerManualSyncNow: () -> Unit = {}
) {
    val effectiveIsPlaying = if (tvStateSnapshot.stateVersion > 0L) {
        tvStateSnapshot.isPlaying
    } else {
        syncState.tvIsPlaying
    }
    val effectiveNowPlayingTitle = tvStateSnapshot.streamName.ifBlank { syncState.tvNowPlayingTitle }
    val effectiveSubtitleLang = tvStateSnapshot.activeSubtitleLang.ifBlank { syncState.tvActiveSubtitleLang }
    val isReconnecting = lifecycleState == SyncSessionLifecycleState.DISCONNECTED ||
        lifecycleState == SyncSessionLifecycleState.RECONNECTING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .then(if (enableInternalScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = if (enableInternalScroll) 20.dp else 0.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MetalCharcoal)
                        .border(1.dp, AmberGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.CastConnected,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = if (activeEdition == SetPlayEdition.TV) {
                            "SetPlay TV — Wi-Fi Companion Host"
                        } else if (syncState.isSyncActive) {
                            "TV Remote & Control Center"
                        } else {
                            "SetPlay Phone → TV Wi-Fi Sync"
                        },
                        color = PaleGold,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (activeEdition == SetPlayEdition.TV) {
                            "Encrypted LAN Sync v2 • Rotating 90s Pairing Code"
                        } else if (syncState.isSyncActive) {
                            "Independent Phone Browsing • Explicit TV Control"
                        } else {
                            "Pair your phone to SetPlay TV on the same Home Wi-Fi"
                        },
                        color = Champagne,
                        fontSize = 11.5.sp
                    )
                }
            }

            Surface(
                color = Color.White.copy(alpha = 0.08f),
                shape = CircleShape,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .tvFocusableControl(
                        accentColor = AmberGold,
                        shape = CircleShape,
                        onClick = onDismiss
                    )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Champagne,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Home Wi-Fi Connectivity Warning Banner when no private LAN interface is active
        if (!isHomeLanConnected && syncState.localIpAddress.let { it.isBlank() || it == "127.0.0.1" }) {
            Surface(
                color = LiveRed.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, LiveRed.copy(alpha = 0.75f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_sync_wifi_warning_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = Color(0xFFFF9E9E),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Wi-Fi Not Connected — Please connect to your Home Wi-Fi network.",
                        color = Color(0xFFFFD2D2),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Active Sync Status Banner
        if (syncState.isSyncActive) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isReconnecting) Color(0xFF231A0B) else Color(0xFF0A221E)
                ),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, if (isReconnecting) AmberGold else ArenaFloodlightLime),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isReconnecting) Icons.Default.Refresh else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (isReconnecting) AmberGold else ArenaFloodlightLime,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = when {
                                    isReconnecting -> "Reconnecting to ${syncState.connectedPeerName.ifBlank { "SetPlay TV" }}..."
                                    activeEdition == SetPlayEdition.TV || syncState.role == SyncRole.TV_HOST -> {
                                        if (syncState.connectedPeerName.isNotBlank()) {
                                            "Paired with ${syncState.connectedPeerName} • Sync Active"
                                        } else {
                                            "TV Host Ready on ${syncState.localIpAddress}:${syncState.serverPort}"
                                        }
                                    }
                                    else -> "Connected to ${syncState.connectedPeerName.ifBlank { "SetPlay TV" }} • Direct TV Streaming"
                                },
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (syncState.lastSyncStatusMessage.isNotBlank()) {
                                Text(
                                    text = syncState.lastSyncStatusMessage,
                                    color = Champagne,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = LiveRed.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, LiveRed),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .tvFocusablePill(
                                accentColor = LiveRed,
                                shape = RoundedCornerShape(50),
                                onClick = onLeaveSyncMode
                            )
                    ) {
                        Text(
                            text = "Disconnect",
                            color = Color(0xFFFFB4B4),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (syncState.isSyncActive || syncDiagnostics.isConnected || syncDiagnostics.pendingLocalChangesCount > 0) {
            SyncV3DiagnosticsCard(
                diagnostics = syncDiagnostics,
                onSyncNow = onTriggerManualSyncNow,
                isReconnecting = isReconnecting
            )
        }

        if (activeEdition == SetPlayEdition.PHONE && syncState.isSyncActive) {
            // =====================================================================
            // PHONE EDITION (CONNECTED): TWO-WAY EXPLICIT TV CONTROL SHEET
            // =====================================================================

            // Action Group 1: Control TV Playback (Zero interruption to active playback)
            Card(
                colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, KickoffTropicalTeal.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_sync_control_playback_section")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Control TV Playback",
                                color = PaleGold,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (effectiveNowPlayingTitle.isNotBlank()) {
                                    "Now on TV: $effectiveNowPlayingTitle"
                                } else {
                                    "Zero interruption to active playback"
                                },
                                color = Champagne,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (tvStateSnapshot.lastErrorCode == SyncPlaybackErrorCode.UNAUTHORIZED_LEASE) {
                            Surface(
                                color = AmberGold,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onRequestTakeControlLease() }
                                    .testTag("tv_sync_take_control_btn")
                            ) {
                                Text(
                                    text = "Take Control",
                                    color = DarkGraphite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Transport Controls Row: Zap Prev | -10s | Play/Pause | +10s | Zap Next | Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SheetTransportIconButton(
                            icon = Icons.Default.SkipPrevious,
                            contentDescription = "Zap Previous Channel",
                            tint = PaleGold,
                            containerColor = KickoffOceanElevated,
                            testTagName = "tv_sync_sheet_zap_prev_btn",
                            onClick = { onControlTvPlayback("ZAP_PREV", "", 0) }
                        )
                        SheetTransportIconButton(
                            icon = Icons.Default.Replay10,
                            contentDescription = "Rewind 10 Seconds",
                            tint = Color.White,
                            containerColor = KickoffOceanElevated,
                            testTagName = "tv_sync_sheet_seek_back_btn",
                            onClick = { onControlTvPlayback("SEEK_RELATIVE", "", -10) }
                        )
                        Surface(
                            color = AmberGold,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onControlTvPlayback("TOGGLE_PLAY_PAUSE", "", 0) }
                                .testTag("tv_sync_sheet_play_pause_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (effectiveIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (effectiveIsPlaying) "Pause TV" else "Play TV",
                                    tint = DarkGraphite,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        SheetTransportIconButton(
                            icon = Icons.Default.Forward10,
                            contentDescription = "Forward 10 Seconds",
                            tint = Color.White,
                            containerColor = KickoffOceanElevated,
                            testTagName = "tv_sync_sheet_seek_fwd_btn",
                            onClick = { onControlTvPlayback("SEEK_RELATIVE", "", 10) }
                        )
                        SheetTransportIconButton(
                            icon = Icons.Default.SkipNext,
                            contentDescription = "Zap Next Channel",
                            tint = PaleGold,
                            containerColor = KickoffOceanElevated,
                            testTagName = "tv_sync_sheet_zap_next_btn",
                            onClick = { onControlTvPlayback("ZAP_NEXT", "", 0) }
                        )
                        SheetTransportIconButton(
                            icon = Icons.Default.Stop,
                            contentDescription = "Stop TV Playback",
                            tint = Color(0xFFFF8A8A),
                            containerColor = LiveRed.copy(alpha = 0.22f),
                            testTagName = "tv_sync_sheet_stop_btn",
                            onClick = onStopTvPlayback
                        )
                    }

                    // Subtitle Quick Selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_sync_sheet_subtitles_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subtitles,
                            contentDescription = "TV Subtitles",
                            tint = KickoffTropicalTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Subtitles:",
                            color = Champagne,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        listOf("Off" to "off", "EN" to "en", "AR" to "ar", "FR" to "fr", "ES" to "es").forEach { (label, code) ->
                            val isSelected = (code == "off" && effectiveSubtitleLang.isBlank()) ||
                                effectiveSubtitleLang.equals(code, ignoreCase = true)
                            Surface(
                                color = if (isSelected) KickoffTropicalTeal else DarkGraphite,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.8.dp, if (isSelected) KickoffTropicalTeal else Color.White.copy(alpha = 0.2f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onControlTvPlayback("SET_SUBTITLE_LANG", code, 0) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) DarkGraphite else Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Inline rollback action inside expanded sheet if TV reported a playback error
                    if (tvStateSnapshot.lastErrorCode != SyncPlaybackErrorCode.NONE && tvStateSnapshot.hasRollbackStream) {
                        Button(
                            onClick = onRollbackPreviousOnTv,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberGold,
                                contentColor = DarkGraphite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_sync_sheet_resume_previous_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Undo,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Resume Previous: ${tvStateSnapshot.rollbackStreamName.ifBlank { "Last Stream" }}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }

            // Action Group 2: Explicit "Send Current Page to TV" (ADR-003)
            Card(
                colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_sync_send_page_section")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Send Current Page to TV",
                        color = PaleGold,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Phone browsing never interrupts your TV automatically. Tap below only when you want the TV menu to jump to your current phone page ($currentPhoneScreenName).",
                        color = Champagne,
                        fontSize = 11.5.sp
                    )
                    if (effectiveIsPlaying || effectiveNowPlayingTitle.isNotBlank()) {
                        Surface(
                            color = AmberGold.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, AmberGold.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Note: TV is currently playing fullscreen video. Active playback remains uninterrupted while fullscreen video is running.",
                                color = PaleGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Button(
                        onClick = onSendCurrentPageToTv,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KickoffTropicalTeal,
                            contentColor = DarkGraphite
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_sync_send_page_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Send Current Page to TV ($currentPhoneScreenName)",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            if (!statusErrorMessage.isNullOrBlank()) {
                Text(
                    text = statusErrorMessage,
                    color = LiveRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Disconnect & Forget TV (Revokes local trust token; TV playback continues uninterrupted)
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1014)),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, LiveRed.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Revoking this phone clears its local pairing trust token. TV playback continues uninterrupted.",
                        color = Color(0xFFFFD0D0),
                        fontSize = 11.5.sp
                    )
                    Button(
                        onClick = onDisconnectAndForgetTv,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LiveRed.copy(alpha = 0.25f),
                            contentColor = Color(0xFFFFB4B4)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LiveRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_sync_disconnect_forget_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Disconnect & Forget TV",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else if (activeEdition == SetPlayEdition.PHONE) {
            // =====================================================================
            // PHONE EDITION (UNPAIRED): LAN DISCOVERY, QR SCANNER & CROCKFORD CODE
            // =====================================================================
            if (hasSavedTvHost && !syncState.isSyncActive) {
                Surface(
                    color = AmberGold.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, AmberGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .tvFocusableControl(
                            accentColor = AmberGold,
                            shape = RoundedCornerShape(14.dp),
                            onClick = onReconnectLastTv
                        )
                        .testTag("tv_sync_reconnect_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "1-Tap Reconnect to $savedTvHostName",
                                color = AmberGold,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Resume Sync Mode on ${savedTvHostSummary?.first ?: ""}:${savedTvHostSummary?.second ?: 8765}",
                                color = Champagne,
                                fontSize = 11.5.sp
                            )
                        }
                        Surface(
                            color = AmberGold,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "Rejoin",
                                color = DarkGraphite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Prominent Camera QR Scanner Button & Live Camera2 Viewfinder Card
            if (!showCameraScanner) {
                Surface(
                    color = MetalCharcoal,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, AmberGold.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onToggleCameraScanner() }
                        .testTag("tv_sync_scan_qr_camera_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AmberGold)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = "Scan TV QR Code",
                                    tint = DarkGraphite,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Scan TV QR Code with Camera",
                                    color = PaleGold,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Point your camera at the QR code shown on SetPlay TV",
                                    color = Champagne,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showCameraScanner) {
                PhoneCameraQrScannerCard(
                    onQrDecoded = { decodedIp, decodedPort, decodedPin ->
                        val normalized = SyncCryptoEngine.normalizeCrockfordCode(decodedPin)
                        onIpInputChange("$decodedIp:$decodedPort")
                        onPinInputChange(SyncCryptoEngine.formatCrockfordCode(normalized))
                        onToggleCameraScanner()
                        onConnectToTv(decodedIp, decodedPort, normalized)
                    },
                    onClose = onToggleCameraScanner
                )
            }

            // Auto-Discovered Wi-Fi TVs on LAN (NsdManager)
            if (!showCameraScanner && syncState.discoveredTvHosts.isNotEmpty()) {
                Text(
                    text = "Auto-Discovered TVs on Your Wi-Fi",
                    color = PaleGold,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                syncState.discoveredTvHosts.forEach { host: DiscoveredTvHost ->
                    val normalizedPin = SyncCryptoEngine.normalizeCrockfordCode(pinInput)
                    Surface(
                        color = MetalCharcoal,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .tvFocusableControl(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    onIpInputChange("${host.hostIp}:${host.port}")
                                    if (normalizedPin.length == 6) {
                                        onConnectToTv(host.hostIp, host.port, normalizedPin)
                                    }
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = host.serviceName,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${host.hostIp}:${host.port}",
                                        color = Champagne,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Text(
                                text = if (normalizedPin.length == 6) "Tap to Pair Now" else "Tap to Select TV",
                                color = AmberGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Manual IP + 6-Character Pairing Code (XXX-XXX) — collapsed while Camera QR Scanner is open
            if (!showCameraScanner) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Manual Pairing (IP & 6-Character Code)",
                            color = PaleGold,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )

                        SetPlayOutlinedTextField(
                            value = ipInput,
                            onValueChange = { raw ->
                                val parsedAny = parseAnyPairingUri(raw)
                                if (parsedAny != null) {
                                    onIpInputChange("${parsedAny.ip}:${parsedAny.port}")
                                    onPinInputChange(SyncCryptoEngine.formatCrockfordCode(parsedAny.codeOrPin))
                                } else {
                                    onIpInputChange(raw)
                                }
                            },
                            label = "TV Wi-Fi IP Address",
                            placeholder = "192.168.1.50",
                            singleLine = true,
                            modifier = Modifier.testTag("tv_sync_ip_input")
                        )

                        SetPlayOutlinedTextField(
                            value = pinInput,
                            onValueChange = { raw ->
                                val normalized = SyncCryptoEngine.normalizeCrockfordCode(raw)
                                    .filter { it in SyncCryptoEngine.CROCKFORD_ALPHABET }
                                    .take(6)
                                val formatted = if (normalized.length > 3) {
                                    SyncCryptoEngine.formatCrockfordCode(normalized)
                                } else {
                                    normalized
                                }
                                onPinInputChange(formatted)
                            },
                            label = "6-Character Pairing Code",
                            placeholder = "XXX-XXX",
                            singleLine = true,
                            modifier = Modifier.testTag("tv_sync_pin_input")
                        )

                        if (!statusErrorMessage.isNullOrBlank()) {
                            Text(
                                text = statusErrorMessage,
                                color = LiveRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                val parsedAny = parseAnyPairingUri(ipInput)
                                if (parsedAny != null) {
                                    onConnectToTv(parsedAny.ip, parsedAny.port, parsedAny.codeOrPin)
                                } else {
                                    val rawHost = ipInput.trim()
                                    val hostPart = rawHost.substringBefore(":")
                                    val portPart = rawHost.substringAfter(":", "").toIntOrNull()
                                        ?: savedTvHostSummary?.second
                                        ?: TvSyncManager.DEFAULT_PORT
                                    val cleanCode = SyncCryptoEngine.normalizeCrockfordCode(pinInput)
                                    onConnectToTv(hostPart, portPart, cleanCode)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberGold,
                                contentColor = DarkGraphite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_sync_connect_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Pair Phone & Sync Vault to TV",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            }
        } else {
            // =====================================================================
            // TV EDITION ONLY (`SetPlayEdition.TV`): AUTHORITATIVE PAIRING CODE,
            // QR CODE, ROTATE PIN & D-PAD FOCUSABLE PAIRED PHONES LIST
            // =====================================================================
            val currentV2Session = activePairingSession
            val isV2SessionActive = (isV2WebSocketActive || syncState.v2WsPort > 0) && currentV2Session != null
            var remainingSeconds by remember(isV2SessionActive, currentV2Session?.expiresAtMs) {
                mutableLongStateOf(
                    if (isV2SessionActive && currentV2Session != null) {
                        ((currentV2Session.expiresAtMs - System.currentTimeMillis()) / 1000L).coerceIn(0L, 90L)
                    } else {
                        0L
                    }
                )
            }

            LaunchedEffect(isV2SessionActive, currentV2Session?.expiresAtMs) {
                if (isV2SessionActive && currentV2Session != null) {
                    while (isActive) {
                        val rem = ((currentV2Session.expiresAtMs - System.currentTimeMillis()) / 1000L)
                            .coerceAtLeast(0L)
                        remainingSeconds = rem
                        if (rem <= 0L) {
                            onRotatePairingSession()
                            break
                        }
                        delay(1000L)
                    }
                }
            }

            if (pendingIncomingAccountImport != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = KickoffOceanElevated),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.3.dp, AmberGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_incoming_account_import_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = "Confirm Account Import",
                                tint = AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Accept account from paired phone?",
                                color = PaleGold,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = "${pendingIncomingAccountImport.playlistName.ifBlank { "Xtream Account" }} • ${pendingIncomingAccountImport.serverUrl}",
                            color = Champagne,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = KickoffTropicalTeal.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, KickoffTropicalTeal),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusablePill(
                                        accentColor = KickoffTropicalTeal,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = onConfirmIncomingAccountImport
                                    )
                                    .testTag("tv_confirm_account_import_btn")
                            ) {
                                Text(
                                    text = "Approve",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = onDismissIncomingAccountImport
                                    )
                                    .testTag("tv_dismiss_account_import_btn")
                            ) {
                                Text(
                                    text = "Dismiss",
                                    color = Champagne,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            val rawAuthoritativePin = syncState.pairingPin.trim()
            val formattedHttpPin = if (rawAuthoritativePin.length == 6) {
                "${rawAuthoritativePin.substring(0, 3)}-${rawAuthoritativePin.substring(3)}"
            } else {
                rawAuthoritativePin.ifBlank { "------" }
            }
            val displayFormattedCode = if (isV2SessionActive && currentV2Session != null) {
                currentV2Session.formattedCode
            } else {
                formattedHttpPin
            }
            val qrPinOverride = if (isV2SessionActive && currentV2Session != null) {
                currentV2Session.code
            } else {
                rawAuthoritativePin
            }
            val displayFingerprint = if (isV2SessionActive && currentV2Session != null) {
                currentV2Session.fingerprint
            } else {
                ""
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.2.dp, AmberGold.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = null,
                            tint = AmberGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = if (isV2SessionActive) {
                                "Scan QR or Enter Rotating Pairing Code"
                            } else {
                                "Scan QR or Enter 6-Character Pairing Code"
                            },
                            color = PaleGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Reversible 21x21 Scannable QR Matrix Canvas
                    TvQrCodeCanvas(
                        payload = qrPayload,
                        ipOverride = syncState.localIpAddress,
                        portOverride = syncState.serverPort,
                        pinOverride = qrPinOverride,
                        modifier = Modifier
                            .size(184.dp)
                            .testTag("tv_sync_qr_canvas")
                    )

                    // Authoritative Pairing PIN (or Sync v2 Rotating Code when v2 WebSocket is active)
                    Surface(
                        color = DarkGraphite,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmberGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isV2SessionActive) "EPHEMERAL PAIRING CODE" else "TV PAIRING PIN",
                                    color = Champagne,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp
                                )
                                if (isV2SessionActive) {
                                    Surface(
                                        color = KickoffTropicalTeal.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(0.8.dp, KickoffTropicalTeal),
                                        modifier = Modifier.testTag("tv_sync_countdown_label")
                                    ) {
                                        Text(
                                            text = "Rotates in ${remainingSeconds}s",
                                            color = KickoffTropicalTeal,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TabularNumeralTextStyle,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = displayFormattedCode,
                                color = AmberGold,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 2.sp,
                                style = TabularNumeralTextStyle,
                                modifier = Modifier.testTag("tv_sync_crockford_code")
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isV2SessionActive && displayFingerprint.isNotEmpty()) {
                                    Surface(
                                        color = KickoffOceanElevated,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(0.9.dp, PaleGold.copy(alpha = 0.6f)),
                                        modifier = Modifier.testTag("tv_sync_fingerprint_badge")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Security,
                                                contentDescription = "Visual Key Fingerprint",
                                                tint = ArenaFloodlightLime,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Fingerprint: $displayFingerprint",
                                                color = PaleGold,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                style = TabularNumeralTextStyle
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    color = Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .tvFocusablePill(
                                            accentColor = AmberGold,
                                            shape = RoundedCornerShape(8.dp),
                                            onClick = if (isV2SessionActive) onRotatePairingSession else onRotatePin
                                        )
                                        .testTag("tv_sync_rotate_code_btn")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = if (isV2SessionActive) "Rotate Code" else "Rotate PIN",
                                            tint = Champagne,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (isV2SessionActive) "New Code" else "Rotate PIN",
                                            color = Champagne,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "TV Home Wi-Fi IP: ${syncState.localIpAddress}:${syncState.serverPort}",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TabularNumeralTextStyle
                            )
                        }
                    }

                    Text(
                        text = if (isV2SessionActive) {
                            "Open SetPlay on your phone → Tap the TV Sync icon → Scan this QR code or enter the XXX-XXX code above."
                        } else {
                            "Open SetPlay on your phone → Tap the TV Sync icon → Scan this QR code or enter the 6-digit PIN above."
                        },
                        color = Champagne,
                        fontSize = 11.5.sp
                    )
                }
            }

            // D-Pad Focusable "Paired Phones" Management List (up to 5 devices with per-device Revoke)
            Card(
                colors = CardDefaults.cardColors(containerColor = MetalCharcoal),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, KickoffTropicalTeal.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_sync_paired_phones_section")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                                imageVector = Icons.Default.Devices,
                                contentDescription = null,
                                tint = KickoffTropicalTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Paired Phones (${pairedDevices.size.coerceAtMost(5)}/5)",
                                color = PaleGold,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    val displayedDevices = pairedDevices.take(SyncPairingController.MAX_PAIRED_DEVICES)
                    if (displayedDevices.isEmpty()) {
                        Text(
                            text = "No paired phones yet. Pair a phone using the rotating QR or XXX-XXX code above.",
                            color = Champagne,
                            fontSize = 11.5.sp
                        )
                    } else {
                        displayedDevices.forEach { device ->
                            Surface(
                                color = DarkGraphite,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Smartphone,
                                            contentDescription = null,
                                            tint = ArenaFloodlightLime,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = device.deviceName.ifBlank { "SetPlay Phone" },
                                                color = Color.White,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Trusted • ID ${device.deviceId.take(10)}",
                                                color = Champagne,
                                                fontSize = 10.5.sp
                                            )
                                        }
                                    }

                                    Surface(
                                        color = LiveRed.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, LiveRed),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .tvFocusablePill(
                                                accentColor = LiveRed,
                                                shape = RoundedCornerShape(50),
                                                onClick = { onRevokePairedDevice(device.deviceId) }
                                            )
                                            .testTag("tv_sync_revoke_device_${device.deviceId}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Revoke ${device.deviceName}",
                                                tint = Color(0xFFFFB4B4),
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Revoke",
                                                color = Color(0xFFFFB4B4),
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
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SheetTransportIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        color = containerColor,
        shape = CircleShape,
        border = BorderStroke(0.9.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { onClick() }
            .testTag(testTagName)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Inline Live Camera2 QR Code Scanner (`testTag("tv_sync_camera_scanner_card")`) for `SetPlayEdition.PHONE`:
 * - Requests `android.permission.CAMERA` at runtime.
 * - Uses Android's built-in `android.hardware.camera2` API (`CameraManager` + `TextureView`) with zero external Maven dependencies.
 * - Samples frames every `350ms` on `Dispatchers.Default` and decodes via `SetPlayQrCodec.decodeFromBitmap(...)`.
 */
@SuppressLint("MissingPermission")
@Composable
fun PhoneCameraQrScannerCard(
    onQrDecoded: (ip: String, port: Int, pin: String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraErrorText by remember { mutableStateOf<String?>(null) }
    var activeTextureView by remember { mutableStateOf<TextureView?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraErrorText = "Camera permission is required to scan the TV QR code."
        } else {
            cameraErrorText = null
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(hasCameraPermission, activeTextureView) {
        val textureView = activeTextureView ?: return@LaunchedEffect
        if (!hasCameraPermission) return@LaunchedEffect
        while (isActive) {
            delay(350L)
            if (textureView.isAvailable) {
                val frameBitmap = runCatching { textureView.getBitmap(320, 320) }.getOrNull()
                if (frameBitmap != null) {
                    val decoded = withContext(Dispatchers.Default) {
                        SetPlayQrCodec.decodeFromBitmap(frameBitmap)
                    }
                    frameBitmap.recycle()
                    if (decoded != null) {
                        onQrDecoded(decoded.first, decoded.second, decoded.third)
                        break
                    }
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DarkGraphite),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, AmberGold),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_sync_camera_scanner_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Point your camera at the QR code shown on SetPlay TV",
                        color = PaleGold,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "Cancel Scan",
                    color = AmberGold,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("tv_sync_cancel_scan_btn")
                )
            }

            if (hasCameraPermission && cameraErrorText == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .border(1.dp, AmberGold.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                ) {
                    DisposableCamera2Preview(
                        context = context,
                        onTextureViewReady = { activeTextureView = it },
                        onCameraError = { err -> cameraErrorText = err }
                    )

                    // Gold QR Target Reticle Overlay
                    Canvas(modifier = Modifier.size(156.dp)) {
                        drawRoundRect(
                            color = AmberGold,
                            style = Stroke(width = 3.dp.toPx()),
                            cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                        )
                    }
                }
                Text(
                    text = "Align the white TV QR square inside the gold frame — connects automatically",
                    color = Champagne,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    text = cameraErrorText ?: "Grant Camera permission to scan the SetPlay TV QR code.",
                    color = Color(0xFFFFB4B4),
                    fontSize = 12.sp
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = DarkGraphite
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Allow Camera Access",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun DisposableCamera2Preview(
    context: Context,
    onTextureViewReady: (TextureView) -> Unit,
    onCameraError: (String) -> Unit
) {
    var cameraDeviceRef by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSessionRef by remember { mutableStateOf<CameraCaptureSession?>(null) }
    val backgroundThread = remember {
        HandlerThread("SetPlayQrCameraThread").apply { start() }
    }
    val backgroundHandler = remember { Handler(backgroundThread.looper) }

    fun openRearCamera(textureView: TextureView) {
        runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return@runCatching
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()

            if (cameraId == null) {
                onCameraError("No camera found on this device. Use the 6-character pairing code below.")
                return@runCatching
            }

            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDeviceRef = camera
                        runCatching {
                            val surfaceTexture = textureView.surfaceTexture ?: return@runCatching
                            surfaceTexture.setDefaultBufferSize(640, 640)
                            val previewSurface = AndroidSurface(surfaceTexture)
                            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(previewSurface)
                                set(
                                    CaptureRequest.CONTROL_AF_MODE,
                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                )
                            }
                            @Suppress("DEPRECATION")
                            camera.createCaptureSession(
                                listOf(previewSurface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        captureSessionRef = session
                                        runCatching {
                                            session.setRepeatingRequest(
                                                requestBuilder.build(),
                                                null,
                                                backgroundHandler
                                            )
                                        }
                                    }

                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        onCameraError("Could not start camera preview. Use the 6-digit PIN below.")
                                    }
                                },
                                backgroundHandler
                            )
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        runCatching { camera.close() }
                        cameraDeviceRef = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        runCatching { camera.close() }
                        cameraDeviceRef = null
                        onCameraError("Camera unavailable ($error). Enter the 6-digit PIN below.")
                    }
                },
                backgroundHandler
            )
        }.onFailure {
            onCameraError("Camera preview error: ${it.message ?: "Use 6-digit PIN below"}")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { captureSessionRef?.close() }
            runCatching { cameraDeviceRef?.close() }
            runCatching { backgroundThread.quitSafely() }
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        onTextureViewReady(this@apply)
                        openRearCamera(this@apply)
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) = Unit

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        runCatching { captureSessionRef?.close() }
                        runCatching { cameraDeviceRef?.close() }
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * Reversible 21x21 QR Matrix Codec (`SetPlayQrCodec`):
 * - Packs `(ip, port, pin)` into 76 bits:
 *   - 32 bits: 4 IPv4 octets (`o0, o1, o2, o3`)
 *   - 16 bits: TCP port (`1..65535`)
 *   - 20 bits: 6-digit pairing PIN (`0..999999`)
 *   -  8 bits: CRC-8 checksum (polynomial `0x07`, init `0xA5`)
 * - Repeats those 76 bits across the 232 non-finder/non-timing data modules of the 21x21 grid
 *   (Triple-Modular Redundancy so partial glare or single-cell camera errors decode cleanly).
 */
object SetPlayQrCodec {
    const val GRID_SIZE = 21
    const val PAYLOAD_BIT_COUNT = 76
    private const val DATA_BIT_COUNT = 68

    fun isFinderModule(r: Int, c: Int, topR: Int, leftC: Int): Boolean? {
        val dr = r - topR
        val dc = c - leftC
        if (dr !in 0..6 || dc !in 0..6) return null
        val isOuterRing = dr == 0 || dr == 6 || dc == 0 || dc == 6
        val isInnerCore = dr in 2..4 && dc in 2..4
        return isOuterRing || isInnerCore
    }

    fun isSeparatorModule(r: Int, c: Int): Boolean {
        return (r == 7 && (c <= 7 || c >= GRID_SIZE - 8)) ||
            (r == GRID_SIZE - 8 && c <= 7) ||
            (c == 7 && (r <= 7 || r >= GRID_SIZE - 8)) ||
            (c == GRID_SIZE - 8 && r <= 7)
    }

    fun isReservedModule(r: Int, c: Int): Boolean {
        if (isFinderModule(r, c, 0, 0) != null) return true
        if (isFinderModule(r, c, 0, GRID_SIZE - 7) != null) return true
        if (isFinderModule(r, c, GRID_SIZE - 7, 0) != null) return true
        if (isSeparatorModule(r, c)) return true
        if (r == 6 || c == 6) return true
        return false
    }

    private fun computeCrc8(bits: BooleanArray, count: Int): Int {
        var crc = 0xA5
        for (i in 0 until count) {
            val bit = if (bits[i]) 1 else 0
            val msb = (crc ushr 7) and 1
            crc = (crc shl 1) and 0xFF
            if ((msb xor bit) != 0) {
                crc = crc xor 0x07
            }
        }
        return crc and 0xFF
    }

    private fun writeIntBits(target: BooleanArray, startBit: Int, bitLength: Int, value: Int) {
        for (i in 0 until bitLength) {
            val shift = bitLength - 1 - i
            target[startBit + i] = ((value ushr shift) and 1) == 1
        }
    }

    private fun readIntBits(source: BooleanArray, startBit: Int, bitLength: Int): Int {
        var acc = 0
        for (i in 0 until bitLength) {
            acc = (acc shl 1) or (if (source[startBit + i]) 1 else 0)
        }
        return acc
    }

    fun encodePayloadToBits(ip: String, port: Int, pin: String): BooleanArray {
        val parts = ip.trim().split(".")
        val octets = if (parts.size == 4) {
            parts.map { (it.toIntOrNull() ?: 0).coerceIn(0, 255) }
        } else {
            listOf(127, 0, 0, 1)
        }
        val safePort = port.coerceIn(1, 65535)
        val safePin = (pin.trim().toIntOrNull() ?: 0).coerceIn(0, 999999)

        val bits = BooleanArray(PAYLOAD_BIT_COUNT)
        writeIntBits(bits, 0, 8, octets[0])
        writeIntBits(bits, 8, 8, octets[1])
        writeIntBits(bits, 16, 8, octets[2])
        writeIntBits(bits, 24, 8, octets[3])
        writeIntBits(bits, 32, 16, safePort)
        writeIntBits(bits, 48, 20, safePin)

        val crc = computeCrc8(bits, DATA_BIT_COUNT)
        writeIntBits(bits, DATA_BIT_COUNT, 8, crc)
        return bits
    }

    fun encodeToMatrix(ip: String, port: Int, pin: String): Array<BooleanArray> {
        val payloadBits = encodePayloadToBits(ip, port, pin)
        val matrix = Array(GRID_SIZE) { BooleanArray(GRID_SIZE) }
        var bitIndex = 0
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                val finderTL = isFinderModule(r, c, 0, 0)
                val finderTR = isFinderModule(r, c, 0, GRID_SIZE - 7)
                val finderBL = isFinderModule(r, c, GRID_SIZE - 7, 0)
                matrix[r][c] = when {
                    finderTL != null -> finderTL
                    finderTR != null -> finderTR
                    finderBL != null -> finderBL
                    isSeparatorModule(r, c) -> false
                    r == 6 -> c % 2 == 0
                    c == 6 -> r % 2 == 0
                    else -> {
                        val b = payloadBits[bitIndex % PAYLOAD_BIT_COUNT]
                        bitIndex++
                        b
                    }
                }
            }
        }
        return matrix
    }

    private fun verifyFinderCorner(grid: Array<BooleanArray>, topR: Int, leftC: Int): Boolean {
        var matches = 0
        for (dr in 0..6) {
            for (dc in 0..6) {
                val expected = isFinderModule(topR + dr, leftC + dc, topR, leftC) ?: false
                if (grid[topR + dr][leftC + dc] == expected) {
                    matches++
                }
            }
        }
        // Require at least 38/49 matching modules so minor optical blur still passes while rejecting noise
        return matches >= 38
    }

    fun decodeFromMatrix(grid21x21: Array<BooleanArray>): Triple<String, Int, String>? {
        if (grid21x21.size != GRID_SIZE || grid21x21.any { it.size != GRID_SIZE }) return null
        if (!verifyFinderCorner(grid21x21, 0, 0)) return null
        if (!verifyFinderCorner(grid21x21, 0, GRID_SIZE - 7)) return null
        if (!verifyFinderCorner(grid21x21, GRID_SIZE - 7, 0)) return null

        val trueVotes = IntArray(PAYLOAD_BIT_COUNT)
        val totalVotes = IntArray(PAYLOAD_BIT_COUNT)
        var bitIndex = 0

        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                if (isReservedModule(r, c)) continue
                val slot = bitIndex % PAYLOAD_BIT_COUNT
                totalVotes[slot]++
                if (grid21x21[r][c]) {
                    trueVotes[slot]++
                }
                bitIndex++
            }
        }

        val recovered = BooleanArray(PAYLOAD_BIT_COUNT) { idx ->
            trueVotes[idx] * 2 >= totalVotes[idx]
        }

        val expectedCrc = computeCrc8(recovered, DATA_BIT_COUNT)
        val actualCrc = readIntBits(recovered, DATA_BIT_COUNT, 8)
        if (expectedCrc != actualCrc) return null

        val o0 = readIntBits(recovered, 0, 8)
        val o1 = readIntBits(recovered, 8, 8)
        val o2 = readIntBits(recovered, 16, 8)
        val o3 = readIntBits(recovered, 24, 8)
        val port = readIntBits(recovered, 32, 16)
        val pinInt = readIntBits(recovered, 48, 20)

        if (port !in 1..65535 || pinInt !in 0..999999) return null
        val ip = "$o0.$o1.$o2.$o3"
        val pinFormatted = String.format(Locale.US, "%06d", pinInt)
        return Triple(ip, port, pinFormatted)
    }

    private fun rotateMatrix90(src: Array<BooleanArray>): Array<BooleanArray> {
        val dst = Array(GRID_SIZE) { BooleanArray(GRID_SIZE) }
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                dst[c][GRID_SIZE - 1 - r] = src[r][c]
            }
        }
        return dst
    }

    fun renderToBitmap(
        ip: String,
        port: Int,
        pin: String,
        sizePx: Int = 252,
        quietZoneCells: Int = 2
    ): Bitmap {
        val matrix = encodeToMatrix(ip, port, pin)
        val totalCells = GRID_SIZE + quietZoneCells * 2
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sizePx * sizePx) { 0xFFFFFFFF.toInt() }
        for (y in 0 until sizePx) {
            val cellR = (y * totalCells) / sizePx - quietZoneCells
            for (x in 0 until sizePx) {
                val cellC = (x * totalCells) / sizePx - quietZoneCells
                if (cellR in 0 until GRID_SIZE && cellC in 0 until GRID_SIZE && matrix[cellR][cellC]) {
                    pixels[y * sizePx + x] = 0xFF061018.toInt()
                }
            }
        }
        bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        return bmp
    }

    fun decodeFromBitmap(bitmap: Bitmap): Triple<String, Int, String>? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < GRID_SIZE || h < GRID_SIZE) return null

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        fun luminanceAt(x: Int, y: Int): Int {
            val px = pixels[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            return (r * 77 + g * 150 + b * 29) ushr 8
        }

        var minLum = 255
        var maxLum = 0
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                val lum = luminanceAt(x, y)
                if (lum < minLum) minLum = lum
                if (lum > maxLum) maxLum = lum
            }
        }
        val threshold = ((minLum + maxLum) / 2).coerceIn(32, 220)

        fun sampleBoxToGrid(left: Float, top: Float, boxW: Float, boxH: Float): Array<BooleanArray> {
            val cellW = boxW / GRID_SIZE.toFloat()
            val cellH = boxH / GRID_SIZE.toFloat()
            return Array(GRID_SIZE) { r ->
                BooleanArray(GRID_SIZE) { c ->
                    val cx = (left + (c + 0.5f) * cellW).toInt().coerceIn(0, w - 1)
                    val cy = (top + (r + 0.5f) * cellH).toInt().coerceIn(0, h - 1)
                    luminanceAt(cx, cy) < threshold
                }
            }
        }

        fun tryDecodeWithRotations(baseGrid: Array<BooleanArray>): Triple<String, Int, String>? {
            var current = baseGrid
            repeat(4) {
                decodeFromMatrix(current)?.let { return it }
                current = rotateMatrix90(current)
            }
            return null
        }

        // Candidate 1: Tight bounding box of dark QR modules inside the bitmap
        var minDarkX = w
        var maxDarkX = -1
        var minDarkY = h
        var maxDarkY = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (luminanceAt(x, y) < threshold) {
                    if (x < minDarkX) minDarkX = x
                    if (x > maxDarkX) maxDarkX = x
                    if (y < minDarkY) minDarkY = y
                    if (y > maxDarkY) maxDarkY = y
                }
            }
        }
        if (maxDarkX > minDarkX && maxDarkY > minDarkY) {
            val boxW = (maxDarkX - minDarkX + 1).toFloat()
            val boxH = (maxDarkY - minDarkY + 1).toFloat()
            if (boxW >= GRID_SIZE && boxH >= GRID_SIZE) {
                val gridTight = sampleBoxToGrid(minDarkX.toFloat(), minDarkY.toFloat(), boxW, boxH)
                tryDecodeWithRotations(gridTight)?.let { return it }
            }
        }

        // Candidate 2: Full bitmap evenly divided into 21x21 modules
        val gridFull = sampleBoxToGrid(0f, 0f, w.toFloat(), h.toFloat())
        tryDecodeWithRotations(gridFull)?.let { return it }

        // Candidate 3: Standard quiet-zone inset ratios
        for (insetRatio in listOf(0.068f, 0.08f, 0.12f, 0.16f)) {
            val insetX = w * insetRatio
            val insetY = h * insetRatio
            val gridInset = sampleBoxToGrid(insetX, insetY, w - insetX * 2f, h - insetY * 2f)
            tryDecodeWithRotations(gridInset)?.let { return it }
        }

        return null
    }
}

/**
 * Dependency-free reversible 21x21 QR matrix canvas powered by `SetPlayQrCodec`.
 */
@Composable
fun TvQrCodeCanvas(
    payload: String,
    ipOverride: String = "",
    portOverride: Int = TvSyncManager.DEFAULT_PORT,
    pinOverride: String = "",
    modifier: Modifier = Modifier
) {
    val matrix = remember(payload, ipOverride, portOverride, pinOverride) {
        val parsed = parseAnyPairingUri(payload)
        val ip = ipOverride.ifBlank { parsed?.ip ?: "127.0.0.1" }
        val port = if (portOverride > 0) portOverride else (parsed?.port ?: TvSyncManager.DEFAULT_PORT)
        val pin = pinOverride.ifBlank { parsed?.codeOrPin ?: "000000" }
        SetPlayQrCodec.encodeToMatrix(ip, port, pin)
    }

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(3.dp, AmberGold),
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier.padding(12.dp)
        ) {
            val gridSize = SetPlayQrCodec.GRID_SIZE
            val cellSize = size.minDimension / gridSize

            for (r in 0 until gridSize) {
                for (c in 0 until gridSize) {
                    if (matrix[r][c]) {
                        drawRoundRect(
                            color = Color(0xFF061018),
                            topLeft = Offset(c * cellSize, r * cellSize),
                            size = Size(cellSize * 0.92f, cellSize * 0.92f),
                            cornerRadius = CornerRadius(cellSize * 0.18f, cellSize * 0.18f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact dark-glass Sync v3 diagnostics card surfaced on both Phone and Android TV,
 * displaying negotiated protocol status, pending local delta count, active synced-domain pills,
 * last-synced relative timestamp, and a 1-tap D-Pad focusable "Sync Now" action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncV3DiagnosticsCard(
    diagnostics: SyncDiagnosticsState,
    onSyncNow: () -> Unit,
    isReconnecting: Boolean = false
) {
    val statusColor = when {
        isReconnecting -> AmberGold
        diagnostics.isConnected && diagnostics.protocolVersion >= 3 -> ArenaFloodlightLime
        diagnostics.isConnected -> KickoffTropicalTeal
        else -> Champagne.copy(alpha = 0.65f)
    }
    val statusTitle = when {
        isReconnecting -> "Reconnecting…"
        diagnostics.isConnected && diagnostics.protocolVersion >= 3 -> "Encrypted Sync v3"
        diagnostics.isConnected && diagnostics.protocolVersion == 2 -> "Encrypted Sync v2"
        diagnostics.isConnected -> "Connected"
        diagnostics.pendingLocalChangesCount > 0 -> "Offline · ${diagnostics.pendingLocalChangesCount} queued"
        else -> "Offline"
    }
    val lastSyncedLabel = formatLastSyncedRelativeLabel(diagnostics.lastSyncedAtMs)
    val syncNowEnabled = diagnostics.isConnected && !diagnostics.isSyncingNow

    Card(
        colors = CardDefaults.cardColors(containerColor = KickoffOceanElevated.copy(alpha = 0.92f)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (diagnostics.isConnected) {
                KickoffTropicalTeal.copy(alpha = 0.55f)
            } else {
                Color.White.copy(alpha = 0.14f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sync_v3_diagnostics_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusTitle,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (diagnostics.pendingLocalChangesCount > 0) {
                        Surface(
                            color = AmberGold.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, AmberGold.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = "${diagnostics.pendingLocalChangesCount} pending",
                                color = PaleGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                style = TabularNumeralTextStyle,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = lastSyncedLabel,
                    color = Champagne,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    style = TabularNumeralTextStyle,
                    maxLines = 1
                )
            }

            if (diagnostics.syncedDomainLabels.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    diagnostics.syncedDomainLabels.forEach { domainLabel ->
                        Surface(
                            color = DarkGraphite.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, KickoffTropicalTeal.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = domainLabel,
                                color = PaleGold,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (syncNowEnabled) {
                        KickoffTropicalTeal.copy(alpha = 0.22f)
                    } else {
                        Color.White.copy(alpha = 0.06f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (syncNowEnabled) {
                            KickoffTropicalTeal
                        } else {
                            Color.White.copy(alpha = 0.16f)
                        }
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (syncNowEnabled) {
                                Modifier.tvFocusableAction(
                                    accentColor = KickoffTropicalTeal,
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = onSyncNow
                                )
                            } else {
                                Modifier.clickable(enabled = false, onClick = {})
                            }
                        )
                        .testTag("sync_now_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = if (diagnostics.isSyncingNow) "Syncing" else "Sync Now",
                            tint = if (syncNowEnabled) ArenaFloodlightLime else Champagne.copy(alpha = 0.5f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (diagnostics.isSyncingNow) "Syncing…" else "Sync Now",
                            color = if (syncNowEnabled) Color.White else Champagne.copy(alpha = 0.55f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

