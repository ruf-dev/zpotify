package ru.zpotify.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.PlaylistSessionState
import javax.inject.Inject

sealed interface Section<out T> {
    data object Loading : Section<Nothing>

    data object Error : Section<Nothing>

    data class Content<T>(
        val value: T,
    ) : Section<T>
}

data class HomeUiState(
    val user: FavoritesUser? = null,
    val albums: Section<List<FavoritePlaylist>> = Section.Loading,
    val songs: Section<List<FavoriteSong>> = Section.Loading,
    val playlists: Section<List<FavoritePlaylist>> = Section.Loading,
    val unlikeError: Boolean = false,
    val userLoading: Boolean = user == null,
)

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val repository: FavoritesRepository,
        private val sessionState: PlaylistSessionState = PlaylistSessionState(),
        private val playback: PlaybackController = HomeNoOpPlaybackController(),
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(HomeUiState())
        val state = mutableState.asStateFlow()
        private val pendingUnlike = mutableSetOf<Long>()
        private var songsJob: Job? = null
        private var libraryJob: Job? = null

        init {
            retrySongs()
            retryLibrary()
            viewModelScope.launch {
                sessionState.libraryVersion.drop(1).collect { retryLibrary() }
            }
            viewModelScope.launch {
                sessionState.likedVersion.drop(1).collect { retrySongs() }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun retrySongs() {
            if (songsJob?.isActive == true) return
            mutableState.update {
                it.copy(
                    songs = Section.Loading,
                    userLoading = it.user == null,
                )
            }
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val currentUser = state.value.user
                        val user = currentUser ?: repository.user()
                        if (currentUser == null) {
                            mutableState.update { it.copy(user = user, userLoading = false) }
                        }
                        val songs = repository.songs(user.likedPlaylistId)
                        mutableState.update {
                            it.copy(
                                user = user,
                                userLoading = false,
                                songs = Section.Content(songs.filterNot { song -> song.id in pendingUnlike }),
                            )
                        }
                    } catch (_: TimeoutCancellationException) {
                        mutableState.update { it.copy(songs = Section.Error, userLoading = false) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        mutableState.update { it.copy(songs = Section.Error, userLoading = false) }
                    }
                }
            songsJob = job
            job.invokeOnCompletion {
                if (songsJob === job) songsJob = null
            }
            job.start()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun retryLibrary() {
            if (libraryJob?.isActive == true) return
            mutableState.update { it.copy(albums = Section.Loading, playlists = Section.Loading) }
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val library = repository.playlists()
                        mutableState.update {
                            it.copy(
                                albums = Section.Content(library.filter { item -> item.artists.isNotEmpty() }),
                                playlists = Section.Content(library.filter { item -> item.artists.isEmpty() }),
                            )
                        }
                    } catch (_: TimeoutCancellationException) {
                        mutableState.update { it.copy(albums = Section.Error, playlists = Section.Error) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        mutableState.update { it.copy(albums = Section.Error, playlists = Section.Error) }
                    }
                }
            libraryJob = job
            job.invokeOnCompletion {
                if (libraryJob === job) libraryJob = null
            }
            job.start()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun unlike(song: FavoriteSong) {
            val playlistId =
                state.value.user
                    ?.likedPlaylistId
                    ?.takeIf(String::isNotBlank) ?: return
            val current = (state.value.songs as? Section.Content)?.value ?: return
            val index = current.indexOfFirst { it.id == song.id }
            if (index < 0 || !pendingUnlike.add(song.id)) return
            mutableState.update {
                it.copy(songs = Section.Content(current.filterNot { item -> item.id == song.id }))
            }
            viewModelScope.launch {
                try {
                    repository.unlike(playlistId, song.id)
                } catch (_: TimeoutCancellationException) {
                    restoreSong(song, index)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    restoreSong(song, index)
                } finally {
                    pendingUnlike.remove(song.id)
                }
            }
        }

        private fun restoreSong(
            song: FavoriteSong,
            index: Int,
        ) {
            mutableState.update { currentState ->
                val remaining = (currentState.songs as? Section.Content)?.value.orEmpty()
                if (remaining.any { it.id == song.id }) {
                    currentState.copy(unlikeError = true)
                } else {
                    val restored = remaining.toMutableList().apply { add(index.coerceIn(0, size), song) }
                    currentState.copy(songs = Section.Content(restored), unlikeError = true)
                }
            }
        }

        fun dismissUnlikeError() {
            mutableState.update { it.copy(unlikeError = false) }
        }

        fun playLikedPlaylist() {
            val current = state.value
            val sourceId = current.user?.likedPlaylistId?.takeIf(String::isNotBlank) ?: return
            val songs = (current.songs as? Section.Content)?.value.orEmpty()
            if (songs.isNotEmpty()) playback.playQueue(sourceId = sourceId, tracks = songs, startIndex = 0)
        }

        fun playSong(song: FavoriteSong) {
            val songs = (state.value.songs as? Section.Content)?.value.orEmpty()
            val index = songs.indexOfFirst { it.id == song.id }
            if (index >= 0) {
                playback.selectTrack(sourceId = HOME_PLAYBACK_SOURCE, tracks = songs, index = index)
            } else {
                playback.playQueue(sourceId = HOME_PLAYBACK_SOURCE, tracks = listOf(song), startIndex = 0)
            }
        }

        fun artworkUrl(path: String?): String? = repository.artworkUrl(path)
    }

private class HomeNoOpPlaybackController : PlaybackController {
    override val state: StateFlow<PlaybackUiState> = MutableStateFlow(PlaybackUiState())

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

private const val HOME_PLAYBACK_SOURCE = "home-liked"
