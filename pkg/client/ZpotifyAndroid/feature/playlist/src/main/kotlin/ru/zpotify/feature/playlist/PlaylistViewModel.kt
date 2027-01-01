package ru.zpotify.feature.playlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.ArtistMediaUpdate
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.InMemoryServerConfigStore
import ru.zpotify.core.data.PLAYLIST_PAGE_SIZE
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaylistEditingRepository
import ru.zpotify.core.data.PlaylistPlayerSelection
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchRepository
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.designsystem.CoverFlightRegistry
import javax.inject.Inject

@HiltViewModel
@Suppress("TooManyFunctions", "LargeClass", "LongParameterList")
class PlaylistViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val repository: PlaylistRepository,
        private val sessionState: PlaylistSessionState,
        private val playback: PlaybackController = NoOpPlaybackController,
        private val downloads: DownloadRepository = NoOpDownloadRepository,
        private val searchRepository: SearchRepository = NoOpSearchRepository,
        private val editing: PlaylistEditingRepository = NoOpPlaylistEditingRepository,
        private val serverConfigStore: ServerConfigStore =
            InMemoryServerConfigStore(DefaultFallbackServer),
        private val artistRepository: ArtistRepository = NoOpArtistRepository,
    ) : ViewModel() {
        private val routeUuid: String = requireNotNull(savedState[PLAYLIST_UUID_ARGUMENT])
        private val avatarFetchRequested = mutableSetOf<String>()
        val deepLinkTrackId: Long? = savedState.get<Long>(TRACK_ID_ARGUMENT)?.takeIf { it >= 0 }
        private val mutableState = MutableStateFlow(PlaylistUiState())
        val state = mutableState.asStateFlow()
        private var metadataJob: Job? = null
        private var songsJob: Job? = null
        private var membershipJob: Job? = null
        private var searchJob: Job? = null
        private var artistSearchJob: Job? = null
        private var searchGeneration = 0L
        private var metadataGeneration = 0L
        private var songsGeneration = 0L
        private var membershipGeneration = 0L

        init {
            viewModelScope.launch {
                downloads.downloads.collect { songs ->
                    mutableState.update { it.copy(downloadedIds = songs.map { song -> song.song.id }.toSet()) }
                }
            }
            viewModelScope.launch {
                downloads.activeSongIds.collect { ids ->
                    mutableState.update { it.copy(activeDownloadIds = ids) }
                }
            }
            viewModelScope.launch {
                playback.state.collect { player ->
                    mutableState.update {
                        it.copy(
                            currentPlayingSongId = player.currentSong?.id,
                            isPlaybackActive = player.isPlaying,
                        )
                    }
                }
            }
            viewModelScope.launch {
                state
                    .map { current ->
                        current.metadata
                            ?.artists
                            ?.take(2)
                            .orEmpty()
                    }.distinctUntilChanged()
                    .collect { shown -> loadMissingArtistAvatars(shown) }
            }
            retryMetadata()
            retrySongs()
            retryMembership()
            loadLibraryMembership()
        }

        private fun loadMissingArtistAvatars(shown: List<FavoriteArtist>) {
            shown.forEach { artist ->
                if (artist.uuid.isBlank() || artist.uuid in avatarFetchRequested) return@forEach
                avatarFetchRequested += artist.uuid
                viewModelScope.launch { resolveArtistAvatar(artist.uuid) }
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun resolveArtistAvatar(artistUuid: String) {
            val path =
                try {
                    artistRepository
                        .page(artistUuid)
                        .artist.avatarPath
                        ?.takeIf(String::isNotBlank)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            if (path != null) {
                repository.artworkUrl(path)?.let { CoverFlightRegistry.artistAvatarUrls[artistUuid] = it }
                mutableState.update { current ->
                    current.copy(artistAvatarPaths = current.artistAvatarPaths + (artistUuid to path))
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException", "LongMethod")
        fun retryMetadata() {
            if (metadataJob?.isActive == true) return
            val generation = ++metadataGeneration
            val cached = repository.cachedPlaylist(routeUuid)
            mutableState.update {
                if (it.metadata == null &&
                    cached != null
                ) {
                    it.copy(metadata = cached, metadataStatus = PlaylistMetadataStatus.Content)
                } else {
                    it
                }
            }
            mutableState.update {
                it.copy(
                    metadataStatus =
                        if (it.metadata ==
                            null
                        ) {
                            PlaylistMetadataStatus.Loading
                        } else {
                            PlaylistMetadataStatus.Content
                        },
                    saveOverride = null,
                    saveError = false,
                )
            }
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val playlist = repository.playlist(routeUuid)
                        currentCoroutineContext().ensureActive()
                        if (generation != metadataGeneration) return@launch
                        mutableState.update {
                            it.copy(metadata = playlist, metadataStatus = PlaylistMetadataStatus.Content)
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (generation != metadataGeneration) return@launch
                        val status =
                            if (error.isPlaylistNotFound()) {
                                PlaylistMetadataStatus.NotFound
                            } else {
                                PlaylistMetadataStatus.Error
                            }
                        mutableState.update {
                            it.copy(
                                metadataStatus =
                                    if (it.metadata !=
                                        null
                                    ) {
                                        PlaylistMetadataStatus.Content
                                    } else {
                                        status
                                    },
                            )
                        }
                    }
                }
            metadataJob = job
            job.invokeOnCompletion { if (metadataJob === job) metadataJob = null }
            job.start()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException", "LongMethod", "CyclomaticComplexMethod")
        fun retrySongs() {
            if (songsJob?.isActive == true) return
            val generation = ++songsGeneration
            val offset = state.value.nextOffset
            val initial = state.value.songs.isEmpty()
            mutableState.update {
                it.copy(
                    songsStatus = if (initial) PlaylistSongsStatus.Loading else it.songsStatus,
                    appendLoading = !initial,
                    appendError = false,
                )
            }
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        if (offset == 0L) {
                            val cached = repository.cachedSongs(routeUuid)
                            if (cached != null) {
                                mutableState.update {
                                    val next = cached.songs.size.toLong()
                                    it.copy(
                                        songs = cached.songs,
                                        total = cached.total,
                                        nextOffset = next,
                                        songsStatus = PlaylistSongsStatus.Content,
                                        isListEnded = next >= cached.total,
                                        allTracksLoaded = next >= cached.total,
                                    )
                                }
                            }
                        }
                        val page = repository.songs(routeUuid, offset, PLAYLIST_PAGE_SIZE)
                        currentCoroutineContext().ensureActive()
                        if (generation != songsGeneration) return@launch
                        mutableState.update { current ->
                            val incoming = page.songs.distinctBy(FavoriteSong::id)
                            val existingIds =
                                if (offset ==
                                    0L
                                ) {
                                    emptySet<Long>()
                                } else {
                                    current.songs.mapTo(mutableSetOf(), FavoriteSong::id)
                                }
                            val newSongs = incoming.filterNot { it.id in existingIds }
                            val updatedSongs = if (offset == 0L) incoming else current.songs + newSongs
                            val nextOffset = offset + page.songs.size
                            val noNewRows = page.songs.isEmpty() || (offset > 0L && newSongs.isEmpty())
                            current.copy(
                                songs = updatedSongs,
                                songsStatus = PlaylistSongsStatus.Content,
                                total = page.total,
                                nextOffset = nextOffset,
                                appendLoading = false,
                                appendError = false,
                                isListEnded = noNewRows || nextOffset >= page.total,
                                allTracksLoaded = nextOffset >= page.total,
                            )
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (generation != songsGeneration) return@launch
                        mutableState.update {
                            it.copy(
                                songsStatus =
                                    if (initial &&
                                        it.songs.isEmpty()
                                    ) {
                                        PlaylistSongsStatus.Error
                                    } else {
                                        it.songsStatus
                                    },
                                appendLoading = false,
                                appendError = !initial && offset > 0L,
                            )
                        }
                    }
                }
            songsJob = job
            job.invokeOnCompletion { if (songsJob === job) songsJob = null }
            job.start()
        }

        fun loadNextPage() {
            if (state.value.hasMorePages && !state.value.appendLoading) retrySongs()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun retryMembership() {
            if (membershipJob?.isActive == true) return
            val generation = ++membershipGeneration
            mutableState.update { it.copy(membershipStatus = LikedMembershipStatus.Loading) }
            val job =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val user = state.value.user ?: repository.user()
                        val ids = repository.likedSongIds(user.likedPlaylistId)
                        currentCoroutineContext().ensureActive()
                        if (generation != membershipGeneration) return@launch
                        mutableState.update {
                            it.copy(
                                user = user,
                                membershipStatus = LikedMembershipStatus.Known,
                                likedSongIds = ids,
                            )
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (generation != membershipGeneration) return@launch
                        mutableState.update { it.copy(membershipStatus = LikedMembershipStatus.Error) }
                    }
                }
            membershipJob = job
            job.invokeOnCompletion { if (membershipJob === job) membershipJob = null }
            job.start()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun toggleSave() {
            val current = state.value
            if (current.savePending || !current.saveVisible) return
            val playlistId = current.metadata?.uuid ?: return
            val previous = current.isSaved
            val next = !previous
            mutableState.update { it.copy(saveOverride = next, savePending = true, saveError = false) }
            viewModelScope.launch {
                try {
                    if (next) repository.follow(playlistId) else repository.unfollow(playlistId)
                    currentCoroutineContext().ensureActive()
                    mutableState.update { it.copy(saveOverride = next) }
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(saveOverride = previous, saveError = true) }
                } finally {
                    mutableState.update { it.copy(savePending = false) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun toggleLike(songId: Long) {
            val current = state.value
            val likedPlaylistId = current.user?.likedPlaylistId?.takeIf(String::isNotBlank) ?: return
            if (current.membershipStatus != LikedMembershipStatus.Known || songId in current.pendingLikeIds) return
            val previous = songId in current.likedSongIds
            mutableState.update {
                it.copy(
                    likedSongIds = if (previous) it.likedSongIds - songId else it.likedSongIds + songId,
                    pendingLikeIds = it.pendingLikeIds + songId,
                    likeErrorIds = it.likeErrorIds - songId,
                )
            }
            viewModelScope.launch {
                try {
                    if (previous) {
                        repository.unlike(likedPlaylistId, songId)
                    } else {
                        repository.like(likedPlaylistId, songId)
                    }
                    currentCoroutineContext().ensureActive()
                    sessionState.invalidateLiked()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(
                            likedSongIds = if (previous) it.likedSongIds + songId else it.likedSongIds - songId,
                            likeErrorIds = it.likeErrorIds + songId,
                        )
                    }
                } finally {
                    mutableState.update { it.copy(pendingLikeIds = it.pendingLikeIds - songId) }
                }
            }
        }

        fun playTrack(songId: Long) {
            val current = state.value
            val index = current.songs.indexOfFirst { it.id == songId }
            if (index >= 0) playback.selectTrack(routeUuid, current.songs, index, current.metadata?.coverPath)
        }

        fun playAll() {
            val current = state.value
            val tracks = current.songs.filter { it.filePath.isNotBlank() }
            if (tracks.isNotEmpty()) playback.playQueue(routeUuid, tracks, 0, current.metadata?.coverPath)
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun downloadSong(song: FavoriteSong) {
            viewModelScope.launch {
                try {
                    if (song.id in state.value.downloadedIds) {
                        downloads.remove(song.id)
                    } else {
                        downloads.download(song, state.value.metadata?.name)
                    }
                    mutableState.update { it.copy(downloadError = false) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(downloadError = true) }
                }
            }
        }

        fun dismissDownloadError() {
            mutableState.update { it.copy(downloadError = false) }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun updatePlaylistInfo(
            name: String,
            description: String,
            isPublic: Boolean,
            year: Int?,
        ) {
            if (name.isBlank() || state.value.managementPending) return
            mutableState.update { it.copy(managementPending = true, managementError = false) }
            viewModelScope.launch {
                try {
                    repository.updatePlaylist(routeUuid, name.trim(), description, isPublic, year)
                    metadataJob?.cancel()
                    metadataJob = null
                    retryMetadata()
                    sessionState.invalidateLibrary()
                    mutableState.update { it.copy(managementSuccessTick = it.managementSuccessTick + 1) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(managementError = true) }
                } finally {
                    mutableState.update { it.copy(managementPending = false) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException", "MagicNumber")
        fun searchAddCandidates(query: String) {
            searchJob?.cancel()
            val generation = ++searchGeneration
            val trimmed = query.trim()
            mutableState.update {
                it.copy(
                    addCandidates = emptyList(),
                    addCandidatesLoading = trimmed.length >= 2,
                    addCandidatesError = false,
                )
            }
            if (trimmed.length < 2) return
            searchJob =
                viewModelScope.launch {
                    try {
                        delay(350)
                        val results = searchRepository.search(trimmed)
                        if (generation ==
                            searchGeneration
                        ) {
                            mutableState.update {
                                it.copy(
                                    addCandidates =
                                        results.tracks.map { track ->
                                            track.song
                                        },
                                    addCandidatesLoading = false,
                                )
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (generation ==
                            searchGeneration
                        ) {
                            mutableState.update { it.copy(addCandidatesLoading = false, addCandidatesError = true) }
                        }
                    }
                }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun loadEditablePlaylistsForPicker() {
            if (state.value.pickerLoading) return
            mutableState.update { it.copy(pickerLoading = true, pickerError = false) }
            viewModelScope.launch {
                try {
                    val playlists = repository.editablePlaylists().filterNot { it.uuid == routeUuid }
                    mutableState.update { it.copy(pickerPlaylists = playlists, pickerLoading = false) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(pickerLoading = false, pickerError = true) }
                }
            }
        }

        fun addTrackToPlaylist(song: FavoriteSong) = addSong(routeUuid, song)

        fun addSongToPickedPlaylist(
            targetUuid: String,
            song: FavoriteSong,
        ) = addSong(targetUuid, song)

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun addSong(
            targetUuid: String,
            song: FavoriteSong,
        ) {
            if (song.id in state.value.addingSongIds) return
            mutableState.update { it.copy(addingSongIds = it.addingSongIds + song.id, actionError = false) }
            viewModelScope.launch {
                try {
                    repository.addSong(targetUuid, song.id)
                    mutableState.update {
                        val added = targetUuid == routeUuid && it.songs.none { existing -> existing.id == song.id }
                        val name =
                            if (targetUuid ==
                                routeUuid
                            ) {
                                it.metadata?.name
                            } else {
                                it.pickerPlaylists.find { p -> p.uuid == targetUuid }?.name
                            }
                        it.copy(
                            songs = if (added) it.songs + song else it.songs,
                            total = if (added) (it.total ?: it.songs.size.toLong()) + 1 else it.total,
                            actionNotice = name ?: "",
                        )
                    }
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(actionError = true) }
                } finally {
                    mutableState.update { it.copy(addingSongIds = it.addingSongIds - song.id) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun removeTrackFromPlaylist(song: FavoriteSong) {
            val current = state.value
            val index = current.songs.indexOfFirst { it.id == song.id }
            if (index < 0 || song.id in current.pendingRemoveIds) return
            mutableState.update {
                it.copy(
                    songs = it.songs.filterNot { track -> track.id == song.id },
                    total =
                        it.total?.let { total ->
                            (
                                total -
                                    1
                            ).coerceAtLeast(0)
                        },
                    pendingRemoveIds = it.pendingRemoveIds + song.id,
                    actionError = false,
                )
            }
            viewModelScope.launch {
                try {
                    repository.removeSong(routeUuid, song.id)
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(
                            songs =
                                it.songs.toMutableList().apply {
                                    add(index.coerceAtMost(size), song)
                                },
                            total = it.total?.plus(1),
                            actionError = true,
                        )
                    }
                } finally {
                    mutableState.update { it.copy(pendingRemoveIds = it.pendingRemoveIds - song.id) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun togglePublic() {
            val current = state.value
            val metadata = current.metadata ?: return
            updatePlaylistInfo(
                metadata.name,
                metadata.description.orEmpty(),
                !metadata.isPublic,
                metadata.year,
            )
        }

        fun shufflePlay() {
            val current = state.value
            val tracks = current.songs.filter { it.filePath.isNotBlank() }.shuffled()
            if (tracks.isNotEmpty()) {
                playback.playQueue(routeUuid, tracks, 0, current.metadata?.coverPath)
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun downloadAll() {
            if (state.value.downloadAllPending) return
            mutableState.update { it.copy(downloadAllPending = true, downloadError = false) }
            viewModelScope.launch {
                try {
                    val allSongs = loadAllSongs(state.value.songs)
                    if (allSongs.isEmpty()) return@launch
                    val removeAll = allSongs.all { it.id in state.value.downloadedIds }
                    for (song in allSongs) {
                        if (removeAll) {
                            downloads.remove(song.id)
                        } else if (song.id !in state.value.downloadedIds) {
                            downloads.download(song, state.value.metadata?.name)
                        }
                    }
                    mutableState.update {
                        it.copy(
                            feedbackMessageRes =
                                if (removeAll) R.string.downloads_removed_all else R.string.downloads_saved_all,
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(downloadError = true) }
                } finally {
                    mutableState.update { it.copy(downloadAllPending = false) }
                }
            }
        }

        fun toggleSelectAddCandidate(song: FavoriteSong) {
            if (state.value.songs.any { it.id == song.id }) return
            mutableState.update {
                val next =
                    if (song.id in it.selectedAddIds) it.selectedAddIds - song.id else it.selectedAddIds + song.id
                it.copy(selectedAddIds = next)
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun addSelectedTracks() {
            val current = state.value
            val ids = current.selectedAddIds.toList()
            if (ids.isEmpty() || current.batchAddingTracks) return
            mutableState.update { it.copy(batchAddingTracks = true, actionError = false) }
            viewModelScope.launch {
                try {
                    editing.addSongs(routeUuid, ids)
                    val candidatesById = current.addCandidates.associateBy { it.id }
                    val addedSongs =
                        ids
                            .mapNotNull { candidatesById[it] }
                            .filter { song -> current.songs.none { it.id == song.id } }
                    mutableState.update {
                        it.copy(
                            songs = it.songs + addedSongs,
                            total = (it.total ?: it.songs.size.toLong()) + addedSongs.size,
                            selectedAddIds = emptySet(),
                            managementSuccessTick = it.managementSuccessTick + 1,
                        )
                    }
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(actionError = true) }
                } finally {
                    mutableState.update { it.copy(batchAddingTracks = false) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun searchArtistsForTrack(query: String) {
            artistSearchJob?.cancel()
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                mutableState.update { it.copy(artistSuggestions = emptyList(), artistSuggestionsLoading = false) }
                return
            }
            mutableState.update { it.copy(artistSuggestionsLoading = true) }
            artistSearchJob =
                viewModelScope.launch {
                    try {
                        delay(ARTIST_DEBOUNCE_MS)
                        val results = editing.searchArtists(trimmed, ARTIST_SUGGESTION_LIMIT)
                        mutableState.update { it.copy(artistSuggestions = results, artistSuggestionsLoading = false) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        mutableState.update {
                            it.copy(
                                artistSuggestions = emptyList(),
                                artistSuggestionsLoading = false,
                            )
                        }
                    }
                }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun updateTrackMetadata(
            songId: Long,
            title: String,
            artistUuids: List<String>,
        ) {
            val trimmedTitle = title.trim()
            if (trimmedTitle.isEmpty() || artistUuids.isEmpty() || state.value.managementPending) return
            mutableState.update { it.copy(managementPending = true, managementError = false) }
            viewModelScope.launch {
                try {
                    editing.updateSong(songId, trimmedTitle, artistUuids)
                    mutableState.update { state ->
                        val existingNames =
                            state.songs
                                .firstOrNull { it.id == songId }
                                ?.artists
                                .orEmpty()
                        val known = (existingNames + state.artistSuggestions).associateBy { it.uuid }
                        val resolvedArtists =
                            artistUuids
                                .map { uuid ->
                                    known[uuid] ?: ru.zpotify.core.data
                                        .FavoriteArtist(uuid, "")
                                }.filter { it.name.isNotBlank() }
                        state.copy(
                            songs =
                                state.songs.map { song ->
                                    if (song.id == songId) {
                                        song.copy(
                                            title = trimmedTitle,
                                            artists = resolvedArtists.ifEmpty { song.artists },
                                        )
                                    } else {
                                        song
                                    }
                                },
                            managementSuccessTick = state.managementSuccessTick + 1,
                        )
                    }
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(managementError = true) }
                } finally {
                    mutableState.update { it.copy(managementPending = false) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun sendToTelegram(song: FavoriteSong) {
            if (song.id in state.value.sendingTelegramIds) return
            mutableState.update { it.copy(sendingTelegramIds = it.sendingTelegramIds + song.id, actionError = false) }
            viewModelScope.launch {
                try {
                    editing.sendSongToTelegram(song.id)
                    mutableState.update { it.copy(feedbackMessageRes = R.string.sent_to_telegram) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(actionError = true) }
                } finally {
                    mutableState.update { it.copy(sendingTelegramIds = it.sendingTelegramIds - song.id) }
                }
            }
        }

        private var reorderSnapshot: List<FavoriteSong>? = null

        fun setReorderEnabled(enabled: Boolean) {
            if (!enabled && state.value.reorderPending) return
            mutableState.update { it.copy(reorderEnabled = enabled) }
        }

        fun beginTrackReorder() {
            if (!state.value.reorderEnabled) return
            if (reorderSnapshot == null) reorderSnapshot = state.value.songs
        }

        fun previewTrackReorder(
            songId: Long,
            targetIndex: Int,
        ) {
            val current = state.value.songs
            val fromIndex = current.indexOfFirst { it.id == songId }
            if (fromIndex < 0 || targetIndex !in current.indices || fromIndex == targetIndex) return
            val next =
                current.toMutableList().apply {
                    add(targetIndex, removeAt(fromIndex))
                }
            mutableState.update { it.copy(songs = next) }
        }

        fun commitTrackOrder() {
            val snapshot = reorderSnapshot ?: return
            reorderSnapshot = null
            val orderedNow = state.value.songs
            if (snapshot.map { it.id } == orderedNow.map { it.id }) return
            viewModelScope.launch {
                mutableState.update { it.copy(reorderPending = true, actionError = false) }
                try {
                    val loadedBefore = snapshot.map { it.id }.toSet()
                    val orderedLoadedIds = orderedNow.map { it.id }
                    val extraIds = mutableListOf<Long>()
                    var offset = snapshot.size.toLong()
                    val total = state.value.total ?: snapshot.size.toLong()
                    var pages = 0
                    while (offset < total && pages < MAX_ORDER_FETCH_PAGES) {
                        val page = repository.songs(routeUuid, offset, PLAYLIST_PAGE_SIZE)
                        val newIds = page.songs.map { it.id }.filter { it !in loadedBefore && it !in extraIds }
                        if (page.songs.isEmpty() || newIds.isEmpty()) break
                        extraIds += newIds
                        offset += page.songs.size
                        pages++
                    }
                    editing.changeSongsOrder(routeUuid, orderedLoadedIds + extraIds)
                    sessionState.invalidateLibrary()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(songs = snapshot, actionError = true) }
                } finally {
                    mutableState.update { it.copy(reorderPending = false) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private suspend fun loadAllSongs(loaded: List<FavoriteSong>): List<FavoriteSong> {
            val result = loaded.toMutableList()
            val seen = result.map { it.id }.toMutableSet()
            var offset = result.size.toLong()
            val total = state.value.total ?: result.size.toLong()
            var pages = 0
            while (offset < total && pages < MAX_ORDER_FETCH_PAGES) {
                val page = repository.songs(routeUuid, offset, PLAYLIST_PAGE_SIZE)
                val fresh = page.songs.filter { seen.add(it.id) }
                if (page.songs.isEmpty()) break
                result += fresh
                offset += page.songs.size
                pages++
            }
            return result
        }

        fun shareUrl(): String {
            val uuid = state.value.metadata?.uuid ?: return serverConfigStore.config.value.origin()
            val origin = serverConfigStore.config.value.origin()
            val isAlbum =
                state.value.metadata
                    ?.artists
                    ?.isNotEmpty() == true
            return if (isAlbum) "$origin/album/$uuid" else "$origin/playlist/$uuid"
        }

        fun dismissFeedback() {
            mutableState.update { it.copy(feedbackMessageRes = null) }
        }

        fun dismissActionNotice() {
            mutableState.update { it.copy(actionNotice = null) }
        }

        fun dismissActionError() {
            mutableState.update { it.copy(actionError = false) }
        }

        fun playerSelection(songId: Long): PlaylistPlayerSelection? = state.value.playerSelection(songId)

        fun artworkUrl(path: String?): String? = repository.artworkUrl(path)

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun loadLibraryMembership() {
            viewModelScope.launch {
                try {
                    val ids = repository.libraryMembership()
                    currentCoroutineContext().ensureActive()
                    mutableState.update { it.copy(legacyLibraryIds = ids) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                }
            }
        }
    }

object NoOpPlaylistEditingRepository : PlaylistEditingRepository

internal object NoOpArtistRepository : ArtistRepository {
    override suspend fun page(uuid: String): ArtistPageData =
        throw UnsupportedOperationException("No artist repository")

    override suspend fun setLiked(
        uuid: String,
        liked: Boolean,
    ) = Unit

    override suspend fun updateArtist(
        uuid: String,
        name: String,
        avatarFileId: Long?,
        backgroundFileId: Long?,
    ): ArtistMediaUpdate = throw UnsupportedOperationException("No artist repository")

    override suspend fun listLikedArtists(limit: Int): List<FavoriteArtist> = emptyList()

    override fun artworkUrl(path: String?): String? = path
}

internal object NoOpSearchRepository : SearchRepository {
    override suspend fun search(query: String) = SearchResults()

    override suspend fun recordQuery(query: String) = Unit

    override suspend fun recordFinding(
        query: String,
        findingType: String,
        findingId: String,
        name: String,
        coverPath: String?,
    ) = Unit

    override suspend fun history(): List<SearchHistoryItem> = emptyList()

    override fun artworkUrl(path: String?): String? = null
}

private val DefaultFallbackServer = ServerConfig("zpotify.ru", 443, true)
private const val ARTIST_DEBOUNCE_MS = 250L
private const val ARTIST_SUGGESTION_LIMIT = 12
private const val MAX_ORDER_FETCH_PAGES = 100
