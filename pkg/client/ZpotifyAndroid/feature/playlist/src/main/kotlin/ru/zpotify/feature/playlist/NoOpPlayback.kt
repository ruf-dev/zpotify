package ru.zpotify.feature.playlist

import kotlinx.coroutines.flow.MutableStateFlow
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState

internal object NoOpPlaybackController : PlaybackController {
    override val state = MutableStateFlow(PlaybackUiState())

    override fun playQueue(
        sourceId: String,
        tracks: List<FavoriteSong>,
        startIndex: Int,
        fallbackCoverPath: String?,
    ) = Unit

    override fun play() = Unit

    override fun pause() = Unit

    override fun togglePlayPause() = Unit

    override fun next() = Unit

    override fun previous() = Unit

    override fun seekToFraction(fraction: Float) = Unit

    override fun seekToPosition(positionMs: Long) = Unit

    override fun clear() = Unit
}

internal object NoOpDownloadRepository : DownloadRepository {
    override val downloads = MutableStateFlow<List<DownloadedSong>>(emptyList())
    override val activeSongIds = MutableStateFlow<Set<Long>>(emptySet())

    override fun localFileFor(songId: Long): String? = null

    override fun localCoverFor(songId: Long): String? = null

    override suspend fun download(
        song: FavoriteSong,
        sourcePlaylistName: String?,
    ) = Unit

    override suspend fun remove(songId: Long) = Unit
}
