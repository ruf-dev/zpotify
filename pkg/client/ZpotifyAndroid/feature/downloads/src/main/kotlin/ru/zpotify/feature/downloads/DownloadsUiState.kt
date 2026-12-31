package ru.zpotify.feature.downloads

import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoritesUser

data class DownloadsUiState(
    val downloads: List<DownloadedSong> = emptyList(),
    val activeSongIds: Set<Long> = emptySet(),
    val currentSongId: Long? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val user: FavoritesUser? = null,
    val userLoading: Boolean = true,
)
