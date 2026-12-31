@file:Suppress("MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.swipeBack
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PlaylistScreen(
    state: PlaylistUiState,
    deepLinkTrackId: Long?,
    actions: PlaylistActions,
    loggingOut: Boolean,
    artworkUrl: (String?) -> String?,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listState: LazyListState = rememberLazyListState(),
    isAlbum: Boolean = false,
    bottomAccessory: @Composable () -> Unit = {},
) {
    val density = LocalDensity.current
    val phaseRange = with(density) { 180.dp.toPx() }
    var phaseTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(listState, phaseRange) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val raw = if (index > 0) 1f else (offset / phaseRange).coerceIn(0f, 1f)
                val bucketed = kotlin.math.round(raw * 10f) / 10f
                if (bucketed != phaseTarget) phaseTarget = bucketed
            }
    }
    val phaseProgress by animateFloatAsState(phaseTarget, tween(120), label = "heroPhase")
    var selectedSong by remember { mutableStateOf<ru.zpotify.core.data.FavoriteSong?>(null) }
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .swipeBack(onBack = actions.onBack)
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true }
                .testTag("playlistScreen"),
    ) {
        val viewportHeight = maxHeight
        val coverHeight = viewportHeight * PlaylistSizes.COVER_EXPANDED_FRACTION
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(PlaylistSizes.AmbientHeight)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(BrandColors.ColorAccentSurface, Color.Transparent),
                        ),
                    ),
        )
        selectedSong?.let { song ->
            PickPlaylistDialog(state, song, actions, onDismiss = { selectedSong = null })
        }
        val reducedMotion = LocalReducedMotion.current
        val tracksEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
        LaunchedEffect(state.metadata?.uuid, reducedMotion) {
            tracksEnter.snapTo(if (reducedMotion) 1f else 0f)
            tracksEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS, delayMillis = 70))
        }
        val flashState = rememberDeepLinkFlash(deepLinkTrackId, state, listState)
        Column(modifier = Modifier.fillMaxSize()) {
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
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag("playlistContent")
                        .graphicsLayer {
                            translationY = (1f - tracksEnter.value) * 36.dp.toPx()
                            alpha = tracksEnter.value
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
            ActionFeedback(state, actions)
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
