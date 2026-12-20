package com.example.ui.parental

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PlaylistEntity
import com.example.ui.components.SetPlayPinInput
import com.example.ui.components.SetPlaySearchBar
import com.example.ui.components.TvModalHost
import com.example.ui.components.validateNewParentalPin
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CatchupGreen
import com.example.ui.theme.Champagne
import com.example.ui.theme.CinemaDarkBackground
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.CinemaSurfaceElevated
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.LiveRed
import com.example.ui.theme.MetalCharcoal
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.tvFocusRegion
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
import com.example.util.SecurityManager
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import java.security.MessageDigest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.json.JSONArray

/**
 * Pure JVM-testable PIN keypad action reducer for Android TV [TvNumericPinPad] (PH-20 Phase 5).
 * Accepts `"0"`..`"9"` (up to [maxLength]), `"BACK"` (drops last char), and `"CLEAR"` (empties).
 * Ignores any unrecognized action token.
 */
internal fun applyTvPinKeyAction(
    currentPin: String,
    action: String,
    maxLength: Int = 4
): String {
    val safeMax = maxLength.coerceAtLeast(0)
    return when {
        action == "CLEAR" -> ""
        action == "BACK" -> if (currentPin.isNotEmpty()) currentPin.dropLast(1) else currentPin
        action.length == 1 && action[0] in '0'..'9' -> {
            if (currentPin.length < safeMax) currentPin + action else currentPin
        }
        else -> currentPin
    }
}

