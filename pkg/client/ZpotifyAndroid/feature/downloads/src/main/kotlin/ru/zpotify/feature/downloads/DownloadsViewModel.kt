package ru.zpotify.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaylistRepository
import javax.inject.Inject

private const val DOWNLOADS_SOURCE_ID = "downloads"
private const val STATE_STOP_TIMEOUT_MS = 5_000L

@HiltViewModel
class DownloadsViewModel
    @Inject
    constructor(
        private val downloads: DownloadRepository,
        private val playback: PlaybackController,
        private val playlists: PlaylistRepository,
    ) : ViewModel() {
        private val userState = MutableStateFlow(UserSessionState())

        val uiState: StateFlow<DownloadsUiState> =
            combine(
                downloads.downloads,
                downloads.activeSongIds,
                playback.state,
                userState,
            ) { songs, activeIds, playbackState, session ->
                DownloadsUiState(
                    downloads = songs,
                    activeSongIds = activeIds,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    isBuffering = playbackState.isBuffering,
                    user = session.user,
                    userLoading = session.loading,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STATE_STOP_TIMEOUT_MS),
                initialValue = DownloadsUiState(),
            )

        init {
            viewModelScope.launch {
                val loadedUser = runCatching { playlists.user() }.getOrNull()
                userState.value = UserSessionState(user = loadedUser, loading = false)
            }
        }

        fun playOrToggle(item: DownloadedSong) {
            val tracks =
                downloads.downloads.value
                    .map { it.song }
                    .filter { it.filePath.isNotBlank() }
            val index = tracks.indexOfFirst { it.id == item.song.id }
            if (index < 0) return
            playback.selectTrack(
                sourceId = DOWNLOADS_SOURCE_ID,
                tracks = tracks,
                index = index,
                fallbackCoverPath = null,
            )
        }

        fun remove(songId: Long) {
            viewModelScope.launch {
                downloads.remove(songId)
            }
        }

        private data class UserSessionState(
            val user: FavoritesUser? = null,
            val loading: Boolean = true,
        )
    }
