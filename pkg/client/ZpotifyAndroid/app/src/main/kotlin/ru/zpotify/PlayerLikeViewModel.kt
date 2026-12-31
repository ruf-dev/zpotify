package ru.zpotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import javax.inject.Inject

data class PlayerLikeUiState(
    val likedIds: Set<Long> = emptySet(),
    val pendingIds: Set<Long> = emptySet(),
    val likedPlaylistId: String? = null,
)

@HiltViewModel
class PlayerLikeViewModel
    @Inject
    constructor(
        private val repository: PlaylistRepository,
        private val sessionState: PlaylistSessionState,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(PlayerLikeUiState())
        val state: StateFlow<PlayerLikeUiState> = mutableState.asStateFlow()

        init {
            refresh()
            viewModelScope.launch {
                sessionState.likedVersion.collect { refresh() }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun refresh() {
            viewModelScope.launch {
                try {
                    val user = repository.user()
                    val ids = repository.likedSongIds(user.likedPlaylistId)
                    mutableState.update {
                        it.copy(likedIds = ids, likedPlaylistId = user.likedPlaylistId)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Keep last known liked ids on transient load failures.
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun toggleLike(songId: Long) {
            val current = mutableState.value
            val playlistId = current.likedPlaylistId?.takeIf(String::isNotBlank) ?: return
            if (songId in current.pendingIds) return
            val wasLiked = songId in current.likedIds
            mutableState.update {
                it.copy(
                    likedIds = if (wasLiked) it.likedIds - songId else it.likedIds + songId,
                    pendingIds = it.pendingIds + songId,
                )
            }
            viewModelScope.launch {
                try {
                    if (wasLiked) {
                        repository.unlike(playlistId, songId)
                    } else {
                        repository.like(playlistId, songId)
                    }
                    sessionState.invalidateLiked()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(likedIds = if (wasLiked) it.likedIds + songId else it.likedIds - songId)
                    }
                } finally {
                    mutableState.update { it.copy(pendingIds = it.pendingIds - songId) }
                }
            }
        }
    }
