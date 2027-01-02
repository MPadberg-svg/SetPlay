package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffCrimsonGlow
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusableAction
import com.example.ui.viewmodel.BeinChannelMatcherState
import kotlinx.coroutines.launch
import java.util.Locale

internal fun resolveTvStreamActionLayoutStacked(
    availableWidthDp: Dp,
    fontScale: Float
): Boolean = availableWidthDp < 360.dp || fontScale >= 1.55f

internal fun resolveTvStreamPickerFocusStreamId(
    preferredStreamId: Long?,
    visibleStreamIds: List<Long>
): Long? {
    if (preferredStreamId != null && preferredStreamId in visibleStreamIds) {
        return preferredStreamId
    }
    return visibleStreamIds.firstOrNull()
}

internal fun buildTvStreamPickerSubtitle(
    sanitizedChannelLabel: String,
    resolvedProviderName: String,
    tournamentName: String
): String {
    val parts = buildList {
        if (sanitizedChannelLabel.isNotBlank() && !sanitizedChannelLabel.equals("TV TBA", ignoreCase = true)) {
            add(sanitizedChannelLabel)
        }
        val cleanProvider = resolvedProviderName.trim()
        val providerAlreadyShown = cleanProvider.isBlank() ||
            sanitizedChannelLabel.contains(cleanProvider, ignoreCase = true) ||
            (cleanProvider.startsWith("beIN", ignoreCase = true) &&
                sanitizedChannelLabel.contains("bein", ignoreCase = true))
        if (!providerAlreadyShown) {
            add(cleanProvider)
        }
        if (tournamentName.isNotBlank()) {
            add(tournamentName.trim())
        }
    }
    return parts.joinToString(" • ").ifBlank { "Choose a live stream" }
}