internal fun isDefaultFactoryPinStored(storedPinOrHash: String?): Boolean {
    if (storedPinOrHash.isNullOrBlank() || storedPinOrHash == "0000") return true
    if (!storedPinOrHash.startsWith(SecurityManager.HASHED_PIN_PREFIX)) return false
    return runCatching {
        val parts = storedPinOrHash.removePrefix(SecurityManager.HASHED_PIN_PREFIX).split(":")
        if (parts.size != 2) return@runCatching false
        val salt = android.util.Base64.decode(parts[0], android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        val actual = md.digest("0000".toByteArray(Charsets.UTF_8))
        MessageDigest.isEqual(expected, actual)
    }.getOrDefault(false)
}

@Composable
fun ParentalControlsScreen(
    viewModel: MainViewModel,
    activePlaylist: PlaylistEntity?,
    modifier: Modifier = Modifier
) {
    val parentalSettings by viewModel.repository.parentalSettings.collectAsStateWithLifecycle(null)
    val isSessionUnlocked by viewModel.isParentalUnlockedThisSession.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val isTvEdition = EditionResolver.resolveEdition(LocalContext.current) == SetPlayEdition.TV

    val isGateLocked = parentalSettings?.isEnabled == true && !isSessionUnlocked

    var showPinDialog by remember { mutableStateOf(true) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    var showChangePinDialog by remember { mutableStateOf(false) }
    var selectedCategoryType by remember { mutableStateOf("LIVE") }
    var categorySearchQuery by remember { mutableStateOf("") }
    val isDefaultPin = remember(parentalSettings?.pin) {
        isDefaultFactoryPinStored(parentalSettings?.pin)
    }

    LaunchedEffect(parentalSettings?.isEnabled, isSessionUnlocked) {
        showPinDialog = parentalSettings?.isEnabled == true && !isSessionUnlocked
    }

    val categoriesFlow = remember(activePlaylist?.id, selectedCategoryType) {
        if (activePlaylist != null) {
            viewModel.repository.getCategories(activePlaylist.id, selectedCategoryType)
        } else {
            flowOf(emptyList())
        }
    }
    val categories by categoriesFlow.collectAsStateWithLifecycle(emptyList())
    val filteredCategories = remember(categories, categorySearchQuery) {
        val trimmed = categorySearchQuery.trim()
        if (trimmed.isEmpty()) {
            categories
        } else {
            categories.filter { cat ->
                val cleaned = StreamMetadataParser.cleanDisplayTitle(cat.categoryName).ifBlank { cat.categoryName }
                cat.categoryName.contains(trimmed, ignoreCase = true) ||
                    cleaned.contains(trimmed, ignoreCase = true)
            }
        }
    }

    val lockedCatIds = remember(parentalSettings?.lockedCategoriesJson) {
        try {
            val arr = JSONArray(parentalSettings?.lockedCategoriesJson ?: "[]")
            val list = mutableSetOf<String>()
            for (i in 0 until arr.length()) list.add(arr.getString(i))
            list
        } catch (_: Exception) {
            emptySet()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaDarkBackground)
            .padding(16.dp)
            .testTag("parental_screen")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            if (parentalSettings?.isEnabled == true) LiveRed.copy(alpha = 0.15f)
                            else AmberGold.copy(alpha = 0.15f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (parentalSettings?.isEnabled == true) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = null,
                        tint = if (parentalSettings?.isEnabled == true) LiveRed else AmberGold,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Parental Controls & PIN",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Lock sensitive categories and protect viewing with a 4-digit PIN",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            if (isGateLocked) {
                Surface(
                    color = LiveRed.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.8.dp, LiveRed.copy(alpha = 0.55f)),
                    modifier = Modifier.clickable { showPinDialog = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Session Locked",
                            tint = LiveRed,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "PIN REQUIRED",
                            color = PaleGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Master Enable Card
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = CinemaSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Enable Parental Lock",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isGateLocked) {
                            "Enter your 4-digit PIN to modify parental settings"
                        } else {
                            "Require PIN to view locked channels & adult categories"
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }

                Switch(
                    checked = parentalSettings?.isEnabled == true,
                    onCheckedChange = { isChecked ->
                        if (isGateLocked) {
                            showPinDialog = true
                        } else {
                            scope.launch {
                                if (isChecked) {
                                    viewModel.unlockParentalSession()
                                }
                                viewModel.repository.toggleParentalEnabled(isChecked)
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = NeonCyan,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = CinemaSurfaceElevated
                    ),
                    modifier = Modifier.testTag("parental_master_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Change PIN button
        Button(
            onClick = {
                if (isGateLocked) {
                    showPinDialog = true
                } else {
                    showChangePinDialog = true
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = CinemaSurfaceElevated, contentColor = TextPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("change_pin_button")
        ) {
            Icon(Icons.Default.Security, contentDescription = null, tint = AmberGold, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isDefaultPin) "Change PIN (Default: 0000)" else "Change 4-Digit PIN",
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Locked Categories (${lockedCatIds.size} Locked)",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Select Live TV, Movie, or Series categories that require PIN authentication",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3-Tab Category Type Filter Strip (Live TV, Movies, Series)
        val categoryTabs = listOf(
            Triple("LIVE", "Live TV", Icons.Default.LiveTv),
            Triple("MOVIE", "Movies", Icons.Default.Movie),
            Triple("SERIES", "Series", Icons.Default.VideoLibrary)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categoryTabs.forEach { (typeKey, label, icon) ->
                val isSelected = selectedCategoryType == typeKey
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedCategoryType = typeKey },
                    label = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberGold.copy(alpha = 0.22f),
                        selectedLabelColor = PaleGold,
                        selectedLeadingIconColor = AmberGold,
                        containerColor = CinemaSurface,
                        labelColor = TextSecondary,
                        iconColor = TextMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = CinemaSurfaceElevated,
                        selectedBorderColor = AmberGold
                    ),
                    modifier = Modifier.testTag("parental_tab_${typeKey.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        SetPlaySearchBar(
            query = categorySearchQuery,
            onQueryChange = { categorySearchQuery = it },
            placeholder = "Search categories...",
            accentColor = AmberGold,
            modifier = Modifier.testTag("parental_category_search_input")
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            contentPadding = PaddingValues(
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("categories_lock_list")
        ) {
            items(filteredCategories, key = { "${selectedCategoryType}_${it.categoryId}" }) { cat ->
                val isLocked = lockedCatIds.contains(cat.categoryId) || cat.isLocked
                val cleanCategoryTitle = remember(cat.categoryName) {
                    StreamMetadataParser.cleanDisplayTitle(cat.categoryName).ifBlank { cat.categoryName }
                }
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (isGateLocked) {
                                showPinDialog = true
                            } else if (activePlaylist != null) {
                                scope.launch {
                                    viewModel.repository.setCategoryLocked(
                                        activePlaylist.id,
                                        cat.categoryId,
                                        !isLocked
                                    )
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = cleanCategoryTitle,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )

                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isLocked) "Locked" else "Unlocked",
                            tint = if (isLocked) LiveRed else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    // PIN Verification Gate Dialog whenever Parental Controls are enabled and session is not unlocked
    if (parentalSettings?.isEnabled == true && !isSessionUnlocked) {
        val submitPinVerification: () -> Unit = {
            scope.launch {
                val lockoutSec = SecurityManager.getPinLockoutRemainingSeconds()
                if (lockoutSec > 0) {
                    pinError = "Too many failed attempts. Try again in ${lockoutSec}s."
                    return@launch
                }
                if (viewModel.repository.verifyParentalPin(pinInput)) {
                    viewModel.unlockParentalSession()
                    showPinDialog = false
                    pinInput = ""
                    pinError = null
                } else {
                    val newLockout = SecurityManager.getPinLockoutRemainingSeconds()
                    pinError = if (newLockout > 0) {
                        "PIN locked for ${newLockout}s due to repeated failures."
                    } else {
                        "Incorrect PIN. Try again."
                    }
                }
            }
        }

        if (isTvEdition) {
            TvModalHost(
                visible = true,
                title = "Verify Parental PIN",
                subtitle = "Enter your 4-digit Parental PIN (Default: 0000)",
                maxWidthDp = 520.dp,
                allowVerticalScroll = false,
                modalTestTag = "tv_parental_verify_modal",
                onDismiss = {
                    pinInput = ""
                    pinError = null
                }
            ) {
                TvNumericPinPad(
                    pin = pinInput,
                    onPinChange = { updated ->
                        pinInput = updated
                        pinError = null
                    },
                    errorMessage = pinError,
                    accentColor = AmberGold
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
                        border = BorderStroke(1.dp, Champagne.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    pinInput = ""
                                    pinError = null
                                }
                            )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Text("Clear", color = Champagne, fontSize = TV_MIN_BODY_SP.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = PaleGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = submitPinVerification
                            )
                            .testTag("pin_submit_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp)
                        ) {
                            Text(
                                text = "Unlock Settings",
                                color = DarkGraphite,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        } else {
            AlertDialog(
                onDismissRequest = {
                    pinInput = ""
                    pinError = null
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AmberGold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verify Parental PIN", color = PaleGold, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Column {
                        Text(
                            "Enter your 4-digit Parental PIN to unlock settings and manage locked categories (Default: 0000):",
                            color = Champagne,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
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
                },
                confirmButton = {
                    Button(
                        onClick = submitPinVerification,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberGold,
                            contentColor = DarkGraphite
                        ),
                        modifier = Modifier.testTag("pin_submit_button")
                    ) {
                        Text("Unlock Settings", color = DarkGraphite, fontWeight = FontWeight.ExtraBold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            pinInput = ""
                            pinError = null
                        }
                    ) {
                        Text("Clear", color = Champagne)
                    }
                },
                containerColor = MetalCharcoal
            )
        }
    }

    // Change PIN Dialog
    if (showChangePinDialog && !isGateLocked) {
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var pinValidationError by remember { mutableStateOf<String?>(null) }
        var tvConfirmStep by remember { mutableStateOf(false) }

        if (isTvEdition) {
            TvModalHost(
                visible = true,
                title = if (tvConfirmStep) "Confirm 4-Digit PIN" else "Set New 4-Digit PIN",
                subtitle = if (tvConfirmStep) {
                    "Re-enter your 4-digit PIN to confirm"
                } else {
                    "Use D-Pad or numeric remote keys"
                },
                maxWidthDp = 520.dp,
                allowVerticalScroll = false,
                modalTestTag = "tv_parental_change_pin_modal",
                onDismiss = { showChangePinDialog = false }
            ) {
                TvNumericPinPad(
                    pin = if (tvConfirmStep) confirmPin else newPin,
                    onPinChange = { updated ->
                        pinValidationError = null
                        if (tvConfirmStep) {
                            confirmPin = updated
                        } else {
                            newPin = updated
                        }
                    },
                    errorMessage = pinValidationError,
                    accentColor = AmberGold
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
                        border = BorderStroke(1.dp, Champagne.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    if (tvConfirmStep) {
                                        tvConfirmStep = false
                                        confirmPin = ""
                                        pinValidationError = null
                                    } else {
                                        showChangePinDialog = false
                                    }
                                }
                            )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Text(
                                text = if (tvConfirmStep) "Back" else "Cancel",
                                color = TextSecondary,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        color = AmberGold,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusableAction(
                                accentColor = PaleGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    if (!tvConfirmStep) {
                                        if (newPin.length != 4 || !newPin.all(Char::isDigit)) {
                                            pinValidationError = "Enter a 4-digit PIN"
                                        } else {
                                            pinValidationError = null
                                            tvConfirmStep = true
                                        }
                                    } else {
                                        val validationError = validateNewParentalPin(newPin, confirmPin)
                                        if (validationError != null) {
                                            pinValidationError = validationError
                                        } else {
                                            scope.launch {
                                                viewModel.repository.updateParentalPin(newPin)
                                                showChangePinDialog = false
                                            }
                                        }
                                    }
                                }
                            )
                            .testTag("save_new_pin_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 22.dp)
                        ) {
                            Text(
                                text = if (!tvConfirmStep) "Next" else "Save PIN",
                                color = DarkGraphite,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        } else {
            AlertDialog(
                onDismissRequest = { showChangePinDialog = false },
                title = {
                    Text(
                        text = "Set New 4-Digit PIN",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SetPlayPinInput(
                            pin = newPin,
                            onPinChange = {
                                newPin = it
                                pinValidationError = null
                            },
                            label = "New 4-Digit PIN",
                            modifier = Modifier.testTag("new_pin_input")
                        )
                        SetPlayPinInput(
                            pin = confirmPin,
                            onPinChange = {
                                confirmPin = it
                                pinValidationError = null
                            },
                            label = "Confirm 4-Digit PIN",
                            modifier = Modifier.testTag("confirm_pin_input")
                        )
                        if (!pinValidationError.isNullOrBlank()) {
                            Text(
                                text = pinValidationError!!,
                                color = LiveRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val validationError = validateNewParentalPin(newPin, confirmPin)
                            if (validationError != null) {
                                pinValidationError = validationError
                            } else {
                                scope.launch {
                                    viewModel.repository.updateParentalPin(newPin)
                                    showChangePinDialog = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = DarkGraphite),
                        modifier = Modifier.testTag("save_new_pin_btn")
                    ) {
                        Text(
                            text = "Save PIN",
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePinDialog = false }) {
                        Text("Cancel", color = TextSecondary)
                    }
                },
                containerColor = CinemaSurface
            )
        }
    }
    }
}

/**
 * Reusable D-Pad-native 3x4 Numeric PIN Keypad for Android TV (ADR-008 / PH-20 Phase 5).
 * Lets TV users enter 4-digit parental PINs with 4 D-pad clicks or physical remote numeric keys
 * without opening the full IME keyboard.
 */
@Composable
fun TvNumericPinPad(
    pin: String,
    onPinChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxLength: Int = 4,
    errorMessage: String? = null,
    accentColor: Color = AmberGold,
    onPinComplete: ((String) -> Unit)? = null
) {
    val padFocusRequester = remember { FocusRequester() }
    val rows = remember {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLEAR", "0", "BACK")
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusRegion(padFocusRequester)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val remoteAction = when (keyEvent.key) {
                        Key.Zero, Key.NumPad0 -> "0"
                        Key.One, Key.NumPad1 -> "1"
                        Key.Two, Key.NumPad2 -> "2"
                        Key.Three, Key.NumPad3 -> "3"
                        Key.Four, Key.NumPad4 -> "4"
                        Key.Five, Key.NumPad5 -> "5"
                        Key.Six, Key.NumPad6 -> "6"
                        Key.Seven, Key.NumPad7 -> "7"
                        Key.Eight, Key.NumPad8 -> "8"
                        Key.Nine, Key.NumPad9 -> "9"
                        Key.Backspace, Key.Delete -> "BACK"
                        else -> null
                    }
                    if (remoteAction != null) {
                        val updated = applyTvPinKeyAction(pin, remoteAction, maxLength)
                        if (updated != pin) {
                            onPinChange(updated)
                            if (remoteAction != "BACK" && updated.length == maxLength) {
                                onPinComplete?.invoke(updated)
                            }
                        }
                        true
                    } else {
                        false
                    }
                }
            }
            .testTag("tv_numeric_pin_pad"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 4-Slot PIN Indicator Dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(vertical = 4.dp)
                .testTag("tv_pin_indicator_row")
        ) {
            repeat(maxLength) { idx ->
                val filled = idx < pin.length
                Surface(
                    color = if (filled) accentColor.copy(alpha = 0.22f) else DarkGraphite,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (filled) 1.5.dp else 1.dp,
                        color = when {
                            errorMessage != null -> LiveRed
                            filled -> accentColor
                            else -> Champagne.copy(alpha = 0.35f)
                        }
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = if (filled) "●" else "•",
                            color = if (filled) accentColor else TextMuted.copy(alpha = 0.45f),
                            fontSize = if (filled) 20.sp else 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                color = LiveRed,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("tv_pin_error_text")
            )
        }

        // 3x4 D-Pad Keypad Grid
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowKeys.forEach { key ->
                    val isClear = key == "CLEAR"
                    val isBack = key == "BACK"
                    val displayLabel = when {
                        isClear -> "Clear"
                        isBack -> "⌫"
                        else -> key
                    }
                    val tagSuffix = when {
                        isClear -> "clear"
                        isBack -> "backspace"
                        else -> key
                    }
                    val keyShape = RoundedCornerShape(10.dp)

                    Surface(
                        color = if (isClear || isBack) CinemaSurfaceElevated else DarkGraphite,
                        shape = keyShape,
                        border = BorderStroke(1.dp, Champagne.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(keyShape)
                            .tvFocusableControl(
                                accentColor = accentColor,
                                shape = keyShape,
                                focusedScale = 1.05f,
                                onClick = {
                                    val updated = applyTvPinKeyAction(pin, key, maxLength)
                                    if (updated != pin) {
                                        onPinChange(updated)
                                        if (!isClear && !isBack && updated.length == maxLength) {
                                            onPinComplete?.invoke(updated)
                                        }
                                    }
                                }
                            )
                            .testTag("tv_pin_key_$tagSuffix")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = displayLabel,
                                color = if (isClear || isBack) Champagne else PaleGold,
                                fontSize = if (isClear) TV_MIN_BODY_SP.sp else 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
