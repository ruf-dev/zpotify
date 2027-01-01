package ru.zpotify.feature.playlist

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.designsystem.LocalIsBackPreview

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PlaylistRoute(
    uuid: String,
    deepLinkTrackId: Long?,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onAlbumRoute: (uuid: String, trackId: Long?) -> Unit,
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onArtist: (String) -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
    listState: LazyListState = rememberLazyListState(),
    entryKey: String? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isPreview = LocalIsBackPreview.current
    LaunchedEffect(state.metadata, isPreview) {
        if (!isPreview && state.metadata?.artists?.isNotEmpty() == true) {
            onAlbumRoute(uuid, deepLinkTrackId)
        }
    }
    val actions =
        PlaylistActions(
            onBack = onBack,
            onHome = onHome,
            onLogout = onLogout,
            onRetryMetadata = viewModel::retryMetadata,
            onRetrySongs = viewModel::retrySongs,
            onLoadMore = viewModel::loadNextPage,
            onRetryMembership = viewModel::retryMembership,
            onToggleSave = viewModel::toggleSave,
            onToggleLike = { song: FavoriteSong -> viewModel.toggleLike(song.id) },
            onPlayTrack = { viewModel.playTrack(it.id) },
            onPlayAll = viewModel::playAll,
            onDownload = viewModel::downloadSong,
            onDismissDownloadError = viewModel::dismissDownloadError,
            onSearch = onSearch,
            onDownloads = onDownloads,
            onUpdatePlaylist = viewModel::updatePlaylistInfo,
            onSearchCandidates = viewModel::searchAddCandidates,
            onAddTrack = viewModel::addTrackToPlaylist,
            onLoadPicker = viewModel::loadEditablePlaylistsForPicker,
            onPickPlaylist = viewModel::addSongToPickedPlaylist,
            onRemoveTrack = viewModel::removeTrackFromPlaylist,
            onDismissNotice = viewModel::dismissActionNotice,
            onDismissActionError = viewModel::dismissActionError,
            onTogglePublic = viewModel::togglePublic,
            onDownloadAll = viewModel::downloadAll,
            onShufflePlay = viewModel::shufflePlay,
            onToggleSelectAddCandidate = viewModel::toggleSelectAddCandidate,
            onAddSelectedTracks = viewModel::addSelectedTracks,
            onSearchArtists = viewModel::searchArtistsForTrack,
            onUpdateTrack = viewModel::updateTrackMetadata,
            onSendToTelegram = viewModel::sendToTelegram,
            onTrackReorderStart = viewModel::beginTrackReorder,
            onTrackReorderPreview = viewModel::previewTrackReorder,
            onTrackReorderCommit = viewModel::commitTrackOrder,
            onSetReorderEnabled = viewModel::setReorderEnabled,
            onDismissFeedback = viewModel::dismissFeedback,
            onShareUrl = viewModel::shareUrl,
        )
    PlaylistScreen(
        state = state,
        deepLinkTrackId = deepLinkTrackId,
        actions = actions,
        loggingOut = loggingOut,
        artworkUrl = viewModel::artworkUrl,
        bottomAccessory = bottomAccessory,
        collectionUuid = uuid,
        onArtistClick = onArtist,
        listState = listState,
        entryKey = entryKey,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumRoute(
    uuid: String,
    deepLinkTrackId: Long?,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onPlaylistRoute: (uuid: String, trackId: Long?) -> Unit,
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onArtist: (String) -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
    listState: LazyListState = rememberLazyListState(),
    entryKey: String? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isPreview = LocalIsBackPreview.current
    LaunchedEffect(state.metadata, isPreview) {
        if (!isPreview && state.metadata != null && state.metadata?.artists?.isEmpty() == true) {
            onPlaylistRoute(uuid, deepLinkTrackId)
        }
    }
    val actions =
        PlaylistActions(
            onBack = onBack,
            onHome = onHome,
            onLogout = onLogout,
            onRetryMetadata = viewModel::retryMetadata,
            onRetrySongs = viewModel::retrySongs,
            onLoadMore = viewModel::loadNextPage,
            onRetryMembership = viewModel::retryMembership,
            onToggleSave = viewModel::toggleSave,
            onToggleLike = { viewModel.toggleLike(it.id) },
            onPlayTrack = { viewModel.playTrack(it.id) },
            onPlayAll = viewModel::playAll,
            onDownload = viewModel::downloadSong,
            onDismissDownloadError = viewModel::dismissDownloadError,
            onSearch = onSearch,
            onDownloads = onDownloads,
            onUpdatePlaylist = viewModel::updatePlaylistInfo,
            onSearchCandidates = viewModel::searchAddCandidates,
            onAddTrack = viewModel::addTrackToPlaylist,
            onLoadPicker = viewModel::loadEditablePlaylistsForPicker,
            onPickPlaylist = viewModel::addSongToPickedPlaylist,
            onRemoveTrack = viewModel::removeTrackFromPlaylist,
            onDismissNotice = viewModel::dismissActionNotice,
            onDismissActionError = viewModel::dismissActionError,
            onTogglePublic = viewModel::togglePublic,
            onDownloadAll = viewModel::downloadAll,
            onShufflePlay = viewModel::shufflePlay,
            onToggleSelectAddCandidate = viewModel::toggleSelectAddCandidate,
            onAddSelectedTracks = viewModel::addSelectedTracks,
            onSearchArtists = viewModel::searchArtistsForTrack,
            onUpdateTrack = viewModel::updateTrackMetadata,
            onSendToTelegram = viewModel::sendToTelegram,
            onTrackReorderStart = viewModel::beginTrackReorder,
            onTrackReorderPreview = viewModel::previewTrackReorder,
            onTrackReorderCommit = viewModel::commitTrackOrder,
            onSetReorderEnabled = viewModel::setReorderEnabled,
            onDismissFeedback = viewModel::dismissFeedback,
            onShareUrl = viewModel::shareUrl,
        )
    PlaylistScreen(
        state,
        deepLinkTrackId,
        actions,
        loggingOut,
        viewModel::artworkUrl,
        isAlbum = true,
        bottomAccessory = bottomAccessory,
        collectionUuid = uuid,
        onArtistClick = onArtist,
        listState = listState,
        entryKey = entryKey,
    )
}