/**
 * TV-exclusive stream selection experience built on [TvRightSideDrawer].
 * - Single vertical [LazyColumn] (`enableVerticalScroll = false` on drawer) — zero nested scroll.
 * - Explicit playback actions:
 *   - Favorites: 1 primary playback action per row (`Play once`, never mutates Favorites).
 *   - Catalog matches: 2 independent sibling focus targets (`Play once` default + `Save & play`).
 * - Deterministic D-pad navigation, RTL mirroring, focus continuity by stream identity, and
 *   coordinated dismissal with PR-129 focus restoration (`restoreFocusRequester = null` from parent).
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun TvKickoffStreamPicker(
    state: BeinChannelMatcherState,
    activePlaylist: PlaylistEntity?,
    onPlayStreamOnce: (StreamEntity) -> Unit,
    onSaveAndPlayCatalogStream: (StreamEntity) -> Unit,
    onSelectMenaChannelOption: (String) -> Unit,
    onRetryLookup: () -> Unit,
    onConnectPlaylist: () -> Unit,
    onOpenFavoritesScreen: () -> Unit,
    onDismiss: () -> Unit,
    restoreFocusRequester: FocusRequester? = null
) {
    val sanitizedChannelLabel = remember(state.resolvedChannelLabel) {
        sanitizeBroadcastChannelLabel(state.resolvedChannelLabel).ifBlank { "Channel" }
    }
    val drawerSubtitle = remember(sanitizedChannelLabel, state.resolvedProviderName, state.match.tournamentName) {
        buildTvStreamPickerSubtitle(
            sanitizedChannelLabel = sanitizedChannelLabel,
            resolvedProviderName = state.resolvedProviderName,
            tournamentName = state.match.tournamentName
        )
    }

    val hasActivePlaylist = state.hasActivePlaylist && activePlaylist != null
    val hasFavorites = hasActivePlaylist && !state.isLoading && state.lookupErrorMessage.isNullOrBlank() &&
        state.favoriteMatchedStreams.isNotEmpty()
    val hasCatalogMatches = hasActivePlaylist && !state.isLoading && state.lookupErrorMessage.isNullOrBlank() &&
        !hasFavorites && state.livePlaylistCandidates.isNotEmpty()
    val activeStreams = remember(hasFavorites, hasCatalogMatches, state.favoriteMatchedStreams, state.livePlaylistCandidates) {
        when {
            hasFavorites -> state.favoriteMatchedStreams
            hasCatalogMatches -> state.livePlaylistCandidates
            else -> emptyList()
        }
    }
    val visibleStreamIds = remember(activeStreams) { activeStreams.map { it.id } }
    val alternativeFavoriteChannel = remember(state.optionsAvailableInFavorites, state.resolvedChannelLabel) {
        state.optionsAvailableInFavorites.firstOrNull {
            !it.equals(state.resolvedChannelLabel, ignoreCase = true)
        }
    }

    val listState = rememberLazyListState()
    val playFocusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val saveFocusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val connectPlaylistRequester = remember { FocusRequester() }
    val retryLookupRequester = remember { FocusRequester() }
    val altFavoriteRequester = remember { FocusRequester() }
    val emptyRetryRequester = remember { FocusRequester() }

    var lastFocusedStreamId by remember { mutableStateOf<Long?>(null) }
    var lastFocusedActionWasSave by remember { mutableStateOf(false) }

    // Synchronous local guard preventing duplicate rapid-OK dispatch before ViewModel recomposes.
    var localDispatchLocked by remember(
        state.requestSessionId,
        state.match.matchId,
        state.resolvedChannelLabel,
        state.isLoading,
        state.savingStreamId,
        state.saveErrorMessage,
        state.lookupErrorMessage,
        hasActivePlaylist
    ) { mutableStateOf(false) }

    val isActionBlocked = state.isLoading || state.savingStreamId != null || localDispatchLocked

    LaunchedEffect(visibleStreamIds) {
        val activeSet = visibleStreamIds.toSet()
        playFocusRequesters.keys.retainAll(activeSet)
        saveFocusRequesters.keys.retainAll(activeSet)
    }

    val initialTargetRequester: FocusRequester? = when {
        visibleStreamIds.isNotEmpty() -> {
            val targetId = resolveTvStreamPickerFocusStreamId(lastFocusedStreamId, visibleStreamIds)
            targetId?.let { id -> playFocusRequesters.getOrPut(id) { FocusRequester() } }
        }
        !hasActivePlaylist -> connectPlaylistRequester
        !state.lookupErrorMessage.isNullOrBlank() -> retryLookupRequester
        !state.isLoading && alternativeFavoriteChannel != null -> altFavoriteRequester
        !state.isLoading -> emptyRetryRequester
        else -> null
    }

    LaunchedEffect(
        visibleStreamIds,
        state.isLoading,
        state.lookupErrorMessage,
        hasActivePlaylist,
        alternativeFavoriteChannel,
        hasFavorites
    ) {
        if (state.isLoading) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        when {
            visibleStreamIds.isNotEmpty() -> {
                val targetId = resolveTvStreamPickerFocusStreamId(lastFocusedStreamId, visibleStreamIds)
                    ?: return@LaunchedEffect
                lastFocusedStreamId = targetId
                val streamIndex = visibleStreamIds.indexOf(targetId)
                if (streamIndex >= 0) {
                    runCatching { listState.scrollToItem(streamIndex) }
                }
                withFrameNanos { }
                val requester = if (lastFocusedActionWasSave && !hasFavorites) {
                    saveFocusRequesters[targetId] ?: playFocusRequesters[targetId]
                } else {
                    playFocusRequesters[targetId]
                }
                runCatching { requester?.requestFocus() }
            }
            !hasActivePlaylist -> runCatching { connectPlaylistRequester.requestFocus() }
            !state.lookupErrorMessage.isNullOrBlank() -> runCatching { retryLookupRequester.requestFocus() }
            alternativeFavoriteChannel != null -> runCatching { altFavoriteRequester.requestFocus() }
            else -> runCatching { emptyRetryRequester.requestFocus() }
        }
    }

    val isReducedMotion = LocalReducedMotion.current
    val listTestTag = when {
        hasFavorites -> "favorite_matched_streams_list"
        hasCatalogMatches -> "catalog_candidate_streams_list"
        else -> "tv_stream_picker_state_list"
    }

    TvRightSideDrawer(
        visible = true,
        title = "${state.match.homeTeamName} vs ${state.match.awayTeamName}",
        subtitle = drawerSubtitle,
        widthDp = 520.dp,
        initialFocusRequester = initialTargetRequester,
        restoreFocusRequester = restoreFocusRequester,
        enableVerticalScroll = false,
        onDismiss = onDismiss
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("bein_channel_matcher_sheet")
        ) {
            val useStackedActions = resolveTvStreamActionLayoutStacked(
                availableWidthDp = maxWidth,
                fontScale = LocalDensity.current.fontScale
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Broadcaster selector strip (distinct selected state vs keyboard focus state)
                if (state.availableMenaChannelOptions.size > 1) {
                    TvBroadcasterSelectorStrip(
                        options = state.availableMenaChannelOptions,
                        selectedChannelLabel = state.resolvedChannelLabel,
                        favoriteOptions = state.optionsAvailableInFavorites,
                        isReducedMotion = isReducedMotion,
                        onSelectOption = { option ->
                            localDispatchLocked = false
                            lastFocusedStreamId = null
                            lastFocusedActionWasSave = false
                            onSelectMenaChannelOption(option)
                        }
                    )
                }

                // Single vertical LazyColumn for all operational states (no nested vertical scrolling)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag(listTestTag),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when {
                        state.isLoading -> {
                            item(key = "tv_loading") {
                                TvStreamPickerLoadingCard(channelLabel = sanitizedChannelLabel)
                            }
                        }

                        !hasActivePlaylist -> {
                            item(key = "tv_no_playlist") {
                                TvStreamPickerMissingPlaylistCard(
                                    connectRequester = connectPlaylistRequester,
                                    isReducedMotion = isReducedMotion,
                                    onConnectPlaylist = onConnectPlaylist
                                )
                            }
                        }

                        !state.lookupErrorMessage.isNullOrBlank() -> {
                            item(key = "tv_lookup_error") {
                                TvStreamPickerErrorCard(
                                    errorMessage = state.lookupErrorMessage,
                                    retryRequester = retryLookupRequester,
                                    isReducedMotion = isReducedMotion,
                                    onRetry = {
                                        localDispatchLocked = false
                                        onRetryLookup()
                                    }
                                )
                            }
                        }

                        hasFavorites -> {
                            item(key = "tv_fav_header") {
                                TvStreamSectionHeader(
                                    title = "Favorites",
                                    count = state.favoriteMatchedStreams.size,
                                    accentEmerald = true
                                )
                            }
                            itemsIndexed(
                                items = state.favoriteMatchedStreams,
                                key = { _, s -> "fav_${s.id}" }
                            ) { index, stream ->
                                val rowReq = playFocusRequesters.getOrPut(stream.id) { FocusRequester() }
                                val prevReq = if (index > 0) {
                                    playFocusRequesters.getOrPut(state.favoriteMatchedStreams[index - 1].id) { FocusRequester() }
                                } else null
                                val nextReq = if (index < state.favoriteMatchedStreams.lastIndex) {
                                    playFocusRequesters.getOrPut(state.favoriteMatchedStreams[index + 1].id) { FocusRequester() }
                                } else null

                                TvFavoriteStreamRow(
                                    stream = stream,
                                    resolvedProviderName = state.resolvedProviderName,
                                    focusRequester = rowReq,
                                    upRequester = prevReq,
                                    downRequester = nextReq,
                                    isReducedMotion = isReducedMotion,
                                    isActionBlocked = isActionBlocked,
                                    onFocused = {
                                        lastFocusedStreamId = stream.id
                                        lastFocusedActionWasSave = false
                                    },
                                    onPlayOnce = {
                                        if (!isActionBlocked) {
                                            localDispatchLocked = true
                                            onPlayStreamOnce(stream)
                                        }
                                    }
                                )
                            }
                        }

                        hasCatalogMatches -> {
                            item(key = "tv_cat_header") {
                                TvStreamSectionHeader(
                                    title = "Playlist Catalog",
                                    count = state.livePlaylistCandidates.size,
                                    accentEmerald = false
                                )
                            }
                            if (!state.saveErrorMessage.isNullOrBlank()) {
                                item(key = "tv_save_error_banner") {
                                    TvSaveErrorBanner(message = state.saveErrorMessage)
                                }
                            }
                            itemsIndexed(
                                items = state.livePlaylistCandidates,
                                key = { _, s -> "cat_${s.id}" }
                            ) { index, stream ->
                                val playReq = playFocusRequesters.getOrPut(stream.id) { FocusRequester() }
                                val saveReq = saveFocusRequesters.getOrPut(stream.id) { FocusRequester() }
                                val prevId = if (index > 0) state.livePlaylistCandidates[index - 1].id else null
                                val nextId = if (index < state.livePlaylistCandidates.lastIndex) state.livePlaylistCandidates[index + 1].id else null
                                val prevPlayReq = prevId?.let { playFocusRequesters.getOrPut(it) { FocusRequester() } }
                                val prevSaveReq = prevId?.let { saveFocusRequesters.getOrPut(it) { FocusRequester() } }
                                val nextPlayReq = nextId?.let { playFocusRequesters.getOrPut(it) { FocusRequester() } }
                                val nextSaveReq = nextId?.let { saveFocusRequesters.getOrPut(it) { FocusRequester() } }

                                TvCatalogStreamCard(
                                    stream = stream,
                                    resolvedProviderName = state.resolvedProviderName,
                                    useStackedActions = useStackedActions,
                                    isSavingThisStream = state.savingStreamId == stream.id,
                                    isActionBlocked = isActionBlocked,
                                    isReducedMotion = isReducedMotion,
                                    playRequester = playReq,
                                    saveRequester = saveReq,
                                    prevPlayRequester = prevPlayReq,
                                    prevSaveRequester = prevSaveReq,
                                    nextPlayRequester = nextPlayReq,
                                    nextSaveRequester = nextSaveReq,
                                    onPlayFocused = {
                                        lastFocusedStreamId = stream.id
                                        lastFocusedActionWasSave = false
                                    },
                                    onSaveFocused = {
                                        lastFocusedStreamId = stream.id
                                        lastFocusedActionWasSave = true
                                    },
                                    onPlayOnce = {
                                        if (!isActionBlocked) {
                                            localDispatchLocked = true
                                            onPlayStreamOnce(stream)
                                        }
                                    },
                                    onSaveAndPlay = {
                                        if (!isActionBlocked) {
                                            localDispatchLocked = true
                                            onSaveAndPlayCatalogStream(stream)
                                        }
                                    }
                                )
                            }
                        }

                        else -> {
                            item(key = "tv_empty_matches") {
                                TvStreamPickerEmptyCard(
                                    channelLabel = sanitizedChannelLabel,
                                    alternativeFavoriteChannel = alternativeFavoriteChannel,
                                    altFavoriteRequester = altFavoriteRequester,
                                    retryRequester = emptyRetryRequester,
                                    isReducedMotion = isReducedMotion,
                                    onSelectAlternativeFavorite = { alt ->
                                        localDispatchLocked = false
                                        lastFocusedStreamId = null
                                        onSelectMenaChannelOption(alt)
                                    },
                                    onRetry = {
                                        localDispatchLocked = false
                                        onRetryLookup()
                                    },
                                    onOpenFavorites = onOpenFavoritesScreen
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvBroadcasterSelectorStrip(
    options: List<String>,
    selectedChannelLabel: String,
    favoriteOptions: Set<String>,
    isReducedMotion: Boolean,
    onSelectOption: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "BROADCASTERS",
            color = KickoffMistSilver,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer()
                .testTag("tv_matcher_broadcaster_strip"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp, horizontal = 2.dp)
        ) {
            itemsIndexed(options, key = { idx, label -> "bc_${idx}_${label.lowercase(Locale.ROOT)}" }) { index, optionLabel ->
                val cleanOption = sanitizeBroadcastChannelLabel(optionLabel).ifBlank { optionLabel }
                val isSelected = optionLabel.equals(selectedChannelLabel, ignoreCase = true)
                val isSavedInFavs = favoriteOptions.any { it.equals(optionLabel, ignoreCase = true) }
                var isChipFocused by remember(optionLabel) { mutableStateOf(false) }

                Surface(
                    color = when {
                        isSelected && isChipFocused -> KickoffStadiumForest
                        isSelected -> KickoffPitchEmerald.copy(alpha = 0.22f)
                        isChipFocused -> KickoffCanopyElevated
                        else -> KickoffTurfSurface
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isChipFocused) 2.dp else if (isSelected) 1.3.dp else 0.9.dp,
                        color = when {
                            isChipFocused -> KickoffFloodlightVolt
                            isSelected -> KickoffPitchEmerald
                            else -> KickoffEmeraldBorder
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .onFocusChanged { isChipFocused = it.isFocused }
                        .tvFocusableAction(
                            accentColor = KickoffFloodlightVolt,
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = if (isReducedMotion) 1f else 1.03f,
                            onClick = { onSelectOption(optionLabel) }
                        )
                        .semantics {
                            selected = isSelected
                            contentDescription = "$cleanOption${if (isSavedInFavs) ", in Favorites" else ""}${if (isSelected) ", selected" else ""}"
                        }
                        .testTag("tv_broadcaster_chip_$index")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (isSavedInFavs) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = KickoffTrophyGold,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = cleanOption,
                                color = when {
                                    isSelected -> KickoffPitchEmerald
                                    isChipFocused -> KickoffFloodlightVolt
                                    else -> KickoffFloodlightWhite
                                },
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected || isChipFocused) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (isSelected) 0.7f else 0f)
                                .height(if (isSelected) 2.5.dp else 0.dp)
                                .background(KickoffPitchEmerald)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvStreamSectionHeader(
    title: String,
    count: Int,
    accentEmerald: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (accentEmerald) Icons.Default.Verified else Icons.Default.LiveTv,
                contentDescription = null,
                tint = if (accentEmerald) KickoffPitchEmerald else KickoffMistSilver,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                color = KickoffFloodlightWhite,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Surface(
            color = if (accentEmerald) KickoffPitchEmerald.copy(alpha = 0.16f) else KickoffGlassWell,
            shape = RoundedCornerShape(50),
            border = BorderStroke(0.8.dp, if (accentEmerald) KickoffPitchEmerald else KickoffEmeraldBorder)
        ) {
            Text(
                text = "$count",
                color = if (accentEmerald) KickoffPitchEmerald else KickoffMistSilver,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                style = TabularNumeralTextStyle,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvFavoriteStreamRow(
    stream: StreamEntity,
    resolvedProviderName: String,
    focusRequester: FocusRequester,
    upRequester: FocusRequester?,
    downRequester: FocusRequester?,
    isReducedMotion: Boolean,
    isActionBlocked: Boolean,
    onFocused: () -> Unit,
    onPlayOnce: () -> Unit
) {
    val metadata = remember(stream.name, resolvedProviderName) {
        buildPhoneStreamDisplayMetadata(stream.name, resolvedProviderName)
    }
    val bringIntoViewRequester = remember(stream.id) { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var isFocused by remember(stream.id) { mutableStateOf(false) }

    Surface(
        color = if (isFocused) KickoffStadiumForest else KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.2.dp else 1.dp,
            color = if (isFocused) KickoffFloodlightVolt else KickoffPitchEmerald.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(2.dp)
            .heightIn(min = 68.dp)
            .bringIntoViewRequester(bringIntoViewRequester)
            .clip(RoundedCornerShape(14.dp))
            .focusRequester(focusRequester)
            .focusProperties {
                if (upRequester != null) up = upRequester
                if (downRequester != null) down = downRequester
            }
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    onFocused()
                    scope.launch { runCatching { bringIntoViewRequester.bringIntoView() } }
                }
            }
            .tvFocusableAction(
                accentColor = KickoffFloodlightVolt,
                shape = RoundedCornerShape(14.dp),
                focusedScale = if (isReducedMotion) 1f else 1.02f,
                onClick = { if (!isActionBlocked) onPlayOnce() }
            )
            .testTag("bein_matched_stream_${stream.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = metadata.displayTitle,
                    color = KickoffFloodlightWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitleLine = remember(metadata.secondaryMetadataLine, isFocused) {
                    buildList {
                        add("★ Favorite")
                        if (!metadata.secondaryMetadataLine.isNullOrBlank()) add(metadata.secondaryMetadataLine)
                        if (isFocused) add("Press OK to Watch")
                    }.joinToString(" • ")
                }
                Text(
                    text = subtitleLine,
                    color = if (isFocused) KickoffFloodlightVolt else KickoffMistSilver,
                    fontSize = 12.5.sp,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                color = if (isFocused) KickoffPitchEmerald else KickoffCanopyElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.9.dp, if (isFocused) KickoffFloodlightVolt else KickoffPitchEmerald),
                modifier = Modifier.testTag("watch_and_pin_btn_${stream.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = if (isFocused) KickoffPitchBlack else KickoffPitchEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Watch",
                        color = if (isFocused) KickoffPitchBlack else KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvCatalogStreamCard(
    stream: StreamEntity,
    resolvedProviderName: String,
    useStackedActions: Boolean,
    isSavingThisStream: Boolean,
    isActionBlocked: Boolean,
    isReducedMotion: Boolean,
    playRequester: FocusRequester,
    saveRequester: FocusRequester,
    prevPlayRequester: FocusRequester?,
    prevSaveRequester: FocusRequester?,
    nextPlayRequester: FocusRequester?,
    nextSaveRequester: FocusRequester?,
    onPlayFocused: () -> Unit,
    onSaveFocused: () -> Unit,
    onPlayOnce: () -> Unit,
    onSaveAndPlay: () -> Unit
) {
    val metadata = remember(stream.name, resolvedProviderName) {
        buildPhoneStreamDisplayMetadata(stream.name, resolvedProviderName)
    }
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val bringIntoViewRequester = remember(stream.id) { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var playFocused by remember(stream.id) { mutableStateOf(false) }
    var saveFocused by remember(stream.id) { mutableStateOf(false) }
    val anyChildFocused = playFocused || saveFocused

    // Non-clickable container: only the two sibling actions below are focusable/activatable.
    Surface(
        color = if (anyChildFocused) KickoffCanopyElevated else KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (anyChildFocused) 1.3.dp else 0.9.dp,
            color = if (anyChildFocused) KickoffPitchEmerald else KickoffEmeraldBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(2.dp)
            .bringIntoViewRequester(bringIntoViewRequester)
            .testTag("catalog_candidate_stream_${stream.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = metadata.displayTitle,
                    color = KickoffFloodlightWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!metadata.secondaryMetadataLine.isNullOrBlank()) {
                    Text(
                        text = metadata.secondaryMetadataLine,
                        color = KickoffMistSilver,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val playOnceModifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .focusRequester(playRequester)
                .focusProperties {
                    if (useStackedActions) {
                        if (prevSaveRequester != null) up = prevSaveRequester
                        down = saveRequester
                    } else {
                        if (prevPlayRequester != null) up = prevPlayRequester
                        if (nextPlayRequester != null) down = nextPlayRequester
                        if (isRtl) left = saveRequester else right = saveRequester
                    }
                }
                .onFocusChanged { state ->
                    playFocused = state.isFocused
                    if (state.isFocused) {
                        onPlayFocused()
                        scope.launch { runCatching { bringIntoViewRequester.bringIntoView() } }
                    }
                }
                .tvFocusableAction(
                    accentColor = KickoffFloodlightVolt,
                    shape = RoundedCornerShape(10.dp),
                    focusedScale = if (isReducedMotion) 1f else 1.02f,
                    onClick = { if (!isActionBlocked) onPlayOnce() }
                )
                .semantics {
                    contentDescription = "Play once: ${metadata.displayTitle}. Press OK to Watch without changing Favorites."
                }
                .testTag("tv_catalog_play_once_btn_${stream.id}")

            val saveAndPlayModifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .focusRequester(saveRequester)
                .focusProperties {
                    if (useStackedActions) {
                        up = playRequester
                        if (nextPlayRequester != null) down = nextPlayRequester
                    } else {
                        if (prevSaveRequester != null) up = prevSaveRequester
                        if (nextSaveRequester != null) down = nextSaveRequester
                        if (isRtl) right = playRequester else left = playRequester
                    }
                }
                .onFocusChanged { state ->
                    saveFocused = state.isFocused
                    if (state.isFocused) {
                        onSaveFocused()
                        scope.launch { runCatching { bringIntoViewRequester.bringIntoView() } }
                    }
                }
                .tvFocusableAction(
                    accentColor = KickoffFloodlightVolt,
                    shape = RoundedCornerShape(10.dp),
                    focusedScale = if (isReducedMotion) 1f else 1.02f,
                    onClick = { if (!isActionBlocked) onSaveAndPlay() }
                )
                .semantics {
                    contentDescription = if (isSavingThisStream) {
                        "Saving ${metadata.displayTitle} to Favorites"
                    } else {
                        "Save and play: ${metadata.displayTitle}"
                    }
                }
                .testTag("watch_and_pin_btn_${stream.id}")

            if (useStackedActions) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvPlayOnceActionButton(
                        isFocused = playFocused,
                        isEnabled = !isActionBlocked,
                        modifier = Modifier.fillMaxWidth().then(playOnceModifier)
                    )
                    TvSaveAndPlayActionButton(
                        isFocused = saveFocused,
                        isSaving = isSavingThisStream,
                        isEnabled = !isActionBlocked,
                        modifier = Modifier.fillMaxWidth().then(saveAndPlayModifier)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvPlayOnceActionButton(
                        isFocused = playFocused,
                        isEnabled = !isActionBlocked,
                        modifier = Modifier.weight(1f).then(playOnceModifier)
                    )
                    TvSaveAndPlayActionButton(
                        isFocused = saveFocused,
                        isSaving = isSavingThisStream,
                        isEnabled = !isActionBlocked,
                        modifier = Modifier.weight(1f).then(saveAndPlayModifier)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPlayOnceActionButton(
    isFocused: Boolean,
    isEnabled: Boolean,
    modifier: Modifier
) {
    Surface(
        color = when {
            isFocused -> KickoffPitchEmerald
            isEnabled -> KickoffStadiumForest
            else -> KickoffGlassWell
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) KickoffFloodlightVolt else KickoffPitchEmerald.copy(alpha = 0.7f)
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = if (isFocused) KickoffPitchBlack else KickoffPitchEmerald,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Play once",
                color = if (isFocused) KickoffPitchBlack else KickoffFloodlightWhite,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvSaveAndPlayActionButton(
    isFocused: Boolean,
    isSaving: Boolean,
    isEnabled: Boolean,
    modifier: Modifier
) {
    Surface(
        color = when {
            isFocused -> KickoffStadiumForest
            isSaving -> KickoffCanopyElevated
            else -> KickoffGlassWell
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = when {
                isFocused -> KickoffFloodlightVolt
                isSaving -> KickoffPitchEmerald
                else -> KickoffEmeraldBorder
            }
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    color = KickoffPitchEmerald,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.BookmarkAdd,
                    contentDescription = null,
                    tint = if (isFocused) KickoffFloodlightVolt else if (isEnabled) KickoffMistSilver else KickoffSlateMuted,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isSaving) "Saving..." else "Save & play",
                color = if (isFocused) KickoffFloodlightVolt else if (isEnabled || isSaving) KickoffFloodlightWhite else KickoffSlateMuted,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvSaveErrorBanner(message: String) {
    Surface(
        color = KickoffCrimsonGlow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, KickoffLiveCrimson),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_stream_picker_save_error")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = KickoffLiveCrimson,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                color = KickoffFloodlightWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun TvStreamPickerLoadingCard(channelLabel: String) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_stream_picker_loading")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = KickoffPitchEmerald,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Searching playlist for $channelLabel...",
                color = KickoffFloodlightWhite,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TvStreamPickerMissingPlaylistCard(
    connectRequester: FocusRequester,
    isReducedMotion: Boolean,
    onConnectPlaylist: () -> Unit
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_stream_picker_no_playlist")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlaylistAdd,
                contentDescription = null,
                tint = KickoffPitchEmerald,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "No active playlist connected",
                color = KickoffFloodlightWhite,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Connect an IPTV playlist to match and play live channels for this fixture.",
                color = KickoffMistSilver,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            TvDrawerPrimaryButton(
                label = "Connect playlist",
                icon = Icons.Default.PlaylistAdd,
                isPrimary = true,
                isReducedMotion = isReducedMotion,
                focusRequester = connectRequester,
                onClick = onConnectPlaylist,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bein_sheet_connect_playlist_btn")
            )
        }
    }
}

@Composable
private fun TvStreamPickerErrorCard(
    errorMessage: String,
    retryRequester: FocusRequester,
    isReducedMotion: Boolean,
    onRetry: () -> Unit
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KickoffLiveCrimson.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_stream_picker_error")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = KickoffLiveCrimson,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = errorMessage,
                color = KickoffFloodlightWhite,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
            TvDrawerPrimaryButton(
                label = "Retry",
                icon = Icons.Default.Refresh,
                isPrimary = true,
                isReducedMotion = isReducedMotion,
                focusRequester = retryRequester,
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_stream_picker_retry_btn")
            )
        }
    }
}

@Composable
private fun TvStreamPickerEmptyCard(
    channelLabel: String,
    alternativeFavoriteChannel: String?,
    altFavoriteRequester: FocusRequester,
    retryRequester: FocusRequester,
    isReducedMotion: Boolean,
    onSelectAlternativeFavorite: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenFavorites: () -> Unit
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("add_channel_to_favorites_prompt_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.SearchOff,
                contentDescription = null,
                tint = KickoffMistSilver,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = "No matching streams for $channelLabel",
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            if (alternativeFavoriteChannel != null) {
                val cleanAlt = sanitizeBroadcastChannelLabel(alternativeFavoriteChannel)
                    .ifBlank { alternativeFavoriteChannel }
                TvDrawerPrimaryButton(
                    label = "Switch to $cleanAlt (★ Favorites)",
                    icon = Icons.Default.Star,
                    isPrimary = true,
                    isReducedMotion = isReducedMotion,
                    focusRequester = altFavoriteRequester,
                    onClick = { onSelectAlternativeFavorite(alternativeFavoriteChannel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_alt_favorite_broadcaster_btn")
                )
            }
            TvDrawerPrimaryButton(
                label = "Retry search",
                icon = Icons.Default.Refresh,
                isPrimary = alternativeFavoriteChannel == null,
                isReducedMotion = isReducedMotion,
                focusRequester = if (alternativeFavoriteChannel == null) retryRequester else null,
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_stream_picker_empty_retry_btn")
            )
            TvDrawerPrimaryButton(
                label = "Open Favorites",
                icon = Icons.Default.Star,
                isPrimary = false,
                isReducedMotion = isReducedMotion,
                focusRequester = null,
                onClick = onOpenFavorites,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_stream_picker_open_favorites_btn")
            )
        }
    }
}

@Composable
private fun TvDrawerPrimaryButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isPrimary: Boolean,
    isReducedMotion: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember(label) { mutableStateOf(false) }
    Surface(
        color = when {
            isFocused && isPrimary -> KickoffPitchEmerald
            isFocused -> KickoffStadiumForest
            isPrimary -> KickoffStadiumForest
            else -> KickoffGlassWell
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) KickoffFloodlightVolt else if (isPrimary) KickoffPitchEmerald else KickoffEmeraldBorder
        ),
        modifier = modifier
            .padding(2.dp)
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusableAction(
                accentColor = KickoffFloodlightVolt,
                shape = RoundedCornerShape(10.dp),
                focusedScale = if (isReducedMotion) 1f else 1.02f,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isFocused && isPrimary) KickoffPitchBlack else if (isPrimary) KickoffPitchEmerald else KickoffMistSilver,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = if (isFocused && isPrimary) KickoffPitchBlack else KickoffFloodlightWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
