@file:Suppress("MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.designsystem.CollectionEntryRegistry
import ru.zpotify.designsystem.LocalBackGestureProgress
import ru.zpotify.designsystem.LocalInteractiveBackController
import ru.zpotify.designsystem.LocalIsBackPreview
import ru.zpotify.designsystem.LocalOpenCoverProgress
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

private class PhaseStateHolder(
    initial: Float = 0f,
) {
    val floatState = mutableFloatStateOf(initial)
    private var settleJob: Job? = null

    fun dragBy(delta: Float) {
        settleJob?.cancel()
        floatState.floatValue = (floatState.floatValue + delta).coerceIn(0f, 1f)
    }

    fun cancelSettle() {
        settleJob?.cancel()
    }

    fun settle(scope: CoroutineScope) {
        settleJob?.cancel()
        val target = if (floatState.floatValue >= 0.5f) 1f else 0f
        val start = floatState.floatValue
        settleJob =
            scope.launch {
                Animatable(start).animateTo(target, tween(170)) { floatState.floatValue = this.value }
            }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
internal fun PlaylistScreen(
    state: PlaylistUiState,
    deepLinkTrackId: Long?,
    actions: PlaylistActions,
    loggingOut: Boolean,
    artworkUrl: (String?) -> String?,
    collectionUuid: String = "",
    listState: LazyListState = rememberLazyListState(),
    isAlbum: Boolean = false,
    bottomAccessory: @Composable () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    entryKey: String? = null,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val phaseRange = with(density) { 170.dp.toPx() }
    val phaseHolder =
        remember(collectionUuid) {
            val scrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
            PhaseStateHolder(if (scrolled) 1f else 0f)
        }
    val backController = LocalInteractiveBackController.current
    val closeProgress = LocalBackGestureProgress.current
    val isPreviewRoute = LocalIsBackPreview.current
    DisposableEffect(listState, backController, isPreviewRoute) {
        if (!isPreviewRoute) {
            backController?.canSwipeDownProvider =
                {
                    listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 &&
                        phaseHolder.floatState.floatValue == 0f
                }
        }
        onDispose {
            if (!isPreviewRoute) backController?.canSwipeDownProvider = null
        }
    }
    LaunchedEffect(backController?.isDragging) { if (backController?.isDragging == true) phaseHolder.cancelSettle() }
    val phaseNestedScroll =
        remember(phaseHolder, phaseRange, listState, backController, closeProgress) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (backController?.isDragging == true || closeProgress.value > 0f) return Offset.Zero
                    if (available.y == 0f) return Offset.Zero
                    if (available.y > 0f) {
                        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                        if (!atTop) return Offset.Zero
                    }
                    phaseHolder.cancelSettle()
                    val current = phaseHolder.floatState.floatValue
                    val deltaP = -available.y / phaseRange
                    val next = (current + deltaP).coerceIn(0f, 1f)
                    phaseHolder.dragBy(deltaP)
                    val consumedPx = -(next - current) * phaseRange
                    return Offset(0f, consumedPx)
                }
            }
        }
    LaunchedEffect(listState, scope) {
        var wasScrolling = false
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                wasScrolling = true
            } else if (wasScrolling) {
                wasScrolling = false
                if (backController?.isDragging != true && closeProgress.value == 0f) phaseHolder.settle(scope)
            }
        }
    }
    val phaseProgress = phaseHolder.floatState.floatValue
    val openCoverProgress = LocalOpenCoverProgress.current
    var selectedSong by remember { mutableStateOf<FavoriteSong?>(null) }
    var editingTrack by remember { mutableStateOf<FavoriteSong?>(null) }
    var draggingTrackId by remember { mutableStateOf<Long?>(null) }
    val trackDragOffset = remember { mutableFloatStateOf(0f) }
    val currentSongs by rememberUpdatedState(state.songs)
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .nestedScroll(phaseNestedScroll)
                .drawBehind {
                    drawRect(
                        color = BrandColors.ColorBgBase,
                        alpha = (1f - closeProgress.value).coerceIn(0f, 1f) * openCoverProgress.value,
                    )
                }.semantics { testTagsAsResourceId = true }
                .testTag("playlistScreen"),
    ) {
        val viewportHeight = maxHeight
        val coverHeight = minOf(maxWidth - 24.dp, viewportHeight * 0.42f)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(PlaylistSizes.AmbientHeight)
                    .graphicsLayer { alpha = (1f - closeProgress.value).coerceIn(0f, 1f) }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(BrandColors.ColorAccentSurface, Color.Transparent),
                        ),
                    ),
        )
        selectedSong?.let { song ->
            PickPlaylistDialog(state, song, actions, onDismiss = { selectedSong = null })
        }
        editingTrack?.let { song ->
            EditTrackDialog(state, song = song, actions = actions, onDismiss = { editingTrack = null })
        }
        val reducedMotion = LocalReducedMotion.current
        val isPreview = LocalIsBackPreview.current
        val resolvedEntryKey =
            entryKey ?: remember {
                java.util.UUID
                    .randomUUID()
                    .toString()
            }
        val alreadyEntered = isPreview || CollectionEntryRegistry.entered.contains(resolvedEntryKey)
        val tracksEnter = remember { Animatable(if (reducedMotion || alreadyEntered) 1f else 0f) }
        LaunchedEffect(state.metadata?.uuid, reducedMotion, isPreview) {
            if (reducedMotion || isPreview || alreadyEntered) {
                tracksEnter.snapTo(1f)
            } else {
                tracksEnter.snapTo(0f)
                tracksEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS, delayMillis = 230))
                CollectionEntryRegistry.entered.add(resolvedEntryKey)
            }
        }
        val flashState = rememberDeepLinkFlash(deepLinkTrackId, state, listState)
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier.pointerInput(phaseRange) {
                        detectVerticalDragGestures(
                            onDragStart = { phaseHolder.cancelSettle() },
                            onDragCancel = {
                                if (backController?.isDragging != true &&
                                    closeProgress.value == 0f
                                ) {
                                    phaseHolder.settle(scope)
                                }
                            },
                            onDragEnd = {
                                if (backController?.isDragging != true &&
                                    closeProgress.value == 0f
                                ) {
                                    phaseHolder.settle(scope)
                                }
                            },
                            onVerticalDrag = { change, amount ->
                                if (backController?.isDragging != true && closeProgress.value == 0f &&
                                    kotlin.math.abs(amount) > 1f
                                ) {
                                    change.consume()
                                    phaseHolder.dragBy(-amount / phaseRange)
                                }
                            },
                        )
                    },
            ) {
                PlaylistHero(
                    state = state,
                    isAlbum = isAlbum,
                    onPlayAll = actions.onPlayAll,
                    coverHeight = coverHeight,
                    phaseProgress = phaseProgress,
                    actions = actions,
                    artworkUrl = artworkUrl,
                    onBack = actions.onBack,
                    onRetryMetadata = actions.onRetryMetadata,
                    onToggleSave = actions.onToggleSave,
                    collectionUuid = collectionUuid,
                    onArtistClick = onArtistClick,
                    entryKey = entryKey,
                )
            }
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag("playlistContent")
                        .graphicsLayer {
                            val cp = closeProgress.value.coerceIn(0f, 1f)
                            translationY = (1f - tracksEnter.value) * 36.dp.toPx() + cp * 64.dp.toPx()
                            alpha = (tracksEnter.value * (1f - cp)).coerceIn(0f, 1f)
                        },
                contentPadding = PaddingValues(bottom = BrandSpacing.Space4),
            ) {
                playlistTracks(
                    state = state,
                    isAlbum = isAlbum,
                    onPlayTrack = actions.onPlayTrack,
                    onDownload = actions.onDownload,
                    onDismissDownloadError = actions.onDismissDownloadError,
                    onRetrySongs = actions.onRetrySongs,
                    onLoadMore = actions.onLoadMore,
                    onRetryMembership = actions.onRetryMembership,
                    onToggleLike = actions.onToggleLike,
                    onPickTrack = { song ->
                        selectedSong = song
                        actions.onLoadPicker()
                    },
                    onRemoveTrack = actions.onRemoveTrack,
                    flashTrackId = flashState.first,
                    flashProgress = flashState.second,
                    draggingTrackId = draggingTrackId,
                    trackDragOffset = trackDragOffset.floatValue,
                    onTrackDragStart = { song ->
                        if (state.reorderEnabled && !state.reorderPending) {
                            draggingTrackId = song.id
                            trackDragOffset.floatValue = 0f
                            actions.onTrackReorderStart()
                        }
                    },
                    onTrackDragDelta = { song, dy ->
                        if (draggingTrackId == song.id) {
                            val rowPx =
                                listState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.key == "track-${song.id}" }
                                    ?.size
                                    ?.toFloat()
                                    ?.coerceAtLeast(1f)
                                    ?: 140f
                            var nextOffset = trackDragOffset.floatValue + dy
                            val currentList = currentSongs
                            var idx = currentList.indexOfFirst { it.id == song.id }
                            while (nextOffset > rowPx * 0.5f && idx in 0 until currentList.lastIndex) {
                                actions.onTrackReorderPreview(song.id, idx + 1)
                                nextOffset -= rowPx
                                idx++
                            }
                            while (nextOffset < -rowPx * 0.5f && idx > 0) {
                                actions.onTrackReorderPreview(song.id, idx - 1)
                                nextOffset += rowPx
                                idx--
                            }
                            trackDragOffset.floatValue = nextOffset
                        }
                    },
                    onTrackDragEnd = {
                        if (draggingTrackId != null) {
                            draggingTrackId = null
                            trackDragOffset.floatValue = 0f
                            actions.onTrackReorderCommit()
                        }
                    },
                    onEditTrack = { song -> editingTrack = song },
                    onSendTelegram = actions.onSendToTelegram,
                )
            }
            bottomAccessory()
            SessionBottomBar(
                user = state.user,
                userLoading = state.user == null,
                onLogout = actions.onLogout,
                loggingOut = loggingOut,
                onHome = actions.onHome,
                onSearch = actions.onSearch,
                onDownloads = actions.onDownloads,
            )
        }
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            DetailFeedbackOverlay(state, actions)
        }
    }
}

