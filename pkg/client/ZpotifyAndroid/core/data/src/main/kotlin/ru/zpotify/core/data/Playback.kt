package ru.zpotify.core.data

import kotlinx.coroutines.flow.StateFlow

data class PlaybackUiState(
    val currentSong: FavoriteSong? = null,
    val coverUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedFraction: Float = 0f,
    val queueSize: Int = 0,
    val queueIndex: Int = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val error: Boolean = false,
)

interface PlaybackController {
    val state: StateFlow<PlaybackUiState>

    fun playQueue(
        sourceId: String,
        tracks: List<FavoriteSong>,
        startIndex: Int,
        fallbackCoverPath: String? = null,
    )

    fun selectTrack(
        sourceId: String,
        tracks: List<FavoriteSong>,
        index: Int,
        fallbackCoverPath: String? = null,
    ) {
        val target = tracks.getOrNull(index) ?: return
        if (state.value.currentSong?.id == target.id) {
            togglePlayPause()
        } else {
            playQueue(sourceId, tracks, index, fallbackCoverPath)
        }
    }

    fun playSelection(selection: PlaylistPlayerSelection) {
        selectTrack(
            sourceId = selection.sourceId,
            tracks = selection.orderedTracks,
            index = selection.selectedIndex,
            fallbackCoverPath = selection.fallbackCoverPath,
        )
    }

    fun togglePlayPause()

    fun next()

    fun previous()

    fun seekToFraction(fraction: Float)

    fun seekToPosition(positionMs: Long)

    fun clear()
}
