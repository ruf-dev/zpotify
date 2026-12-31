package ru.zpotify.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchRepository
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.SearchSectionFilter
import ru.zpotify.core.data.SearchTrack
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String = "",
    val loading: Boolean = false,
    val results: SearchResults? = null,
    val error: Boolean = false,
    val selectedFilter: SearchSectionFilter? = null,
    val history: List<SearchHistoryItem> = emptyList(),
    val currentSongId: Long? = null,
    val isPlaying: Boolean = false,
    val user: FavoritesUser? = null,
    val userLoading: Boolean = false,
) {
    val visibleResults: SearchResults
        get() {
            val current = results ?: return SearchResults()
            return when (selectedFilter) {
                null -> {
                    current
                }

                SearchSectionFilter.Tracks -> {
                    current.copy(
                        artists = emptyList(),
                        albums = emptyList(),
                        playlists = emptyList(),
                    )
                }

                SearchSectionFilter.Artists -> {
                    current.copy(
                        tracks = emptyList(),
                        albums = emptyList(),
                        playlists = emptyList(),
                    )
                }

                SearchSectionFilter.Albums -> {
                    current.copy(
                        tracks = emptyList(),
                        artists = emptyList(),
                        playlists = emptyList(),
                    )
                }

                SearchSectionFilter.Playlists -> {
                    current.copy(
                        tracks = emptyList(),
                        artists = emptyList(),
                        albums = emptyList(),
                    )
                }
            }
        }
}

