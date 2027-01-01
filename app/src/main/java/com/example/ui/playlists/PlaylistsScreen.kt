package com.example.ui.playlists

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.repository.IptvRepository
import com.example.data.source.IptvCapabilities
import com.example.data.source.IptvSourcePolicy
import com.example.data.source.IptvSourceType
import com.example.data.sync.VaultBackupCrypto
import com.example.data.sync.VaultBackupManager
import com.example.data.sync.VaultBackupState
import com.example.data.sync.VaultRestoreMode
import com.example.ui.components.SetPlayOutlinedTextField
import com.example.ui.components.TvModalHost
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CatchupGreen
import com.example.ui.theme.CinemaDarkBackground
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.CinemaSurfaceElevated
import com.example.ui.theme.LiveRed
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import android.content.Context
import com.example.player.core.PlayerTrackManager
import com.example.ui.player.BufferProfile
import com.example.ui.viewmodel.ConnectionTestState
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatSourceBadgeLabel(sourceType: String): String =
    when (IptvSourceType.fromWireValue(sourceType)) {
        IptvSourceType.M3U_URL -> "M3U URL"
        IptvSourceType.M3U_LOCAL -> "LOCAL M3U"
        IptvSourceType.XTREAM -> "XTREAM"
    }

internal fun formatSavedSourceBadgeLabel(playlist: PlaylistEntity): String {
    return when {
        IptvSourcePolicy.isM3uPlaylist(playlist) -> "Saved"
        playlist.status.equals("Active", ignoreCase = true) -> "Ready"
        else -> playlist.status.ifBlank { "Saved" }
    }
}

internal fun formatValidationActionLabel(sourceType: IptvSourceType): String {
    return when (sourceType) {
        IptvSourceType.M3U_LOCAL -> "Validate File"
        IptvSourceType.XTREAM, IptvSourceType.M3U_URL -> "Test Connection"
    }
}

internal fun formatPlaylistCapabilitySummary(playlist: PlaylistEntity): String {
    val capabilities = IptvCapabilities.forPlaylist(playlist)
    val epgSuffix = if (capabilities.supportsXmltvEpg) " • EPG" else ""
    return when (IptvSourceType.fromWireValue(playlist.sourceType)) {
        IptvSourceType.M3U_LOCAL -> "Local M3U • Manual Refresh$epgSuffix"
        IptvSourceType.M3U_URL -> "M3U Playlist • Auto-refresh ${playlist.autoRefreshHours}h$epgSuffix"
        IptvSourceType.XTREAM -> "Xtream Codes"
    }
}

internal fun isValidM3uUrlInput(raw: String): Boolean {
    val trimmed = raw.trim()
    return (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)) &&
        trimmed.length > 10
}

private fun copySafUriToPrivateM3uFile(context: Context, uri: Uri): String? {
    return try {
        val destFile = File(context.filesDir, "m3u_imports/import_${System.currentTimeMillis()}.m3u")
        destFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return null
        destFile.absolutePath
    } catch (_: Exception) {
        null
    }
}

private fun resolveSafDisplayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val value = cursor.getString(idx)
                    if (!value.isNullOrBlank()) return value
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "playlist.m3u" } ?: "playlist.m3u"
}

fun filterOtherSavedPlaylists(
    playlists: List<PlaylistEntity>,
    activePlaylistId: Long?
): List<PlaylistEntity> = playlists.filterNot { it.id == activePlaylistId }

