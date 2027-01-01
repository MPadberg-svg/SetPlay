package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffCrimsonGlow
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffRowDivider
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.viewmodel.BeinChannelMatcherState
import com.example.util.StreamMetadataParser
import java.util.Locale

internal data class PhoneStreamDisplayMetadata(
    val displayTitle: String,
    val qualityTag: String?,
    val regionTag: String?,
    val secondaryMetadataLine: String?
)

/**
 * Pure, honest metadata builder for PHONE stream picker rows.
 * - Never invents quality, language, availability, or stream health.
 * - Avoids duplicating quality or provider/region tokens already visible in the sanitized title.
 */
internal fun buildPhoneStreamDisplayMetadata(
    rawStreamName: String,
    resolvedProviderName: String
): PhoneStreamDisplayMetadata {
    val displayTitle = sanitizeBroadcastChannelLabel(rawStreamName)
        .ifBlank { rawStreamName.trim() }
        .ifBlank { "Channel" }

    val titleLower = displayTitle.lowercase(Locale.ROOT)
    val rawQuality = buildHonestStreamQualityLabel(rawStreamName)
        .takeUnless { it.equals("Live Stream", ignoreCase = true) }

    val qualityAlreadyInTitle = when (rawQuality) {
        null -> true
        "4K UHD" -> titleLower.contains("4k") || titleLower.contains("uhd")
        "FHD 1080p" -> titleLower.contains("fhd") || titleLower.contains("1080")
        "HD" -> Regex("""\bhd\b""", RegexOption.IGNORE_CASE).containsMatchIn(displayTitle)
        "HEVC" -> Regex("""\b(?:hevc|h\.?265)\b""", RegexOption.IGNORE_CASE).containsMatchIn(displayTitle)
        else -> titleLower.contains(rawQuality.lowercase(Locale.ROOT))
    }
    val dedupedQuality = rawQuality?.takeUnless { qualityAlreadyInTitle }

    val rawRegion = StreamMetadataParser.extractRegionOrLangBadge(rawStreamName)
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val dedupedRegion = rawRegion?.takeUnless {
        Regex("""\b${Regex.escape(it)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(displayTitle)
    }

    val cleanProvider = resolvedProviderName.trim()
        .takeIf { it.isNotBlank() && !it.equals("TV TBA", ignoreCase = true) }
    val providerAlreadyInTitle = cleanProvider == null ||
        titleLower.contains(cleanProvider.lowercase(Locale.ROOT)) ||
        (cleanProvider.startsWith("beIN", ignoreCase = true) && titleLower.contains("bein"))

    val parts = buildList {
        if (!dedupedRegion.isNullOrBlank()) add(dedupedRegion)
        if (!dedupedQuality.isNullOrBlank()) add(dedupedQuality)
        if (!providerAlreadyInTitle && !cleanProvider.isNullOrBlank()) add(cleanProvider)
    }

    return PhoneStreamDisplayMetadata(
        displayTitle = displayTitle,
        qualityTag = dedupedQuality,
        regionTag = dedupedRegion,
        secondaryMetadataLine = parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneKickoffStreamPicker(
    state: BeinChannelMatcherState,
    activePlaylist: PlaylistEntity?,
    onPlayStreamOnce: (StreamEntity) -> Unit,
    onSaveAndPlayCatalogStream: (StreamEntity) -> Unit,
    onSelectMenaChannelOption: (String) -> Unit,
    onRetryLookup: () -> Unit,
    onConnectPlaylist: () -> Unit,
    onOpenFavoritesScreen: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = KickoffTurfSurface,
        contentColor = KickoffFloodlightWhite,
        dragHandle = { PhoneStreamPickerDragHandle() }
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            PhoneKickoffStreamPickerContent(
                state = state,
                activePlaylist = activePlaylist,
                onPlayStreamOnce = onPlayStreamOnce,
                onSaveAndPlayCatalogStream = onSaveAndPlayCatalogStream,
                onSelectMenaChannelOption = onSelectMenaChannelOption,
                onRetryLookup = onRetryLookup,
                onConnectPlaylist = onConnectPlaylist,
                onOpenFavoritesScreen = onOpenFavoritesScreen,
                onDismiss = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            )
        }
    }
}

@Composable
private fun PhoneStreamPickerDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(KickoffSlateMuted.copy(alpha = 0.55f))
        )
    }
}

@Composable
internal fun PhoneKickoffStreamPickerContent(
    state: BeinChannelMatcherState,
    activePlaylist: PlaylistEntity?,
    onPlayStreamOnce: (StreamEntity) -> Unit,
    onSaveAndPlayCatalogStream: (StreamEntity) -> Unit,
    onSelectMenaChannelOption: (String) -> Unit,
    onRetryLookup: () -> Unit,
    onConnectPlaylist: () -> Unit,
    onOpenFavoritesScreen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sanitizedChannelLabel = remember(state.resolvedChannelLabel) {
        sanitizeBroadcastChannelLabel(state.resolvedChannelLabel).ifBlank { "Channel" }
    }
    val hasActivePlaylist = state.hasActivePlaylist && activePlaylist != null
    val hasFavorites = state.favoriteMatchedStreams.isNotEmpty()
    val hasCatalogMatches = !hasFavorites && state.livePlaylistCandidates.isNotEmpty()
    val alternativeFavoriteChannel = remember(state.optionsAvailableInFavorites, state.resolvedChannelLabel) {
        state.optionsAvailableInFavorites.firstOrNull {
            !it.equals(state.resolvedChannelLabel, ignoreCase = true)
        }
    }

    val listTestTag = when {
        hasFavorites -> "favorite_matched_streams_list"
        hasCatalogMatches -> "catalog_candidate_streams_list"
        else -> "phone_stream_picker_body_list"
    }

    Column(
        modifier = modifier
            .background(KickoffTurfSurface)
            .navigationBarsPadding()
            .testTag("bein_channel_matcher_sheet")
    ) {
        // Header: Choose a stream + match identification + accessible >= 48dp Close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Choose a stream",
                    color = KickoffFloodlightWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val matchSubtitle = remember(state.match.homeTeamName, state.match.awayTeamName, state.match.tournamentName) {
                    val fixture = "${state.match.homeTeamName} vs ${state.match.awayTeamName}"
                    if (state.match.tournamentName.isNotBlank()) "$fixture • ${state.match.tournamentName}" else fixture
                }
                Text(
                    text = matchSubtitle,
                    color = KickoffMistSilver,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("phone_stream_picker_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close stream picker",
                    tint = KickoffMistSilver,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = KickoffRowDivider, thickness = 0.5.dp)

        // Single vertical LazyColumn prevents nested vertical-scroll conflicts across long lists & split-screen
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .testTag(listTestTag),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Horizontally scrollable broadcaster selector (keeps selected broadcaster visible, never clips labels)
            if (state.availableMenaChannelOptions.isNotEmpty()) {
                item(key = "broadcaster_selector") {
                    PhoneBroadcasterSelectorStrip(
                        options = state.availableMenaChannelOptions,
                        selectedChannelLabel = state.resolvedChannelLabel,
                        optionsAvailableInFavorites = state.optionsAvailableInFavorites,
                        onSelectOption = onSelectMenaChannelOption
                    )
                }
            }

            // 2. State-specific body
            when {
                state.isLoading -> {
                    item(key = "state_loading") {
                        PhoneStreamPickerLoadingCard(channelLabel = sanitizedChannelLabel)
                    }
                }

                !state.lookupErrorMessage.isNullOrBlank() -> {
                    item(key = "state_lookup_error") {
                        PhoneStreamPickerErrorCard(
                            errorMessage = state.lookupErrorMessage,
                            onRetry = onRetryLookup
                        )
                    }
                }

                !hasActivePlaylist -> {
                    item(key = "state_no_playlist") {
                        PhoneStreamPickerNoPlaylistCard(
                            channelLabel = sanitizedChannelLabel,
                            onConnectPlaylist = onConnectPlaylist,
                            onDismiss = onDismiss
                        )
                    }
                }

                hasFavorites -> {
                    item(key = "favorites_header") {
                        PhoneFavoritesSectionHeader(
                            count = state.favoriteMatchedStreams.size,
                            onPlayFirstFavorite = { onPlayStreamOnce(state.favoriteMatchedStreams.first()) }
                        )
                    }
                    itemsIndexed(
                        items = state.favoriteMatchedStreams,
                        key = { _, stream -> "fav_${stream.id}" }
                    ) { index, stream ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PhoneFavoriteStreamRow(
                                stream = stream,
                                resolvedChannelLabel = state.resolvedChannelLabel,
                                resolvedProviderName = state.resolvedProviderName,
                                onActivate = { onPlayStreamOnce(stream) }
                            )
                            if (index < state.favoriteMatchedStreams.lastIndex) {
                                HorizontalDivider(
                                    color = KickoffRowDivider,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }

                hasCatalogMatches -> {
                    if (alternativeFavoriteChannel != null) {
                        item(key = "alt_favorite_banner") {
                            PhoneAlternativeFavoriteBanner(
                                alternativeChannel = alternativeFavoriteChannel,
                                onSwitch = { onSelectMenaChannelOption(alternativeFavoriteChannel) }
                            )
                        }
                    }
                    if (!state.saveErrorMessage.isNullOrBlank()) {
                        item(key = "save_error_banner") {
                            PhoneSaveErrorBanner(message = state.saveErrorMessage)
                        }
                    }
                    item(key = "catalog_header") {
                        PhonePlaylistMatchesSectionHeader(
                            count = state.livePlaylistCandidates.size
                        )
                    }
                    item(key = "catalog_explanation") {
                        Surface(
                            color = KickoffCanopyElevated.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("phone_catalog_explanation_banner")
                        ) {
                            Text(
                                text = "Save & play adds this channel to Favorites for faster playback next time. Play once starts playback without changing Favorites.",
                                color = KickoffMistSilver,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    itemsIndexed(
                        items = state.livePlaylistCandidates,
                        key = { _, stream -> "cat_${stream.id}" }
                    ) { _, stream ->
                        PhoneCatalogStreamCard(
                            stream = stream,
                            resolvedChannelLabel = state.resolvedChannelLabel,
                            resolvedProviderName = state.resolvedProviderName,
                            isSavingThisStream = state.savingStreamId == stream.id,
                            isAnySaveInFlight = state.savingStreamId != null,
                            onPlayOnce = { onPlayStreamOnce(stream) },
                            onSaveAndPlay = { onSaveAndPlayCatalogStream(stream) }
                        )
                    }
                }

                else -> {
                    item(key = "state_empty") {
                        PhoneStreamPickerEmptyCard(
                            channelLabel = sanitizedChannelLabel,
                            alternativeFavoriteChannel = alternativeFavoriteChannel,
                            onSwitchToAlternativeFavorite = { alt -> onSelectMenaChannelOption(alt) },
                            onOpenFavoritesScreen = onOpenFavoritesScreen,
                            onDismiss = onDismiss
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneBroadcasterSelectorStrip(
    options: List<String>,
    selectedChannelLabel: String,
    optionsAvailableInFavorites: Set<String>,
    onSelectOption: (String) -> Unit
) {
    val rowState = rememberLazyListState()
    val selectedIndex = remember(options, selectedChannelLabel) {
        options.indexOfFirst { it.equals(selectedChannelLabel, ignoreCase = true) }.coerceAtLeast(0)
    }
    LaunchedEffect(selectedIndex, options.size) {
        if (options.isNotEmpty()) {
            rowState.animateScrollToItem(selectedIndex)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (options.size > 1) "BROADCASTERS (${options.size})" else "BROADCASTER",
                color = KickoffMistSilver,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            if (optionsAvailableInFavorites.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = KickoffTrophyGold,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Saved",
                        color = KickoffMistSilver,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_broadcaster_selector_row")
        ) {
            itemsIndexed(options, key = { idx, opt -> "${idx}_$opt" }) { index, optionLabel ->
                val cleanLabel = remember(optionLabel) {
                    sanitizeBroadcastChannelLabel(optionLabel).ifBlank { optionLabel }
                }
                val isSelected = optionLabel.equals(selectedChannelLabel, ignoreCase = true)
                val isSaved = optionsAvailableInFavorites.any { it.equals(optionLabel, ignoreCase = true) }
                val badgeStyle = remember(cleanLabel) { resolveBroadcastProviderBadgeStyle(cleanLabel) }
                val chipDesc = buildString {
                    append(cleanLabel)
                    if (isSaved) append(", saved in Favorites")
                    if (isSelected) append(", selected")
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        isSelected -> KickoffPitchEmerald
                        isSaved -> KickoffCanopyElevated
                        else -> KickoffPitchBlack.copy(alpha = 0.7f)
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.2.dp else 0.9.dp,
                        color = when {
                            isSelected -> KickoffPitchEmerald
                            isSaved -> KickoffEmeraldBorder
                            else -> KickoffRowDivider
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                            contentDescription = chipDesc
                        }
                        .clickable { onSelectOption(optionLabel) }
                        .testTag("phone_broadcaster_chip_$index")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) KickoffPitchBlack else badgeStyle.textColor)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = cleanLabel,
                            color = if (isSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected || isSaved) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (isSaved) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = if (isSelected) KickoffPitchBlack else KickoffTrophyGold,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneFavoritesSectionHeader(
    count: Int,
    onPlayFirstFavorite: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackHeader = maxWidth < 330.dp || fontScale >= 1.4f
        if (stackHeader) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhoneSectionTitleRow(
                    title = "Favorites",
                    count = count,
                    subtitle = null,
                    showStar = true
                )
                Button(
                    onClick = onPlayFirstFavorite,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KickoffPitchEmerald,
                        contentColor = KickoffPitchBlack
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("phone_play_first_favorite_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Play first favorite",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PhoneSectionTitleRow(
                        title = "Favorites",
                        count = count,
                        subtitle = null,
                        showStar = true
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = onPlayFirstFavorite,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KickoffPitchEmerald,
                        contentColor = KickoffPitchBlack
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("phone_play_first_favorite_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Play first favorite",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PhonePlaylistMatchesSectionHeader(count: Int) {
    PhoneSectionTitleRow(
        title = "Playlist matches",
        count = count,
        subtitle = "Not in Favorites",
        showStar = false
    )
}

@Composable
private fun PhoneSectionTitleRow(
    title: String,
    count: Int,
    subtitle: String?,
    showStar: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showStar) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = KickoffTrophyGold,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = title,
            color = KickoffFloodlightWhite,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Surface(
            color = KickoffCanopyElevated,
            shape = CircleShape,
            border = BorderStroke(0.7.dp, KickoffEmeraldBorder)
        ) {
            Text(
                text = count.toString(),
                color = KickoffPitchEmerald,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = KickoffMistSilver,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PhoneFavoriteStreamRow(
    stream: StreamEntity,
    resolvedChannelLabel: String,
    resolvedProviderName: String,
    onActivate: () -> Unit
) {
    val metadata = remember(stream.name, resolvedProviderName) {
        buildPhoneStreamDisplayMetadata(stream.name, resolvedProviderName)
    }
    val badgeStyle = remember(resolvedChannelLabel, metadata.displayTitle) {
        resolveBroadcastProviderBadgeStyle(resolvedChannelLabel.ifBlank { metadata.displayTitle })
    }
    val rowShape = RoundedCornerShape(14.dp)

    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.72f),
        shape = rowShape,
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(rowShape)
            .semantics {
                role = Role.Button
                contentDescription = "Play favorite stream ${metadata.displayTitle}"
            }
            .clickable(onClick = onActivate)
            .testTag("bein_matched_stream_${stream.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = badgeStyle.surfaceColor,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, badgeStyle.borderColor)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = badgeStyle.textColor,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = metadata.displayTitle,
                    color = KickoffFloodlightWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!metadata.secondaryMetadataLine.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metadata.secondaryMetadataLine,
                        color = KickoffMistSilver,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            // Purely decorative play indicator so the row exposes strictly one activation target
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(KickoffPitchEmerald)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = KickoffPitchBlack,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PhoneCatalogStreamCard(
    stream: StreamEntity,
    resolvedChannelLabel: String,
    resolvedProviderName: String,
    isSavingThisStream: Boolean,
    isAnySaveInFlight: Boolean,
    onPlayOnce: () -> Unit,
    onSaveAndPlay: () -> Unit
) {
    val metadata = remember(stream.name, resolvedProviderName) {
        buildPhoneStreamDisplayMetadata(stream.name, resolvedProviderName)
    }
    val badgeStyle = remember(resolvedChannelLabel, metadata.displayTitle) {
        resolveBroadcastProviderBadgeStyle(resolvedChannelLabel.ifBlank { metadata.displayTitle })
    }
    val fontScale = LocalDensity.current.fontScale

    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_candidate_stream_${stream.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeStyle.surfaceColor,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, badgeStyle.borderColor)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = badgeStyle.textColor,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metadata.displayTitle,
                        color = KickoffFloodlightWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!metadata.secondaryMetadataLine.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = metadata.secondaryMetadataLine,
                            color = KickoffMistSilver,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackActions = maxWidth < 300.dp || fontScale >= 1.35f
                if (stackActions) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PhoneCatalogSaveAndPlayButton(
                            streamId = stream.id,
                            isSavingThisStream = isSavingThisStream,
                            enabled = !isAnySaveInFlight,
                            onClick = onSaveAndPlay,
                            modifier = Modifier.fillMaxWidth()
                        )
                        PhoneCatalogPlayOnceButton(
                            streamId = stream.id,
                            enabled = !isAnySaveInFlight,
                            onClick = onPlayOnce,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PhoneCatalogPlayOnceButton(
                            streamId = stream.id,
                            enabled = !isAnySaveInFlight,
                            onClick = onPlayOnce,
                            modifier = Modifier.weight(1f)
                        )
                        PhoneCatalogSaveAndPlayButton(
                            streamId = stream.id,
                            isSavingThisStream = isSavingThisStream,
                            enabled = !isAnySaveInFlight,
                            onClick = onSaveAndPlay,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneCatalogPlayOnceButton(
    streamId: Long,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = KickoffGlassWell.copy(alpha = 0.7f),
            contentColor = KickoffFloodlightWhite,
            disabledContentColor = KickoffSlateMuted
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("phone_catalog_play_once_btn_$streamId")
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = "Play once",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PhoneCatalogSaveAndPlayButton(
    streamId: Long,
    isSavingThisStream: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = KickoffPitchEmerald,
            contentColor = KickoffPitchBlack,
            disabledContainerColor = KickoffPitchEmerald.copy(alpha = 0.45f),
            disabledContentColor = KickoffPitchBlack
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("phone_catalog_save_and_play_btn_$streamId")
    ) {
        if (isSavingThisStream) {
            CircularProgressIndicator(
                color = KickoffPitchBlack,
                strokeWidth = 2.dp,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Saving…",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.BookmarkAdd,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Save & play",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PhoneAlternativeFavoriteBanner(
    alternativeChannel: String,
    onSwitch: () -> Unit
) {
    val cleanAlt = remember(alternativeChannel) {
        sanitizeBroadcastChannelLabel(alternativeChannel).ifBlank { alternativeChannel }
    }
    Surface(
        color = KickoffCanopyElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KickoffPitchEmerald.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = KickoffTrophyGold,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "$cleanAlt is saved in your Favorites",
                    color = KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onSwitch,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, KickoffPitchEmerald),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = KickoffGlassWell,
                    contentColor = KickoffFloodlightWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("phone_alt_favorite_broadcaster_btn")
            ) {
                Text(
                    text = "Switch to $cleanAlt",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun PhoneSaveErrorBanner(message: String) {
    Surface(
        color = KickoffCrimsonGlow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, KickoffLiveCrimson.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_stream_picker_save_error")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = KickoffLiveCrimson,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                color = KickoffFloodlightWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun PhoneStreamPickerLoadingCard(channelLabel: String) {
    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.6f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_stream_picker_loading")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                color = KickoffPitchEmerald,
                strokeWidth = 2.6.dp,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Searching active playlist…",
                color = KickoffFloodlightWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Checking your Favorites and live channels for $channelLabel",
                color = KickoffMistSilver,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PhoneStreamPickerErrorCard(
    errorMessage: String,
    onRetry: () -> Unit
) {
    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.7f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KickoffLiveCrimson.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_stream_picker_error")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = KickoffLiveCrimson,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Couldn't search playlist",
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = errorMessage,
                color = KickoffMistSilver,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = KickoffPitchEmerald,
                    contentColor = KickoffPitchBlack
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("phone_stream_picker_retry_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Retry",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun PhoneStreamPickerNoPlaylistCard(
    channelLabel: String,
    onConnectPlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.7f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_stream_picker_no_playlist")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlaylistAdd,
                contentDescription = null,
                tint = KickoffPitchEmerald,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "No active playlist",
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Connect a playlist to match and play $channelLabel.",
                color = KickoffMistSilver,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center
            )
            PhoneResponsiveTwoButtonBar(
                primaryLabel = "Connect playlist",
                primaryTag = "bein_sheet_connect_playlist_btn",
                onPrimaryClick = onConnectPlaylist,
                secondaryLabel = "Close",
                secondaryTag = "missing_favorite_ok_btn",
                onSecondaryClick = onDismiss
            )
        }
    }
}

@Composable
private fun PhoneStreamPickerEmptyCard(
    channelLabel: String,
    alternativeFavoriteChannel: String?,
    onSwitchToAlternativeFavorite: (String) -> Unit,
    onOpenFavoritesScreen: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasAltFav = !alternativeFavoriteChannel.isNullOrBlank()
    val cleanAlt = remember(alternativeFavoriteChannel) {
        alternativeFavoriteChannel?.let { sanitizeBroadcastChannelLabel(it).ifBlank { it } }
    }

    Surface(
        color = KickoffCanopyElevated.copy(alpha = 0.7f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("add_channel_to_favorites_prompt_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .testTag(if (hasAltFav) "phone_stream_picker_alt_favorite_state" else "phone_stream_picker_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (hasAltFav) Icons.Rounded.Star else Icons.Rounded.SearchOff,
                contentDescription = null,
                tint = if (hasAltFav) KickoffTrophyGold else KickoffMistSilver,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "No matching streams for $channelLabel",
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (hasAltFav && cleanAlt != null) {
                    "$cleanAlt is already saved in your Favorites for this match."
                } else {
                    "No streams matching $channelLabel were found in your active playlist or Favorites."
                },
                color = KickoffMistSilver,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center
            )
            if (hasAltFav && alternativeFavoriteChannel != null && cleanAlt != null) {
                Button(
                    onClick = { onSwitchToAlternativeFavorite(alternativeFavoriteChannel) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KickoffPitchEmerald,
                        contentColor = KickoffPitchBlack
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("phone_alt_favorite_broadcaster_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Switch to $cleanAlt",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            PhoneResponsiveTwoButtonBar(
                primaryLabel = "Open Favorites",
                primaryTag = "phone_open_favorites_btn",
                onPrimaryClick = onOpenFavoritesScreen,
                secondaryLabel = "Close",
                secondaryTag = "missing_favorite_ok_btn",
                onSecondaryClick = onDismiss,
                primaryIsOutlined = hasAltFav
            )
        }
    }
}

@Composable
private fun PhoneResponsiveTwoButtonBar(
    primaryLabel: String,
    primaryTag: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    secondaryTag: String,
    onSecondaryClick: () -> Unit,
    primaryIsOutlined: Boolean = false
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stack = maxWidth < 300.dp || fontScale >= 1.35f
        val renderPrimary: @Composable (Modifier) -> Unit = { btnMod ->
            if (primaryIsOutlined) {
                OutlinedButton(
                    onClick = onPrimaryClick,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KickoffEmeraldBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = KickoffGlassWell.copy(alpha = 0.7f),
                        contentColor = KickoffFloodlightWhite
                    ),
                    modifier = btnMod
                        .heightIn(min = 48.dp)
                        .testTag(primaryTag)
                ) {
                    Text(text = primaryLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onPrimaryClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KickoffPitchEmerald,
                        contentColor = KickoffPitchBlack
                    ),
                    modifier = btnMod
                        .heightIn(min = 48.dp)
                        .testTag(primaryTag)
                ) {
                    Text(text = primaryLabel, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        val renderSecondary: @Composable (Modifier) -> Unit = { btnMod ->
            OutlinedButton(
                onClick = onSecondaryClick,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KickoffRowDivider),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = KickoffPitchBlack.copy(alpha = 0.6f),
                    contentColor = KickoffMistSilver
                ),
                modifier = btnMod
                    .heightIn(min = 48.dp)
                    .testTag(secondaryTag)
            ) {
                Text(text = secondaryLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (stack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                renderPrimary(Modifier.fillMaxWidth())
                renderSecondary(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                renderPrimary(Modifier.weight(1f))
                renderSecondary(Modifier.weight(1f))
            }
        }
    }
}