@HiltViewModel
@Suppress("TooManyFunctions")
class SearchViewModel
    @Inject
    constructor(
        private val repository: SearchRepository,
        private val playback: PlaybackController,
        private val playlists: PlaylistRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow(SearchUiState())
        val state: StateFlow<SearchUiState> = _state.asStateFlow()

        private var searchJob: Job? = null
        private var searchGeneration = 0L

        init {
            viewModelScope.launch {
                val user = runCatching { playlists.user() }.getOrNull()
                _state.update { it.copy(user = user, userLoading = false) }
            }
            viewModelScope.launch {
                refreshHistory()
            }
            viewModelScope.launch {
                playback.state.collect { playbackState ->
                    _state.update {
                        it.copy(
                            currentSongId = playbackState.currentSong?.id,
                            isPlaying = playbackState.isPlaying,
                        )
                    }
                }
            }
        }

        fun onQueryChange(query: String) {
            searchJob?.cancel()
            val generation = ++searchGeneration
            val trimmed = query.trim()
            _state.update { it.copy(query = query) }
            if (trimmed.length < MIN_QUERY_LENGTH) {
                _state.update {
                    it.copy(
                        submittedQuery = "",
                        loading = false,
                        results = null,
                        error = false,
                    )
                }
                return
            }
            _state.update { it.copy(loading = true, error = false) }
            searchJob =
                viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    executeSearch(trimmed, generation)
                }
        }

        fun submitNow() {
            val trimmed = _state.value.query.trim()
            launchImmediateSearch(trimmed)
        }

        fun retry() {
            submitNow()
        }

        fun selectFilter(filter: SearchSectionFilter?) {
            _state.update { it.copy(selectedFilter = filter) }
        }

        fun selectHistoryQuery(query: String) {
            _state.update { it.copy(query = query) }
            launchImmediateSearch(query.trim())
        }

        fun playTrack(track: SearchTrack) {
            val visibleSongs =
                _state.value.visibleResults.tracks
                    .map { it.song }
                    .filter { it.filePath.isNotBlank() }
            val queue = if (visibleSongs.isEmpty()) listOf(track.song) else visibleSongs
            val foundIndex = queue.indexOfFirst { it.id == track.song.id }
            val index = if (foundIndex >= 0) foundIndex else 0
            playback.selectTrack(
                sourceId = SEARCH_PLAYBACK_SOURCE,
                tracks = queue,
                index = index,
                fallbackCoverPath = null,
            )
            recordFindingBestEffort(
                query = _state.value.query.trim(),
                findingType = FINDING_TYPE_TRACK,
                findingId = track.song.id.toString(),
                name = track.song.title,
                coverPath = track.song.coverPath,
            )
        }

        fun recordContainerFinding(track: SearchTrack) {
            val containerUuid = track.containerUuid ?: return
            recordFindingBestEffort(
                query = _state.value.query.trim(),
                findingType = if (track.isAlbumContainer) FINDING_TYPE_ALBUM else FINDING_TYPE_PLAYLIST,
                findingId = containerUuid,
                name = track.containerName.orEmpty(),
                coverPath = track.song.coverPath,
            )
        }

        fun recordAlbumFinding(album: FavoritePlaylist) {
            recordFindingBestEffort(
                query = _state.value.query.trim(),
                findingType = FINDING_TYPE_ALBUM,
                findingId = album.uuid,
                name = album.name,
                coverPath = album.coverPath,
            )
        }

        fun recordPlaylistFinding(playlist: FavoritePlaylist) {
            recordFindingBestEffort(
                query = _state.value.query.trim(),
                findingType = FINDING_TYPE_PLAYLIST,
                findingId = playlist.uuid,
                name = playlist.name,
                coverPath = playlist.coverPath,
            )
        }

        fun recordArtistFinding(artist: SearchArtist) {
            recordFindingBestEffort(
                query = _state.value.query.trim(),
                findingType = FINDING_TYPE_ARTIST,
                findingId = artist.uuid,
                name = artist.name,
                coverPath = artist.avatarPath,
            )
        }

        fun isCurrentTrack(songId: Long): Boolean = _state.value.currentSongId == songId

        fun artworkUrl(path: String?): String? = repository.artworkUrl(path)

        private fun launchImmediateSearch(trimmed: String) {
            searchJob?.cancel()
            val generation = ++searchGeneration
            if (trimmed.isEmpty()) {
                _state.update {
                    it.copy(
                        submittedQuery = "",
                        loading = false,
                        results = null,
                        error = false,
                    )
                }
                return
            }
            _state.update { it.copy(loading = true, error = false) }
            searchJob = viewModelScope.launch { executeSearch(trimmed, generation) }
        }

        private suspend fun executeSearch(
            trimmedQuery: String,
            generation: Long,
        ) {
            try {
                val results = repository.search(trimmedQuery)
                if (generation != searchGeneration) return
                _state.update {
                    it.copy(
                        submittedQuery = trimmedQuery,
                        results = results,
                        loading = false,
                        error = false,
                    )
                }
                viewModelScope.launch {
                    runCatching { repository.recordQuery(trimmedQuery) }
                    refreshHistory()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (generation == searchGeneration) {
                    _state.update {
                        it.copy(
                            loading = false,
                            error = true,
                            results = null,
                        )
                    }
                }
            }
        }

        private fun recordFindingBestEffort(
            query: String,
            findingType: String,
            findingId: String,
            name: String,
            coverPath: String?,
        ) {
            viewModelScope.launch {
                runCatching {
                    repository.recordFinding(
                        query = query,
                        findingType = findingType,
                        findingId = findingId,
                        name = name,
                        coverPath = coverPath,
                    )
                }
                refreshHistory()
            }
        }

        private suspend fun refreshHistory() {
            val items = runCatching { repository.history() }.getOrNull()
            if (items != null) {
                _state.update { it.copy(history = items) }
            }
        }

        private companion object {
            const val MIN_QUERY_LENGTH = 2
            const val SEARCH_DEBOUNCE_MS = 350L
            const val SEARCH_PLAYBACK_SOURCE = "search"
            const val FINDING_TYPE_TRACK = "track"
            const val FINDING_TYPE_ARTIST = "artist"
            const val FINDING_TYPE_ALBUM = "album"
            const val FINDING_TYPE_PLAYLIST = "playlist"
        }
    }