@Composable
fun PlaylistsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    onOpenPhoneSync: (() -> Unit)? = null,
    onPlayAccountInfoStream: ((StreamEntity) -> Unit)? = null,
    activeEdition: SetPlayEdition = EditionResolver.resolveEdition(LocalContext.current)
) {
    val context = LocalContext.current
    val isTvEdition = activeEdition == SetPlayEdition.TV
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val activePlaylist by viewModel.activePlaylist.collectAsStateWithLifecycle()
    val activeAccountInfoStream by viewModel.activeAccountInfoStream.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()
    val connectionTestState by viewModel.connectionTestState.collectAsStateWithLifecycle()
    val vaultBackupState by viewModel.vaultBackupState.collectAsStateWithLifecycle()
    val preferredVodLanguage by IptvRepository.preferredVodLanguageFlow.collectAsStateWithLifecycle()

    val playerPrefs = remember(context) {
        context.getSharedPreferences(PlayerTrackManager.PREFS_NAME, Context.MODE_PRIVATE)
    }
    var selectedBufferProfile by remember {
        mutableStateOf(PlayerTrackManager.readBufferProfile(playerPrefs))
    }
    var backgroundLiveAudioEnabled by remember {
        mutableStateOf(PlayerTrackManager.isBackgroundLiveAudioEnabled(playerPrefs))
    }

    var showTvSyncGuideHint by remember { mutableStateOf(false) }
    var showTvLanguageDrawer by remember { mutableStateOf(false) }
    var showTvBufferDrawer by remember { mutableStateOf(false) }
    val vodLanguageDrawerTriggerFocusRequester = remember { FocusRequester() }
    val playbackBufferDrawerTriggerFocusRequester = remember { FocusRequester() }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var deletingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }

    var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showExportPassphraseDialog by remember { mutableStateOf(false) }
    var vaultBackupPickerError by remember { mutableStateOf<String?>(null) }

    val exportVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val passphrase = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri != null && !passphrase.isNullOrEmpty()) {
            vaultBackupPickerError = null
            viewModel.exportEncryptedVaultToUri(uri, passphrase)
        }
    }

    val importVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vaultBackupPickerError = null
            pendingImportUri = uri
        }
    }

    val launchSafeImportPicker: () -> Unit = {
        vaultBackupPickerError = null
        viewModel.resetVaultBackupState()
        runCatching {
            importVaultLauncher.launch(arrayOf("*/*"))
        }.onFailure { err ->
            vaultBackupPickerError = if (err is ActivityNotFoundException) {
                "No file picker available on this TV. Use Phone ↔ TV Sync v3 to transfer your vault."
            } else {
                err.message?.takeIf { it.isNotBlank() }
                    ?: "No file picker available on this TV. Use Phone ↔ TV Sync v3 to transfer your vault."
            }
        }
    }

    val launchSafeExportPicker: (String) -> Unit = { passphrase ->
        vaultBackupPickerError = null
        viewModel.resetVaultBackupState()
        pendingExportPassphrase = passphrase
        runCatching {
            exportVaultLauncher.launch(VaultBackupManager.defaultBackupFileName())
        }.onFailure { err ->
            pendingExportPassphrase = null
            vaultBackupPickerError = if (err is ActivityNotFoundException) {
                "No file picker available on this TV. Use Phone ↔ TV Sync v3 to transfer your vault."
            } else {
                err.message?.takeIf { it.isNotBlank() }
                    ?: "No file picker available on this TV. Use Phone ↔ TV Sync v3 to transfer your vault."
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CinemaDarkBackground)
            .testTag("playlists_screen")
    ) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "IPTV Sources",
                    color = TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Manage servers, verify connections & switch active catalog",
                    color = TextSecondary,
                    fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.sp
                )
            }

            if (isTvEdition) {
                OutlinedButton(
                    onClick = {
                        viewModel.clearConnectionTestState()
                        showAddDialog = true
                    },
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("add_playlist_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Manual Add Source", color = TextPrimary, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        viewModel.clearConnectionTestState()
                        showAddDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("add_playlist_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Source", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Android TV Primary Onboarding Callout: Phone Sync via QR (avoids typing Xtream URLs with D-Pad)
        if (isTvEdition) {
            val ctaShape = RoundedCornerShape(16.dp)
            Surface(
                color = CinemaSurface,
                shape = ctaShape,
                border = BorderStroke(1.4.dp, NeonCyan.copy(alpha = 0.72f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(ctaShape)
                    .tvFocusableControl(
                        accentColor = NeonCyan,
                        shape = ctaShape,
                        focusedScale = 1.02f,
                        onClick = {
                            if (onOpenPhoneSync != null) {
                                onOpenPhoneSync()
                            } else {
                                showTvSyncGuideHint = !showTvSyncGuideHint
                            }
                        }
                    )
                    .testTag("tv_playlists_sync_cta")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    NeonCyan.copy(alpha = 0.16f),
                                    CinemaSurface,
                                    CinemaSurfaceElevated.copy(alpha = 0.85f)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeonCyan.copy(alpha = 0.18f))
                            .border(1.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = "SetPlay Phone Sync QR",
                            tint = NeonCyan,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add Source Easily via SetPlay Phone Sync (QR)",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (showTvSyncGuideHint) {
                                "Open Phone-to-TV Sync from the left navigation rail to display your QR code & pairing PIN, then scan from SetPlay on your phone."
                            } else {
                                "Pair your phone over Wi-Fi to transfer Xtream playlists and streams instantly without typing server URLs on a TV remote."
                            },
                            color = TextSecondary,
                            fontSize = TV_MIN_BODY_SP.sp
                        )
                    }

                    Surface(
                        color = NeonCyan,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Phone Sync",
                            color = Color.Black,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // Sync Progress Banner
        AnimatedVisibility(visible = syncProgress.isSyncing || syncProgress.error != null) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (syncProgress.error != null) LiveRed.copy(alpha = 0.18f) else CinemaSurfaceElevated
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("accounts_sync_banner")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (syncProgress.isSyncing) {
                            CircularProgressIndicator(
                                color = NeonCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LiveRed, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = syncProgress.phase.ifBlank { syncProgress.error ?: "Synchronizing..." },
                            color = if (syncProgress.error != null) LiveRed else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (syncProgress.isSyncing) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            color = NeonCyan,
                            trackColor = Color(0xFF26324A),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
        }

        if (playlists.isEmpty()) {
            // Empty State Onboarding with inline Add Xtream Account Form
            EmptyAccountOnboardingView(
                connectionTestState = connectionTestState,
                isTvEdition = isTvEdition,
                preferredVodLanguage = preferredVodLanguage,
                onSelectPreferredVodLanguage = { code ->
                    IptvRepository.setPreferredVodLanguage(context, code)
                },
                onOpenTvLanguageDrawer = { showTvLanguageDrawer = true },
                selectedBufferProfile = selectedBufferProfile,
                onSelectBufferProfile = { profile ->
                    PlayerTrackManager.saveBufferProfile(playerPrefs, profile)
                    selectedBufferProfile = profile
                },
                onOpenTvBufferDrawer = { showTvBufferDrawer = true },
                backgroundLiveAudioEnabled = backgroundLiveAudioEnabled,
                onToggleBackgroundLiveAudio = { enabled ->
                    PlayerTrackManager.setBackgroundLiveAudioEnabled(playerPrefs, enabled)
                    backgroundLiveAudioEnabled = enabled
                },
                onTestConnection = { url, user, pass ->
                    viewModel.testConnection(url, user, pass)
                },
                onAddAccount = { name, url, user, pass ->
                    viewModel.addCustomPlaylist(name, url, user, pass)
                },
                onTestM3uConnection = { url, customUserAgent, localFilePath ->
                    viewModel.testM3uConnection(url, customUserAgent, localFilePath)
                },
                onAddM3uAccount = { name, url, epgUrl, customUserAgent, localFilePath, autoRefreshHours ->
                    viewModel.addM3uPlaylist(
                        name = name,
                        playlistUrl = url,
                        epgUrl = epgUrl,
                        customUserAgent = customUserAgent,
                        localFilePath = localFilePath,
                        autoRefreshHours = autoRefreshHours
                    )
                },
                onClearConnectionTest = {
                    viewModel.clearConnectionTestState()
                },
                vaultBackupState = vaultBackupState,
                vaultBackupPickerError = vaultBackupPickerError,
                onStartExportVault = {
                    vaultBackupPickerError = null
                    viewModel.resetVaultBackupState()
                    showExportPassphraseDialog = true
                },
                onStartImportVault = launchSafeImportPicker,
                onDismissVaultBackupStatus = {
                    vaultBackupPickerError = null
                    viewModel.resetVaultBackupState()
                }
            )
        } else {
            val otherPlaylists = remember(playlists, activePlaylist?.id) {
                filterOtherSavedPlaylists(playlists, activePlaylist?.id)
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("playlists_list")
            ) {
                // 1. Active Account Hero Dashboard (displayed once; never duplicated below)
                activePlaylist?.let { active ->
                    item(key = "active_hero_${active.id}") {
                        ActiveAccountHeroDashboard(
                            playlist = active,
                            isSyncing = syncProgress.isSyncing,
                            connectionTestState = connectionTestState,
                            onSync = { viewModel.syncActiveAccount() },
                            onTestServer = {
                                if (IptvSourceType.fromWireValue(active.sourceType).isM3u) {
                                    viewModel.testM3uConnection(
                                        playlistUrl = active.serverUrl,
                                        customUserAgent = active.customUserAgent,
                                        localFilePath = active.localFilePath
                                    )
                                } else {
                                    viewModel.testConnection(
                                        serverUrl = active.serverUrl,
                                        username = active.username,
                                        password = active.password,
                                        playlistId = active.id
                                    )
                                }
                            },
                            onEdit = {
                                viewModel.clearConnectionTestState()
                                editingPlaylist = active
                            },
                            onDelete = { deletingPlaylist = active },
                            accountInfoStream = activeAccountInfoStream,
                            onPlayAccountInfoStream = onPlayAccountInfoStream
                        )
                    }
                }

                // 2. Other Saved Accounts Switcher Header & Cards (only when additional accounts exist)
                if (otherPlaylists.isNotEmpty()) {
                    item(key = "saved_accounts_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Other Saved Sources (${otherPlaylists.size})",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tap a source to switch active catalog",
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    items(otherPlaylists, key = { it.id }) { playlist ->
                        SavedAccountCard(
                            playlist = playlist,
                            isActive = false,
                            isSyncing = false,
                            onSwitchActive = { viewModel.switchPlaylist(playlist.id) },
                            onSync = { viewModel.syncSpecificPlaylist(playlist.id) },
                            onEdit = {
                                viewModel.clearConnectionTestState()
                                editingPlaylist = playlist
                            },
                            onDelete = { deletingPlaylist = playlist }
                        )
                    }
                }

                // 3.5 Preferred VOD Audio & Subtitle Language Selector (Phone + Android TV)
                item(key = "preferred_vod_language_card") {
                    PreferredVodLanguageCard(
                        selectedCode = preferredVodLanguage,
                        isTvEdition = isTvEdition,
                        onSelectLanguage = { code ->
                            IptvRepository.setPreferredVodLanguage(context, code)
                        },
                        onOpenTvDrawer = { showTvLanguageDrawer = true },
                        drawerTriggerFocusRequester = vodLanguageDrawerTriggerFocusRequester
                    )
                }

                // 3.6 Playback Settings (Live Buffer Profile + Phone-only Background Live Audio)
                item(key = "playback_settings_card") {
                    PlaybackSettingsCard(
                        selectedBufferProfile = selectedBufferProfile,
                        onSelectBufferProfile = { profile ->
                            PlayerTrackManager.saveBufferProfile(playerPrefs, profile)
                            selectedBufferProfile = profile
                        },
                        isTvEdition = isTvEdition,
                        onOpenTvBufferDrawer = { showTvBufferDrawer = true },
                        drawerTriggerFocusRequester = playbackBufferDrawerTriggerFocusRequester,
                        backgroundLiveAudioEnabled = backgroundLiveAudioEnabled,
                        onToggleBackgroundLiveAudio = { enabled ->
                            PlayerTrackManager.setBackgroundLiveAudioEnabled(playerPrefs, enabled)
                            backgroundLiveAudioEnabled = enabled
                        }
                    )
                }

                // 3.7 Encrypted Vault Backup & Restore (Phone + Android TV, zero-permission SAF)
                item(key = "vault_backup_card") {
                    VaultBackupCard(
                        state = vaultBackupState,
                        pickerError = vaultBackupPickerError,
                        isTvEdition = isTvEdition,
                        onExportClick = {
                            vaultBackupPickerError = null
                            viewModel.resetVaultBackupState()
                            showExportPassphraseDialog = true
                        },
                        onImportClick = launchSafeImportPicker,
                        onDismissStatus = {
                            vaultBackupPickerError = null
                            viewModel.resetVaultBackupState()
                        }
                    )
                }

                // 4. Non-Commercial TMDB API Attribution Footer (Phone + TV)
                item(key = "tmdb_attribution_footer") {
                    TmdbAttributionFooter(isTvEdition = isTvEdition)
                }
            }
        }
    }

    if (isTvEdition) {
        TvRightSideDrawer(
            visible = showTvLanguageDrawer,
            title = "Preferred VOD Language",
            subtitle = "Prioritize matching audio & subtitles in Movies and Series",
            restoreFocusRequester = vodLanguageDrawerTriggerFocusRequester,
            onDismiss = { showTvLanguageDrawer = false }
        ) {
            PreferredVodLanguageDrawerOptions(
                selectedCode = preferredVodLanguage,
                onSelectLanguage = { code ->
                    IptvRepository.setPreferredVodLanguage(context, code)
                    showTvLanguageDrawer = false
                }
            )
        }

        TvRightSideDrawer(
            visible = showTvBufferDrawer,
            title = "Live Buffer Profile",
            subtitle = "Balance channel switching latency vs 4K stream stability",
            restoreFocusRequester = playbackBufferDrawerTriggerFocusRequester,
            onDismiss = { showTvBufferDrawer = false }
        ) {
            PlaybackBufferProfileDrawerOptions(
                selectedProfile = selectedBufferProfile,
                onSelectProfile = { profile ->
                    PlayerTrackManager.saveBufferProfile(playerPrefs, profile)
                    selectedBufferProfile = profile
                    showTvBufferDrawer = false
                }
            )
        }
    }

    // Add Account / IPTV Source Modal Dialog
    if (showAddDialog) {
        AccountFormDialog(
            title = "Add IPTV Source",
            confirmButtonText = "Save & Sync",
            initialName = "",
            initialUrl = "",
            initialUser = "",
            initialPass = "",
            initialSourceType = IptvSourceType.XTREAM,
            initialEpgUrl = "",
            initialCustomUserAgent = "",
            initialLocalFilePath = "",
            initialAutoRefreshHours = 24,
            isTvEdition = isTvEdition,
            connectionTestState = connectionTestState,
            onClearConnectionTest = { viewModel.clearConnectionTestState() },
            onTestConnection = { url, user, pass ->
                viewModel.testConnection(url, user, pass)
            },
            onTestM3uConnection = { url, customUserAgent, localFilePath ->
                viewModel.testM3uConnection(url, customUserAgent, localFilePath)
            },
            onConfirm = { name, url, user, pass ->
                viewModel.addCustomPlaylist(name, url, user, pass)
                showAddDialog = false
            },
            onConfirmM3u = { name, url, epgUrl, customUserAgent, localFilePath, autoRefreshHours ->
                viewModel.addM3uPlaylist(
                    name = name,
                    playlistUrl = url,
                    epgUrl = epgUrl,
                    customUserAgent = customUserAgent,
                    localFilePath = localFilePath,
                    autoRefreshHours = autoRefreshHours
                )
                showAddDialog = false
            },
            onDismiss = {
                viewModel.clearConnectionTestState()
                showAddDialog = false
            }
        )
    }

    // Edit Account / IPTV Source Modal Dialog
    editingPlaylist?.let { target ->
        val targetType = IptvSourceType.fromWireValue(target.sourceType)
        AccountFormDialog(
            title = if (targetType.isM3u) "Edit M3U Playlist" else "Edit Xtream Account",
            confirmButtonText = "Update & Sync",
            initialName = target.name,
            initialUrl = target.serverUrl,
            initialUser = target.username,
            initialPass = target.password,
            initialSourceType = targetType,
            initialEpgUrl = target.epgUrl,
            initialCustomUserAgent = target.customUserAgent,
            initialLocalFilePath = target.localFilePath,
            initialAutoRefreshHours = target.autoRefreshHours,
            isTvEdition = isTvEdition,
            connectionTestState = connectionTestState,
            onClearConnectionTest = { viewModel.clearConnectionTestState() },
            onTestConnection = { url, user, pass ->
                viewModel.testConnection(url, user, pass)
            },
            onTestM3uConnection = { url, customUserAgent, localFilePath ->
                viewModel.testM3uConnection(url, customUserAgent, localFilePath)
            },
            onConfirm = { name, url, user, pass ->
                viewModel.updatePlaylist(
                    id = target.id,
                    name = name,
                    url = url,
                    user = user,
                    pass = pass,
                    syncAfterUpdate = true
                )
                editingPlaylist = null
            },
            onConfirmM3u = { name, url, epgUrl, customUserAgent, localFilePath, autoRefreshHours ->
                viewModel.updateM3uPlaylist(
                    id = target.id,
                    name = name,
                    playlistUrl = url,
                    epgUrl = epgUrl,
                    customUserAgent = customUserAgent,
                    localFilePath = localFilePath,
                    autoRefreshHours = autoRefreshHours,
                    syncAfterUpdate = true
                )
                editingPlaylist = null
            },
            onDismiss = {
                viewModel.clearConnectionTestState()
                editingPlaylist = null
            }
        )
    }

    // Encrypted Vault Export Passphrase Modal
    if (showExportPassphraseDialog) {
        VaultBackupPassphraseDialog(
            isExport = true,
            isTvEdition = isTvEdition,
            onDismiss = { showExportPassphraseDialog = false },
            onConfirm = { passphrase, _ ->
                showExportPassphraseDialog = false
                launchSafeExportPicker(passphrase)
            }
        )
    }

    // Encrypted Vault Import Passphrase & Restore Mode Modal
    pendingImportUri?.let { importUri ->
        VaultBackupPassphraseDialog(
            isExport = false,
            isTvEdition = isTvEdition,
            onDismiss = { pendingImportUri = null },
            onConfirm = { passphrase, restoreMode ->
                pendingImportUri = null
                viewModel.importEncryptedVaultFromUri(importUri, passphrase, restoreMode)
            }
        )
    }

    // Delete Confirmation Dialog
    deletingPlaylist?.let { target ->
        if (isTvEdition) {
            val cancelDeleteFocusRequester = remember { FocusRequester() }
            TvModalHost(
                visible = true,
                title = "Remove Account?",
                subtitle = target.name,
                maxWidthDp = 540.dp,
                allowVerticalScroll = false,
                initialFocusRequester = cancelDeleteFocusRequester,
                modalTestTag = "tv_delete_playlist_modal",
                onDismiss = { deletingPlaylist = null }
            ) {
                Text(
                    text = "Are you sure you want to remove \"${target.name}\" (${target.serverUrl})? All cached categories, channels, and favorites for this account will be deleted from the device.",
                    color = TextSecondary,
                    fontSize = TV_MIN_BODY_SP.sp,
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = CinemaSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                        modifier = Modifier
                            .height(48.dp)
                            .focusRequester(cancelDeleteFocusRequester)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { deletingPlaylist = null }
                            )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                color = TextPrimary,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        color = LiveRed,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    viewModel.deletePlaylist(target.id)
                                    deletingPlaylist = null
                                }
                            )
                            .testTag("confirm_delete_playlist_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp)
                        ) {
                            Text(
                                text = "Delete Account",
                                color = Color.White,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        } else {
            AlertDialog(
                onDismissRequest = { deletingPlaylist = null },
                title = {
                    Text("Remove Account?", color = TextPrimary, fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(
                        "Are you sure you want to remove \"${target.name}\" (${target.serverUrl})? All cached categories, channels, and favorites for this account will be deleted from the device.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deletePlaylist(target.id)
                            deletingPlaylist = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LiveRed, contentColor = Color.White),
                        modifier = Modifier.testTag("confirm_delete_playlist_btn")
                    ) {
                        Text("Delete Account", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletingPlaylist = null }) {
                        Text("Cancel", color = TextSecondary)
                    }
                },
                containerColor = CinemaSurface
            )
        }
    }
    }
}

@Composable
fun ActiveAccountHeroDashboard(
    playlist: PlaylistEntity,
    isSyncing: Boolean,
    connectionTestState: ConnectionTestState,
    onSync: () -> Unit,
    onTestServer: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null,
    accountInfoStream: StreamEntity? = null,
    onPlayAccountInfoStream: ((StreamEntity) -> Unit)? = null
) {
    val isHttps = playlist.serverUrl.startsWith("https", ignoreCase = true)
    val capabilities = remember(playlist) { IptvCapabilities.forPlaylist(playlist) }
    val sourceBadge = remember(playlist.sourceType) { formatSourceBadgeLabel(playlist.sourceType) }
    val capabilitySummary = remember(playlist) { formatPlaylistCapabilitySummary(playlist) }
    val expirationDisplay = remember(playlist.expDate) { formatExpirationDisplay(playlist.expDate) }
    val expirationColor = when (expirationDisplay.urgency) {
        ExpirationUrgency.NORMAL -> Color.White
        ExpirationUrgency.WARNING -> AmberGold
        ExpirationUrgency.CRITICAL -> Color(0xFFFF6B6B)
        ExpirationUrgency.UNKNOWN -> TextMuted
    }
    val formattedSync = remember(playlist.lastSyncTimestamp) { formatLastSync(playlist.lastSyncTimestamp) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, NeonCyan.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .testTag("active_account_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0F172A),
                            Color(0xFF0284C7).copy(alpha = 0.25f),
                            CinemaSurface
                        )
                    )
                )
                .padding(16.dp)
        ) {
            // Top badges row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = NeonCyan.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "ACTIVE",
                                color = NeonCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Surface(
                        color = AmberGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.testTag("playlist_source_badge_${playlist.id}")
                    ) {
                        Text(
                            text = sourceBadge,
                            color = AmberGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    if (playlist.serverUrl.isNotBlank()) {
                        Surface(
                            color = if (isHttps) CatchupGreen.copy(alpha = 0.15f) else NeonAmber.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (isHttps) "HTTPS" else "HTTP",
                                color = if (isHttps) CatchupGreen else NeonAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (playlist.status.isNotBlank() && !playlist.status.equals("Active", ignoreCase = true)) {
                    Surface(
                        color = LiveRed.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = playlist.status,
                            color = LiveRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = playlist.name,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (capabilities.supportsAccountExpiryInfo) {
                    "${playlist.serverUrl} • User: ${playlist.username}"
                } else {
                    playlist.serverUrl.ifBlank {
                        playlist.localFilePath.substringAfterLast('/').ifBlank { "Local M3U file" }
                    }
                },
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Account Expiration & Connection Metadata Row (Xtream) or Honest Capability Summary (M3U)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinemaSurfaceElevated.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (capabilities.supportsAccountExpiryInfo) {
                    AccountMetaColumn(
                        label = "Expiration",
                        value = expirationDisplay.label,
                        valueColor = expirationColor
                    )
                    AccountMetaColumn(label = "Max Connections", value = playlist.maxConnections.ifBlank { "1" })
                    AccountMetaColumn(label = "Last Synced", value = formattedSync)
                } else {
                    AccountMetaColumn(label = "Source Format", value = capabilitySummary)
                    AccountMetaColumn(label = "Last Synced", value = formattedSync)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Catalog Counters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CatalogCountBadge(
                    label = "Live TV",
                    count = playlist.channelCount,
                    color = LiveRed,
                    modifier = Modifier.weight(1f)
                )
                CatalogCountBadge(
                    label = "Movies",
                    count = playlist.vodCount,
                    color = NeonCyan,
                    modifier = Modifier.weight(1f)
                )
                CatalogCountBadge(
                    label = "Series",
                    count = playlist.seriesCount,
                    color = NeonAmber,
                    modifier = Modifier.weight(1f)
                )
            }

            // Connection Test Status Output (if user clicked Test Server)
            ConnectionTestFeedbackBanner(connectionTestState = connectionTestState)

            Spacer(modifier = Modifier.height(14.dp))

            // Action Buttons: Sync Catalog, Test, Edit, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onSync,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("sync_active_account")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSyncing) "Syncing…" else "Sync Catalog",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onTestServer,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("test_active_server_btn")
                ) {
                    Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Test",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .size(42.dp)
                        .testTag("edit_active_account_btn")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Source", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }

                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("delete_playlist_${playlist.id}")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Source", tint = LiveRed, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (capabilities.supportsAccountExpiryInfo &&
                accountInfoStream != null &&
                onPlayAccountInfoStream != null
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onPlayAccountInfoStream(accountInfoStream) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("active_account_info_stream_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Account Info Stream",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountMetaColumn(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Column {
        Text(text = label, color = TextMuted, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CatalogCountBadge(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CinemaSurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "%,d".format(count),
                color = color,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun SavedAccountCard(
    playlist: PlaylistEntity,
    isActive: Boolean,
    isSyncing: Boolean,
    onSwitchActive: () -> Unit,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val capabilities = remember(playlist) { IptvCapabilities.forPlaylist(playlist) }
    val sourceBadge = remember(playlist.sourceType) { formatSourceBadgeLabel(playlist.sourceType) }
    val capabilitySummary = remember(playlist) { formatPlaylistCapabilitySummary(playlist) }
    val expirationDisplay = remember(playlist.expDate) { formatExpirationDisplay(playlist.expDate) }
    val expirationColor = when (expirationDisplay.urgency) {
        ExpirationUrgency.NORMAL -> TextMuted
        ExpirationUrgency.WARNING -> AmberGold
        ExpirationUrgency.CRITICAL -> Color(0xFFFF6B6B)
        ExpirationUrgency.UNKNOWN -> TextMuted
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (!isActive) onSwitchActive() }
            .then(
                if (isActive) Modifier.border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp)) else Modifier
            )
            .testTag("playlist_card_${playlist.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            if (isActive) NeonCyan.copy(alpha = 0.18f) else CinemaSurfaceElevated,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.Dns,
                        contentDescription = null,
                        tint = if (isActive) NeonCyan else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = playlist.name,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = AmberGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.testTag("playlist_source_badge_${playlist.id}")
                        ) {
                            Text(
                                text = sourceBadge,
                                color = AmberGold,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        if (isActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = NeonCyan.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "IN USE",
                                    color = NeonCyan,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (capabilities.supportsAccountExpiryInfo) {
                            "${playlist.serverUrl} • ${playlist.username}"
                        } else {
                            playlist.serverUrl.ifBlank {
                                playlist.localFilePath.substringAfterLast('/').ifBlank { "Local M3U file" }
                            }
                        },
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val savedBadgeLabel = formatSavedSourceBadgeLabel(playlist)
                val isErrorBadge = savedBadgeLabel.equals("Expired", ignoreCase = true) ||
                    savedBadgeLabel.equals("Disabled", ignoreCase = true) ||
                    savedBadgeLabel.equals("Error", ignoreCase = true)
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = if (isErrorBadge) LiveRed.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = savedBadgeLabel,
                        color = if (isErrorBadge) LiveRed else TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Live: %,d".format(playlist.channelCount),
                        color = LiveRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "VOD: %,d".format(playlist.vodCount),
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Series: %,d".format(playlist.seriesCount),
                        color = NeonAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (capabilities.supportsAccountExpiryInfo) {
                        Icon(Icons.Default.Schedule, contentDescription = null, tint = expirationColor, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Exp: ${expirationDisplay.label}",
                            color = expirationColor,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = capabilitySummary,
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = CinemaSurfaceElevated
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isActive) {
                    Button(
                        onClick = onSwitchActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonCyan.copy(alpha = 0.16f),
                            contentColor = NeonCyan
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("switch_playlist_${playlist.id}")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Switch Active", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "Currently active catalog",
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onSync,
                        enabled = !isSyncing,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("sync_playlist_${playlist.id}")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Sync Account", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("edit_playlist_${playlist.id}")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Account", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("delete_playlist_${playlist.id}")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Account", tint = LiveRed.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyAccountOnboardingView(
    connectionTestState: ConnectionTestState,
    onTestConnection: (String, String, String) -> Unit,
    onAddAccount: (String, String, String, String) -> Unit,
    onTestM3uConnection: (String, String, String) -> Unit = { _, _, _ -> },
    onAddM3uAccount: (String, String, String, String, String, Int) -> Unit = { _, _, _, _, _, _ -> },
    onClearConnectionTest: () -> Unit = {},
    isTvEdition: Boolean = false,
    preferredVodLanguage: String = VodGroupingNormalizer.VOD_LANG_AUTO,
    onSelectPreferredVodLanguage: (String) -> Unit = {},
    onOpenTvLanguageDrawer: () -> Unit = {},
    selectedBufferProfile: BufferProfile = BufferProfile.BALANCED,
    onSelectBufferProfile: (BufferProfile) -> Unit = {},
    onOpenTvBufferDrawer: () -> Unit = {},
    backgroundLiveAudioEnabled: Boolean = false,
    onToggleBackgroundLiveAudio: (Boolean) -> Unit = {},
    vaultBackupState: VaultBackupState = VaultBackupState.Idle,
    vaultBackupPickerError: String? = null,
    onStartExportVault: () -> Unit = {},
    onStartImportVault: () -> Unit = {},
    onDismissVaultBackupStatus: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedFormat by remember { mutableStateOf(IptvSourceType.XTREAM) }
    var name by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var customUserAgent by remember { mutableStateOf("") }
    var localFilePath by remember { mutableStateOf("") }
    var pickedFileName by remember { mutableStateOf("") }
    var filePickError by remember { mutableStateOf<String?>(null) }

    val m3uFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val copiedPath = copySafUriToPrivateM3uFile(context, uri)
            if (copiedPath != null) {
                val displayName = resolveSafDisplayName(context, uri)
                localFilePath = copiedPath
                pickedFileName = displayName
                filePickError = null
                if (name.isBlank() && displayName.isNotBlank()) {
                    name = displayName.substringBeforeLast('.').ifBlank { displayName }
                }
                onClearConnectionTest()
            } else {
                filePickError = "Unable to read the selected M3U file"
            }
        }
    }

    val canSubmit = when (selectedFormat) {
        IptvSourceType.XTREAM -> serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        IptvSourceType.M3U_URL -> isValidM3uUrlInput(serverUrl)
        IptvSourceType.M3U_LOCAL -> localFilePath.isNotBlank()
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp
        ),
        modifier = Modifier
            .fillMaxSize()
            .testTag("empty_accounts_onboarding")
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(NeonCyan.copy(alpha = 0.15f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = when (selectedFormat) {
                                    IptvSourceType.XTREAM -> "Connect Xtream Codes Account"
                                    IptvSourceType.M3U_URL -> "Connect M3U / M3U8 Playlist"
                                    IptvSourceType.M3U_LOCAL -> "Import Local M3U File"
                                },
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when (selectedFormat) {
                                    IptvSourceType.XTREAM -> "Enter your provider server URL and credentials below"
                                    IptvSourceType.M3U_URL -> "Paste your remote M3U/M3U8 link and optional XMLTV guide"
                                    IptvSourceType.M3U_LOCAL -> "Select a local .m3u or .m3u8 file from your device"
                                },
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (isTvEdition) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = NeonCyan.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Tip: Pair your phone via TV QR Sync to skip remote typing",
                                    color = NeonCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SourceFormatSelectorRow(
                        selectedFormat = selectedFormat,
                        isTvEdition = isTvEdition,
                        isOnboarding = true,
                        onSelectFormat = { newFormat ->
                            if (selectedFormat != newFormat) {
                                selectedFormat = newFormat
                                filePickError = null
                                onClearConnectionTest()
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    SetPlayOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = if (selectedFormat == IptvSourceType.XTREAM) "Account Name" else "Playlist Name",
                        placeholder = if (selectedFormat == IptvSourceType.XTREAM) "e.g. Living Room IPTV" else "e.g. Sports & Movies M3U",
                        required = selectedFormat == IptvSourceType.XTREAM,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.testTag("onboarding_name_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    when (selectedFormat) {
                        IptvSourceType.XTREAM -> {
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "Server URL",
                                placeholder = "http://provider-domain.com:8080",
                                helperText = "Example: http://server.example:8080",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("onboarding_url_input")
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            SetPlayOutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = "Username",
                                required = true,
                                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = TextSecondary) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("onboarding_user_input")
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            SetPlayOutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = "Password",
                                required = true,
                                isPassword = true,
                                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.testTag("onboarding_pass_input")
                            )
                        }

                        IptvSourceType.M3U_URL -> {
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "M3U / M3U8 URL",
                                placeholder = "https://provider.example/playlist.m3u8",
                                helperText = "Supports direct .m3u, .m3u8, and .m3u.gz feeds",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("onboarding_m3u_url_input")
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            SetPlayOutlinedTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = "XMLTV EPG URL (Optional)",
                                placeholder = "https://provider.example/epg.xml.gz",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("onboarding_m3u_epg_input")
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            SetPlayOutlinedTextField(
                                value = customUserAgent,
                                onValueChange = { customUserAgent = it },
                                label = "Custom User-Agent (Optional)",
                                placeholder = "e.g. VLC/3.0.18",
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.testTag("onboarding_m3u_ua_input")
                            )
                        }

                        IptvSourceType.M3U_LOCAL -> {
                            OutlinedButton(
                                onClick = { m3uFilePickerLauncher.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("onboarding_pick_m3u_file_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (pickedFileName.isBlank()) "Choose .m3u / .m3u8 File" else "Selected: $pickedFileName",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!filePickError.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = filePickError!!,
                                    color = LiveRed,
                                    fontSize = 12.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            SetPlayOutlinedTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = "XMLTV EPG URL (Optional)",
                                placeholder = "https://provider.example/epg.xml.gz",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.testTag("onboarding_m3u_epg_input")
                            )
                        }
                    }

                    ConnectionTestFeedbackBanner(connectionTestState = connectionTestState)

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (selectedFormat == IptvSourceType.XTREAM) {
                                    onTestConnection(serverUrl, username, password)
                                } else {
                                    val testUrl = if (selectedFormat == IptvSourceType.M3U_LOCAL) "" else serverUrl
                                    val testLocal = if (selectedFormat == IptvSourceType.M3U_LOCAL) localFilePath else ""
                                    onTestM3uConnection(testUrl, customUserAgent, testLocal)
                                }
                            },
                            enabled = canSubmit,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("onboarding_test_btn")
                        ) {
                            Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (selectedFormat == IptvSourceType.XTREAM) "Test Server" else "Test Playlist",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                if (selectedFormat == IptvSourceType.XTREAM) {
                                    onAddAccount(name, serverUrl, username, password)
                                } else {
                                    val submitUrl = if (selectedFormat == IptvSourceType.M3U_LOCAL) "" else serverUrl
                                    val submitLocal = if (selectedFormat == IptvSourceType.M3U_LOCAL) localFilePath else ""
                                    onAddM3uAccount(name, submitUrl, epgUrl, customUserAgent, submitLocal, 24)
                                }
                            },
                            enabled = canSubmit,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("onboarding_connect_btn")
                        ) {
                            Text("Save & Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item(key = "preferred_vod_language_card") {
            Spacer(modifier = Modifier.height(14.dp))
            PreferredVodLanguageCard(
                selectedCode = preferredVodLanguage,
                isTvEdition = isTvEdition,
                onSelectLanguage = onSelectPreferredVodLanguage,
                onOpenTvDrawer = onOpenTvLanguageDrawer
            )
        }

        item(key = "playback_settings_card") {
            Spacer(modifier = Modifier.height(14.dp))
            PlaybackSettingsCard(
                selectedBufferProfile = selectedBufferProfile,
                onSelectBufferProfile = onSelectBufferProfile,
                isTvEdition = isTvEdition,
                onOpenTvBufferDrawer = onOpenTvBufferDrawer,
                backgroundLiveAudioEnabled = backgroundLiveAudioEnabled,
                onToggleBackgroundLiveAudio = onToggleBackgroundLiveAudio
            )
        }

        item(key = "vault_backup_card") {
            Spacer(modifier = Modifier.height(14.dp))
            VaultBackupCard(
                state = vaultBackupState,
                pickerError = vaultBackupPickerError,
                isTvEdition = isTvEdition,
                onExportClick = onStartExportVault,
                onImportClick = onStartImportVault,
                onDismissStatus = onDismissVaultBackupStatus
            )
        }

        item(key = "tmdb_attribution_footer") {
            Spacer(modifier = Modifier.height(14.dp))
            TmdbAttributionFooter(isTvEdition = isTvEdition)
        }
    }
}

@Composable
private fun ConnectionTestFeedbackBanner(connectionTestState: ConnectionTestState) {
    when (connectionTestState) {
        is ConnectionTestState.Idle -> {}
        is ConnectionTestState.Testing -> {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinemaSurfaceElevated, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(color = NeonCyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Testing Xtream server authentication…", color = TextSecondary, fontSize = 12.sp)
            }
        }
        is ConnectionTestState.Success -> {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = CatchupGreen.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = CatchupGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Server Verified (${connectionTestState.serverProtocol}) • Status: ${connectionTestState.status}",
                            color = CatchupGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (connectionTestState.maxConnections.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Active Connections: ${connectionTestState.activeCons}/${connectionTestState.maxConnections} • Expires: ${formatExpirationDate(connectionTestState.expDate)}",
                            color = TextPrimary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        is ConnectionTestState.Error -> {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = LiveRed.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LiveRed, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = connectionTestState.message,
                        color = LiveRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceFormatSelectorRow(
    selectedFormat: IptvSourceType,
    isTvEdition: Boolean,
    isOnboarding: Boolean = false,
    onSelectFormat: (IptvSourceType) -> Unit
) {
    val xtreamTag = if (isOnboarding) "onboarding_format_xtream" else "format_tab_xtream"
    val m3uUrlTag = if (isOnboarding) "onboarding_format_m3u_url" else "format_tab_m3u_url"
    val m3uLocalTag = if (isOnboarding) "onboarding_format_m3u_local" else "format_tab_m3u_local"
    val formats = remember(isTvEdition, isOnboarding) {
        if (isTvEdition) {
            listOf(
                Triple(IptvSourceType.XTREAM, "Xtream Codes", xtreamTag),
                Triple(IptvSourceType.M3U_URL, "M3U / M3U8 URL", m3uUrlTag)
            )
        } else {
            listOf(
                Triple(IptvSourceType.XTREAM, "Xtream Codes", xtreamTag),
                Triple(IptvSourceType.M3U_URL, "M3U / M3U8 URL", m3uUrlTag),
                Triple(IptvSourceType.M3U_LOCAL, "Local M3U File", m3uLocalTag)
            )
        }
    }
    Surface(
        color = CinemaDarkBackground.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            formats.forEach { (type, label, tag) ->
                val selected = selectedFormat == type
                val tabShape = RoundedCornerShape(9.dp)
                val baseModifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .let { mod ->
                        if (isTvEdition) {
                            mod.tvFocusableAction(
                                accentColor = AmberGold,
                                shape = tabShape,
                                onClick = { onSelectFormat(type) }
                            )
                        } else {
                            mod.clickable { onSelectFormat(type) }
                        }
                    }
                    .testTag(tag)
                Surface(
                    color = if (selected) AmberGold.copy(alpha = 0.22f) else Color.Transparent,
                    shape = tabShape,
                    border = if (selected) BorderStroke(1.dp, AmberGold.copy(alpha = 0.78f)) else null,
                    modifier = baseModifier
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) AmberGold else TextSecondary,
                            fontSize = if (isTvEdition) 13.sp else 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountFormDialog(
    title: String,
    confirmButtonText: String,
    initialName: String,
    initialUrl: String,
    initialUser: String,
    initialPass: String,
    initialSourceType: IptvSourceType = IptvSourceType.XTREAM,
    initialEpgUrl: String = "",
    initialCustomUserAgent: String = "",
    initialLocalFilePath: String = "",
    initialAutoRefreshHours: Int = 24,
    isTvEdition: Boolean = false,
    connectionTestState: ConnectionTestState,
    onClearConnectionTest: () -> Unit = {},
    onTestConnection: (String, String, String) -> Unit,
    onTestM3uConnection: (String, String, String) -> Unit = { _, _, _ -> },
    onConfirm: (String, String, String, String) -> Unit,
    onConfirmM3u: (String, String, String, String, String, Int) -> Unit = { _, _, _, _, _, _ -> },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedFormat by remember(initialSourceType, isTvEdition) {
        mutableStateOf(
            if (isTvEdition && initialSourceType == IptvSourceType.M3U_LOCAL) {
                IptvSourceType.M3U_URL
            } else {
                initialSourceType
            }
        )
    }
    var name by remember { mutableStateOf(initialName) }
    var serverUrl by remember { mutableStateOf(initialUrl) }
    var username by remember { mutableStateOf(initialUser) }
    var password by remember { mutableStateOf(initialPass) }
    var epgUrl by remember { mutableStateOf(initialEpgUrl) }
    var customUserAgent by remember { mutableStateOf(initialCustomUserAgent) }
    var localFilePath by remember { mutableStateOf(initialLocalFilePath) }
    var pickedFileName by remember {
        mutableStateOf(initialLocalFilePath.substringAfterLast('/').ifBlank { "" })
    }
    var filePickError by remember { mutableStateOf<String?>(null) }
    val autoRefreshHours = remember(initialAutoRefreshHours) { initialAutoRefreshHours.coerceAtLeast(1) }

    val m3uFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val copiedPath = copySafUriToPrivateM3uFile(context, uri)
            if (copiedPath != null) {
                val displayName = resolveSafDisplayName(context, uri)
                localFilePath = copiedPath
                pickedFileName = displayName
                filePickError = null
                if (name.isBlank() && displayName.isNotBlank()) {
                    name = displayName.substringBeforeLast('.').ifBlank { displayName }
                }
                onClearConnectionTest()
            } else {
                filePickError = "Unable to read the selected M3U file"
            }
        }
    }

    val canSubmit = when (selectedFormat) {
        IptvSourceType.XTREAM -> serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        IptvSourceType.M3U_URL -> isValidM3uUrlInput(serverUrl)
        IptvSourceType.M3U_LOCAL -> localFilePath.isNotBlank()
    }

    val handleFormatSelect: (IptvSourceType) -> Unit = { newFormat ->
        if (selectedFormat != newFormat) {
            selectedFormat = newFormat
            filePickError = null
            onClearConnectionTest()
        }
    }

    val handleTestClick: () -> Unit = {
        if (canSubmit) {
            if (selectedFormat == IptvSourceType.XTREAM) {
                onTestConnection(serverUrl, username, password)
            } else {
                onTestM3uConnection(serverUrl, customUserAgent, localFilePath)
            }
        }
    }

    val handleConfirmClick: () -> Unit = {
        if (canSubmit) {
            if (selectedFormat == IptvSourceType.XTREAM) {
                onConfirm(name, serverUrl, username, password)
            } else {
                val urlForSubmit = if (selectedFormat == IptvSourceType.M3U_LOCAL) "" else serverUrl
                val localForSubmit = if (selectedFormat == IptvSourceType.M3U_LOCAL) localFilePath else ""
                onConfirmM3u(name, urlForSubmit, epgUrl, customUserAgent, localForSubmit, autoRefreshHours)
            }
        }
    }

    if (isTvEdition) {
        TvModalHost(
            visible = true,
            title = title,
            subtitle = if (selectedFormat == IptvSourceType.M3U_URL) {
                "Tip: Pair your phone via TV QR Sync to transfer M3U URLs without remote typing"
            } else {
                "Tip: Pair your phone via TV QR Sync to skip remote typing"
            },
            maxWidthDp = 720.dp,
            allowVerticalScroll = true,
            modalTestTag = "tv_account_form_modal",
            onDismiss = onDismiss
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
            ) {
                SourceFormatSelectorRow(
                    selectedFormat = selectedFormat,
                    isTvEdition = true,
                    onSelectFormat = handleFormatSelect
                )

                if (selectedFormat == IptvSourceType.XTREAM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Account Name",
                                placeholder = "e.g. Main Xtream Account",
                                required = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_account_name_input")
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "Server URL",
                                placeholder = "http://example.com:8080",
                                helperText = "Example: http://server.example:8080",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_server_url_input")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = "Username",
                                required = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_username_input")
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = "Password",
                                required = true,
                                isPassword = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.testTag("dialog_password_input")
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Playlist Name",
                                placeholder = "e.g. Live M3U Playlist",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_account_name_input")
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "M3U / M3U8 URL",
                                placeholder = "https://example.com/playlist.m3u8",
                                helperText = "Example: https://example.com/playlist.m3u8",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_m3u_url_input")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = "XMLTV EPG URL (Optional)",
                                placeholder = "https://example.com/epg.xml.gz",
                                required = false,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_m3u_epg_url_input")
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SetPlayOutlinedTextField(
                                value = customUserAgent,
                                onValueChange = { customUserAgent = it },
                                label = "Custom User-Agent (Optional)",
                                placeholder = "e.g. VLC/3.0.18",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.testTag("dialog_m3u_user_agent_input")
                            )
                        }
                    }
                }

                ConnectionTestFeedbackBanner(connectionTestState = connectionTestState)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = NeonCyan.copy(alpha = if (canSubmit) 0.14f else 0.06f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = if (canSubmit) 0.55f else 0.22f)),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = NeonCyan,
                                shape = RoundedCornerShape(12.dp),
                                onClick = handleTestClick
                            )
                            .testTag("dialog_test_connection_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            val validationIcon = if (selectedFormat == IptvSourceType.M3U_LOCAL) {
                                Icons.Default.TaskAlt
                            } else {
                                Icons.Default.NetworkCheck
                            }
                            Icon(validationIcon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                            Text(
                                text = formatValidationActionLabel(selectedFormat),
                                color = NeonCyan,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        color = CinemaSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = onDismiss
                            )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Text("Cancel", color = TextSecondary, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        color = if (canSubmit) NeonCyan else NeonCyan.copy(alpha = 0.30f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = handleConfirmClick
                            )
                            .testTag("dialog_save_account_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp)
                        ) {
                            Text(confirmButtonText, color = Color.Black, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                ) {
                    SourceFormatSelectorRow(
                        selectedFormat = selectedFormat,
                        isTvEdition = false,
                        onSelectFormat = handleFormatSelect
                    )

                    when (selectedFormat) {
                        IptvSourceType.XTREAM -> {
                            SetPlayOutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Account Name",
                                placeholder = "e.g. Main Xtream Account",
                                required = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_account_name_input")
                            )
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "Server URL",
                                placeholder = "http://example.com:8080",
                                helperText = "Example: http://server.example:8080",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_server_url_input")
                            )
                            SetPlayOutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = "Username",
                                required = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_username_input")
                            )
                            SetPlayOutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = "Password",
                                required = true,
                                isPassword = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.testTag("dialog_password_input")
                            )
                        }
                        IptvSourceType.M3U_URL -> {
                            SetPlayOutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Playlist Name",
                                placeholder = "e.g. Live M3U Playlist",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_account_name_input")
                            )
                            SetPlayOutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                label = "M3U / M3U8 URL",
                                placeholder = "https://example.com/playlist.m3u8",
                                helperText = "Example: https://example.com/playlist.m3u8",
                                required = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_m3u_url_input")
                            )
                            SetPlayOutlinedTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = "XMLTV EPG URL (Optional)",
                                placeholder = "https://example.com/epg.xml.gz",
                                required = false,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_m3u_epg_url_input")
                            )
                            SetPlayOutlinedTextField(
                                value = customUserAgent,
                                onValueChange = { customUserAgent = it },
                                label = "Custom User-Agent (Optional)",
                                placeholder = "e.g. VLC/3.0.18",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.testTag("dialog_m3u_user_agent_input")
                            )
                        }
                        IptvSourceType.M3U_LOCAL -> {
                            SetPlayOutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Playlist Name",
                                placeholder = "e.g. Local M3U Channels",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.testTag("dialog_account_name_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    m3uFilePickerLauncher.launch(
                                        arrayOf(
                                            "audio/x-mpegurl",
                                            "application/vnd.apple.mpegurl",
                                            "text/plain",
                                            "*/*"
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("dialog_pick_m3u_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = "Choose M3U file",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (pickedFileName.isNotBlank()) {
                                        "Selected: $pickedFileName"
                                    } else {
                                        "Choose .m3u / .m3u8 File"
                                    },
                                    color = NeonCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            filePickError?.let { err ->
                                Text(
                                    text = err,
                                    color = LiveRed,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            SetPlayOutlinedTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = "XMLTV EPG URL (Optional)",
                                placeholder = "https://example.com/epg.xml.gz",
                                required = false,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.testTag("dialog_m3u_epg_url_input")
                            )
                            SetPlayOutlinedTextField(
                                value = customUserAgent,
                                onValueChange = { customUserAgent = it },
                                label = "Custom User-Agent (Optional)",
                                placeholder = "e.g. VLC/3.0.18",
                                required = false,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.testTag("dialog_m3u_user_agent_input")
                            )
                        }
                    }

                    ConnectionTestFeedbackBanner(connectionTestState = connectionTestState)

                    OutlinedButton(
                        onClick = handleTestClick,
                        enabled = canSubmit,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_test_connection_btn")
                    ) {
                        val validationIcon = if (selectedFormat == IptvSourceType.M3U_LOCAL) {
                            Icons.Default.TaskAlt
                        } else {
                            Icons.Default.NetworkCheck
                        }
                        Icon(validationIcon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatValidationActionLabel(selectedFormat),
                            color = NeonCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = handleConfirmClick,
                    enabled = canSubmit,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    modifier = Modifier.testTag("dialog_save_account_btn")
                ) {
                    Text(confirmButtonText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
            },
            containerColor = CinemaSurface
        )
    }
}

fun formatExpirationDate(expEpochSeconds: String): String {
    if (expEpochSeconds.isBlank() || expEpochSeconds.equals("null", true)) return "Unlimited"
    val seconds = expEpochSeconds.toLongOrNull() ?: return expEpochSeconds
    if (seconds <= 0L) return "Unlimited"
    return try {
        val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        sdf.format(Date(seconds * 1000L))
    } catch (_: Exception) {
        expEpochSeconds
    }
}

enum class ExpirationUrgency { NORMAL, WARNING, CRITICAL, UNKNOWN }

data class ExpirationDisplay(val label: String, val urgency: ExpirationUrgency)

fun formatExpirationDisplay(
    expEpochSeconds: String,
    nowMs: Long = System.currentTimeMillis()
): ExpirationDisplay {
    val trimmed = expEpochSeconds.trim()
    if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) {
        return ExpirationDisplay("Not provided", ExpirationUrgency.UNKNOWN)
    }
    val seconds = trimmed.toLongOrNull()
        ?: return ExpirationDisplay(trimmed, ExpirationUrgency.NORMAL)
    if (seconds <= 0L) {
        return ExpirationDisplay("Not provided", ExpirationUrgency.UNKNOWN)
    }
    val dateStr = try {
        val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        sdf.format(Date(seconds * 1000L))
    } catch (_: Exception) {
        trimmed
    }
    val daysLeft = (seconds * 1000L - nowMs) / 86_400_000L
    return when {
        daysLeft < 0L -> ExpirationDisplay("Expired ($dateStr)", ExpirationUrgency.CRITICAL)
        daysLeft == 0L -> ExpirationDisplay("$dateStr (Today)", ExpirationUrgency.CRITICAL)
        daysLeft <= 3L -> ExpirationDisplay("$dateStr (${daysLeft}d left)", ExpirationUrgency.CRITICAL)
        daysLeft <= 14L -> ExpirationDisplay("$dateStr (${daysLeft}d left)", ExpirationUrgency.WARNING)
        else -> ExpirationDisplay("$dateStr (${daysLeft}d left)", ExpirationUrgency.NORMAL)
    }
}

private fun formatLastSync(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not synced"
    return try {
        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        sdf.format(Date(timestampMs))
    } catch (_: Exception) {
        "Synced"
    }
}

@Composable
private fun customFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeonCyan,
    unfocusedBorderColor = Color(0xFF26324A),
    focusedContainerColor = CinemaSurfaceElevated,
    unfocusedContainerColor = CinemaSurfaceElevated,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary
)

/**
 * Required non-commercial TMDB API attribution footer visible on both Phone and Android TV.
 */
@Composable
internal fun TmdbAttributionFooter(
    isTvEdition: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CinemaSurface.copy(alpha = 0.86f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, Color(0xFF01B4E4).copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 20.dp)
            .testTag("tmdb_attribution_footer")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF90CEA1), Color(0xFF01B4E4))
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "TMDB",
                    color = Color(0xFF0D253F),
                    fontSize = if (isTvEdition) 13.sp else 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
            Text(
                text = "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                color = TextSecondary,
                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 11.5.sp,
                lineHeight = if (isTvEdition) 19.sp else 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Preferred VOD Audio & Subtitle Language selector (ADR-012 / D3).
 * Operates on both Phone and Android TV using D-pad focusable chips and [TvRightSideDrawer] on TV.
 * Never uses ModalBottomSheet on Android TV.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreferredVodLanguageCard(
    selectedCode: String,
    isTvEdition: Boolean,
    onSelectLanguage: (String) -> Unit,
    onOpenTvDrawer: (() -> Unit)? = null,
    drawerTriggerFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val normalizedSelected = VodGroupingNormalizer.normalizePreferredVodLanguageCode(selectedCode)
    val selectedLabel = VodGroupingNormalizer.vodLanguageDisplayName(normalizedSelected)
    val effectiveLabel = VodGroupingNormalizer.effectiveVodLanguageDisplayName(normalizedSelected)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("preferred_vod_language_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(NeonCyan.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Preferred VOD Language",
                            tint = NeonCyan,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Preferred VOD Language",
                            color = TextPrimary,
                            fontSize = if (isTvEdition) 16.sp else 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (normalizedSelected == VodGroupingNormalizer.VOD_LANG_AUTO) {
                                "Active: $selectedLabel → $effectiveLabel"
                            } else {
                                "Prioritizing $selectedLabel audio & subtitles"
                            },
                            color = TextSecondary,
                            fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isTvEdition && onOpenTvDrawer != null) {
                    Surface(
                        color = NeonCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .then(
                                if (drawerTriggerFocusRequester != null) {
                                    Modifier.focusRequester(drawerTriggerFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocusableControl(
                                accentColor = NeonCyan,
                                shape = RoundedCornerShape(10.dp),
                                onClick = onOpenTvDrawer
                            )
                            .testTag("vod_language_tv_drawer_btn")
                    ) {
                        Text(
                            text = "Change ($normalizedSelected)",
                            color = NeonCyan,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                VodGroupingNormalizer.SUPPORTED_VOD_LANGUAGE_OPTIONS.forEach { option ->
                    val isSelected = normalizedSelected == option.code
                    val chipModifier = if (isTvEdition) {
                        Modifier.tvFocusableControl(
                            accentColor = NeonCyan,
                            shape = RoundedCornerShape(50),
                            onClick = { onSelectLanguage(option.code) }
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectLanguage(option.code) }
                    }
                    Surface(
                        color = if (isSelected) NeonCyan.copy(alpha = 0.22f) else CinemaSurfaceElevated,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = if (isSelected) 1.2.dp else 0.8.dp,
                            color = if (isSelected) NeonCyan else Color.White.copy(alpha = 0.14f)
                        ),
                        modifier = chipModifier.testTag("vod_lang_chip_${option.code}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = if (option.code == VodGroupingNormalizer.VOD_LANG_AUTO) {
                                    "Auto"
                                } else {
                                    "${option.shortLabel} • ${option.displayName}"
                                },
                                color = if (isSelected) NeonCyan else TextPrimary,
                                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PreferredVodLanguageDrawerOptions(
    selectedCode: String,
    onSelectLanguage: (String) -> Unit
) {
    val normalizedSelected = VodGroupingNormalizer.normalizePreferredVodLanguageCode(selectedCode)
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_vod_language_drawer_list")
    ) {
        items(VodGroupingNormalizer.SUPPORTED_VOD_LANGUAGE_OPTIONS, key = { it.code }) { option ->
            val isSelected = normalizedSelected == option.code
            Surface(
                color = if (isSelected) NeonCyan.copy(alpha = 0.20f) else CinemaSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = if (isSelected) 1.3.dp else 0.8.dp,
                    color = if (isSelected) NeonCyan else Color.White.copy(alpha = 0.12f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusableControl(
                        accentColor = NeonCyan,
                        shape = RoundedCornerShape(12.dp),
                        onClick = { onSelectLanguage(option.code) }
                    )
                    .testTag("tv_vod_lang_option_${option.code}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = option.displayName,
                            color = if (isSelected) NeonCyan else TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (option.code == VodGroupingNormalizer.VOD_LANG_AUTO) {
                                "Follows Android system language"
                            } else {
                                "Language code: ${option.shortLabel}"
                            },
                            color = TextSecondary,
                            fontSize = TV_MIN_BODY_SP.sp
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Selected language",
                            tint = NeonCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackSettingsCard(
    selectedBufferProfile: BufferProfile,
    onSelectBufferProfile: (BufferProfile) -> Unit,
    isTvEdition: Boolean,
    onOpenTvBufferDrawer: (() -> Unit)? = null,
    drawerTriggerFocusRequester: FocusRequester? = null,
    backgroundLiveAudioEnabled: Boolean = false,
    onToggleBackgroundLiveAudio: (Boolean) -> Unit = {}
) {
    val profileOptions = remember {
        listOf(
            BufferProfile.FAST_ZAP to "Fast Zap (1.5s)",
            BufferProfile.BALANCED to "Balanced (5s)",
            BufferProfile.STABLE_4K to "Stable 4K (15s)"
        )
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playback_settings_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(NeonCyan.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.NetworkCheck,
                            contentDescription = "Playback Settings",
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Playback Settings",
                            color = TextPrimary,
                            fontSize = if (isTvEdition) 16.sp else 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Live Buffer Profile: ${selectedBufferProfile.label}",
                            color = TextSecondary,
                            fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isTvEdition && onOpenTvBufferDrawer != null) {
                    Surface(
                        color = NeonCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .then(
                                if (drawerTriggerFocusRequester != null) {
                                    Modifier.focusRequester(drawerTriggerFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocusableControl(
                                accentColor = NeonCyan,
                                shape = RoundedCornerShape(10.dp),
                                onClick = onOpenTvBufferDrawer
                            )
                            .testTag("playback_buffer_tv_drawer_btn")
                    ) {
                        Text(
                            text = "Buffer Drawer",
                            color = NeonCyan,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                profileOptions.forEach { (profile, label) ->
                    val isSelected = selectedBufferProfile == profile
                    val chipModifier = if (isTvEdition) {
                        Modifier.tvFocusableControl(
                            accentColor = NeonCyan,
                            shape = RoundedCornerShape(50),
                            onClick = { onSelectBufferProfile(profile) }
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectBufferProfile(profile) }
                    }
                    Surface(
                        color = if (isSelected) NeonCyan.copy(alpha = 0.22f) else CinemaSurfaceElevated,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = if (isSelected) 1.2.dp else 0.8.dp,
                            color = if (isSelected) NeonCyan else Color.White.copy(alpha = 0.14f)
                        ),
                        modifier = chipModifier.testTag("playback_buffer_chip_${profile.name.lowercase(Locale.ROOT)}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = label,
                                color = if (isSelected) NeonCyan else TextPrimary,
                                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Phone-only Background Live Audio toggle (key "background_live_audio_enabled", default false per D2)
            if (!isTvEdition) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleBackgroundLiveAudio(!backgroundLiveAudioEnabled) }
                        .padding(vertical = 4.dp)
                        .testTag("background_live_audio_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background Live Audio",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Keep Live TV audio playing when app is in background (default Off)",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Surface(
                        color = if (backgroundLiveAudioEnabled) NeonCyan.copy(alpha = 0.22f) else CinemaSurfaceElevated,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (backgroundLiveAudioEnabled) NeonCyan else Color.White.copy(alpha = 0.18f)
                        )
                    ) {
                        Text(
                            text = if (backgroundLiveAudioEnabled) "ON" else "OFF",
                            color = if (backgroundLiveAudioEnabled) NeonCyan else TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackBufferProfileDrawerOptions(
    selectedProfile: BufferProfile,
    onSelectProfile: (BufferProfile) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_playback_buffer_drawer_list")
    ) {
        items(BufferProfile.entries, key = { it.name }) { profile ->
            val isSelected = selectedProfile == profile
            Surface(
                color = if (isSelected) NeonCyan.copy(alpha = 0.20f) else CinemaSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = if (isSelected) 1.3.dp else 0.8.dp,
                    color = if (isSelected) NeonCyan else Color.White.copy(alpha = 0.12f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusableControl(
                        accentColor = NeonCyan,
                        shape = RoundedCornerShape(12.dp),
                        onClick = { onSelectProfile(profile) }
                    )
                    .testTag("tv_playback_buffer_option_${profile.name.lowercase(Locale.ROOT)}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = profile.label,
                            color = if (isSelected) NeonCyan else TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = profile.description,
                            color = TextSecondary,
                            fontSize = TV_MIN_BODY_SP.sp
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Selected buffer profile",
                            tint = NeonCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultBackupCard(
    state: VaultBackupState,
    pickerError: String?,
    isTvEdition: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onDismissStatus: () -> Unit
) {
    val isBusy = state is VaultBackupState.Busy
    Card(
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_backup_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonCyan.copy(alpha = 0.14f))
                        .border(1.dp, NeonCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Encrypted Vault Backup",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Encrypted Vault Backup & Restore",
                        color = TextPrimary,
                        fontSize = if (isTvEdition) 16.sp else 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Export or restore your sources, favorites, watch progress & clubs as an AES-256 .setplay file.",
                        color = TextSecondary,
                        fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.sp,
                        lineHeight = if (isTvEdition) 20.sp else 17.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isTvEdition) {
                    Surface(
                        color = if (isBusy) CinemaSurfaceElevated else NeonCyan,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { if (!isBusy) onExportClick() }
                            )
                            .testTag("vault_backup_export_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (isBusy) TextMuted else Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Export Backup",
                                color = if (isBusy) TextMuted else Color.Black,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = CinemaSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { if (!isBusy) onImportClick() }
                            )
                            .testTag("vault_backup_import_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = if (isBusy) TextMuted else NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Import Backup",
                                color = if (isBusy) TextMuted else TextPrimary,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = onExportClick,
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonCyan,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("vault_backup_export_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Export Backup",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onImportClick,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.60f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("vault_backup_import_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Import Backup",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Inline status / summary feedback banner
            if (!pickerError.isNullOrBlank()) {
                VaultBackupStatusBanner(
                    isSuccess = false,
                    title = pickerError,
                    detail = null,
                    isTvEdition = isTvEdition,
                    onDismiss = onDismissStatus
                )
            } else {
                when (state) {
                    is VaultBackupState.Idle -> Unit
                    is VaultBackupState.Busy -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CinemaSurfaceElevated)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = NeonCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.label,
                                color = TextPrimary,
                                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    is VaultBackupState.Success -> {
                        val s = state.summary
                        val breakdown = "${s.sourcesCount} sources • ${s.favoritesCount} favorites • " +
                            "${s.watchProgressCount} resume points • ${s.favoriteTeamsCount} clubs"
                        VaultBackupStatusBanner(
                            isSuccess = true,
                            title = state.message,
                            detail = breakdown,
                            isTvEdition = isTvEdition,
                            onDismiss = onDismissStatus
                        )
                    }
                    is VaultBackupState.Error -> {
                        VaultBackupStatusBanner(
                            isSuccess = false,
                            title = state.message,
                            detail = null,
                            isTvEdition = isTvEdition,
                            onDismiss = onDismissStatus
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultBackupStatusBanner(
    isSuccess: Boolean,
    title: String,
    detail: String?,
    isTvEdition: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isSuccess) CatchupGreen else LiveRed
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (isSuccess) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = if (isSuccess) "Backup succeeded" else "Backup error",
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail,
                    color = TextSecondary,
                    fontSize = if (isTvEdition) 13.sp else 11.5.sp
                )
            }
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Text(
                text = "Dismiss",
                color = accent,
                fontSize = if (isTvEdition) 13.sp else 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun VaultBackupPassphraseDialog(
    isExport: Boolean,
    isTvEdition: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (passphrase: String, restoreMode: VaultRestoreMode) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var restoreMode by remember { mutableStateOf(VaultRestoreMode.MERGE) }

    val minLen = VaultBackupCrypto.MIN_PASSPHRASE_LENGTH
    val validationError = when {
        isExport && passphrase.isNotEmpty() && passphrase.length < minLen ->
            "Passphrase must be at least $minLen characters."
        isExport && confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase ->
            "Passphrases do not match."
        else -> null
    }
    val canSubmit = if (isExport) {
        passphrase.length >= minLen && passphrase == confirmPassphrase
    } else {
        passphrase.isNotEmpty()
    }

    val title = if (isExport) "Protect Your Vault Backup" else "Unlock Vault Backup"
    val subtitle = if (isExport) {
        "Choose a passphrase to encrypt your .setplay file with AES-256."
    } else {
        "Enter the passphrase used when this .setplay backup was created."
    }
    val primaryActionLabel = if (isExport) "Choose Save Location" else "Restore Vault"

    val dialogBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vault_backup_passphrase_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 13.sp,
                lineHeight = if (isTvEdition) 20.sp else 18.sp
            )

            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("Passphrase (min $minLen chars)") },
                singleLine = true,
                visualTransformation = if (showPassphrase) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (isExport) ImeAction.Next else ImeAction.Done
                ),
                trailingIcon = {
                    IconButton(onClick = { showPassphrase = !showPassphrase }) {
                        Icon(
                            imageVector = if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                            tint = TextSecondary
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = NeonCyan,
                    unfocusedLabelColor = TextSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_backup_passphrase_input")
            )

            if (isExport) {
                OutlinedTextField(
                    value = confirmPassphrase,
                    onValueChange = { confirmPassphrase = it },
                    label = { Text("Confirm Passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = NeonCyan,
                        unfocusedLabelColor = TextSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_backup_confirm_input")
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Restore Mode",
                        color = TextPrimary,
                        fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VaultRestoreModeChip(
                            label = "Merge",
                            selected = restoreMode == VaultRestoreMode.MERGE,
                            accent = NeonCyan,
                            isTvEdition = isTvEdition,
                            onClick = { restoreMode = VaultRestoreMode.MERGE },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vault_restore_mode_merge_chip")
                        )
                        VaultRestoreModeChip(
                            label = "Replace",
                            selected = restoreMode == VaultRestoreMode.REPLACE,
                            accent = LiveRed,
                            isTvEdition = isTvEdition,
                            onClick = { restoreMode = VaultRestoreMode.REPLACE },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vault_restore_mode_replace_chip")
                        )
                    }
                    if (restoreMode == VaultRestoreMode.REPLACE) {
                        Text(
                            text = "Warning: Replace clears existing XTREAM/M3U URL sources and followed clubs before restoring this backup.",
                            color = AmberGold,
                            fontSize = if (isTvEdition) 13.sp else 11.5.sp,
                            lineHeight = 16.sp
                        )
                    } else {
                        Text(
                            text = "Merge keeps your existing sources, favorites, and clubs while adding everything from the backup.",
                            color = TextMuted,
                            fontSize = if (isTvEdition) 13.sp else 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError,
                    color = LiveRed,
                    fontSize = if (isTvEdition) 13.sp else 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (isTvEdition) {
        val cancelFocusRequester = remember { FocusRequester() }
        TvModalHost(
            visible = true,
            title = title,
            subtitle = if (isExport) "Encrypted .setplay Export" else "Encrypted .setplay Restore",
            maxWidthDp = 560.dp,
            allowVerticalScroll = true,
            initialFocusRequester = cancelFocusRequester,
            modalTestTag = "tv_vault_backup_modal",
            onDismiss = onDismiss
        ) {
            dialogBody()
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = CinemaSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .height(48.dp)
                        .focusRequester(cancelFocusRequester)
                        .tvFocusableAction(
                            accentColor = AmberGold,
                            shape = RoundedCornerShape(12.dp),
                            onClick = onDismiss
                        )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = "Cancel",
                            color = TextPrimary,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = if (canSubmit) NeonCyan else CinemaSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .tvFocusableAction(
                            accentColor = AmberGold,
                            shape = RoundedCornerShape(12.dp),
                            onClick = { if (canSubmit) onConfirm(passphrase, restoreMode) }
                        )
                        .testTag("vault_backup_confirm_btn")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = primaryActionLabel,
                            color = if (canSubmit) Color.Black else TextMuted,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = CinemaSurface,
            title = {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = dialogBody,
            confirmButton = {
                Button(
                    onClick = { onConfirm(passphrase, restoreMode) },
                    enabled = canSubmit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCyan,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vault_backup_confirm_btn")
                ) {
                    Text(primaryActionLabel, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VaultRestoreModeChip(
    label: String,
    selected: Boolean,
    accent: Color,
    isTvEdition: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    val baseModifier = modifier
        .heightIn(min = 48.dp)
        .clip(shape)
        .then(
            if (isTvEdition) {
                Modifier.tvFocusableAction(
                    accentColor = AmberGold,
                    shape = shape,
                    onClick = onClick
                )
            } else {
                Modifier.clickable(onClick = onClick)
            }
        )

    Surface(
        color = if (selected) accent.copy(alpha = 0.18f) else CinemaSurfaceElevated,
        shape = shape,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else Color.White.copy(alpha = 0.18f)
        ),
        modifier = baseModifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = if (selected) accent else TextSecondary,
                fontSize = if (isTvEdition) TV_MIN_BODY_SP.sp else 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}



