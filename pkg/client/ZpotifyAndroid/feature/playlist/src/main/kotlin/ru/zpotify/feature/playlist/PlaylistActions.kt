package ru.zpotify.feature.playlist

import ru.zpotify.core.data.FavoriteSong

internal data class PlaylistActions(
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onLogout: () -> Unit,
    val onRetryMetadata: () -> Unit,
    val onRetrySongs: () -> Unit,
    val onLoadMore: () -> Unit,
    val onRetryMembership: () -> Unit,
    val onToggleSave: () -> Unit,
    val onToggleLike: (FavoriteSong) -> Unit,
    val onPlayTrack: (FavoriteSong) -> Unit = {},
    val onPlayAll: () -> Unit = {},
    val onDownload: (FavoriteSong) -> Unit = {},
    val onDismissDownloadError: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onDownloads: () -> Unit = {},
    val onUpdatePlaylist: (String, String, Boolean, Int?) -> Unit = { _, _, _, _ -> },
    val onSearchCandidates: (String) -> Unit = {},
    val onAddTrack: (FavoriteSong) -> Unit = {},
    val onLoadPicker: () -> Unit = {},
    val onPickPlaylist: (String, FavoriteSong) -> Unit = { _, _ -> },
    val onRemoveTrack: (FavoriteSong) -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onDismissActionError: () -> Unit = {},
)