@Composable
private fun rememberDeepLinkFlash(
    deepLinkTrackId: Long?,
    state: PlaylistUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
): Pair<Long?, Float> {
    val reducedMotion = LocalReducedMotion.current
    val flash = remember(deepLinkTrackId) { Animatable(0f) }
    var flashTrackId by remember(deepLinkTrackId) { mutableStateOf<Long?>(null) }
    var handled by rememberSaveable(deepLinkTrackId) { mutableStateOf(false) }
    LaunchedEffect(deepLinkTrackId, state.songs, reducedMotion) {
        val trackId = deepLinkTrackId ?: return@LaunchedEffect
        if (handled) return@LaunchedEffect
        val trackIndex = state.songs.indexOfFirst { it.id == trackId }
        if (trackIndex < 0) return@LaunchedEffect
        val hasMembershipItem = state.downloadError || state.membershipStatus == LikedMembershipStatus.Error
        val itemIndex = trackIndex + 1 + if (hasMembershipItem) 1 else 0
        val centerOffset = -listState.layoutInfo.viewportSize.height / 2
        if (reducedMotion) {
            listState.scrollToItem(itemIndex, centerOffset)
            handled = true
            return@LaunchedEffect
        }
        listState.animateScrollToItem(itemIndex, centerOffset)
        flashTrackId = trackId
        flash.snapTo(0f)
        flash.animateTo(
            targetValue = 1f,
            animationSpec =
                keyframes {
                    durationMillis = PlaylistMotion.DEEP_LINK_FLASH_MS
                    0f at 0
                    1f at 256
                    0f at 512
                    1f at 800
                    0f at 1024
                    1f at 1344
                    0f at 1600
                },
        )
        flashTrackId = null
        handled = true
    }
    return flashTrackId to flash.value
}
