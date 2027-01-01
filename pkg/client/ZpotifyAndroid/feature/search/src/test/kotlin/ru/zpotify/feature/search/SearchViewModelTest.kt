package ru.zpotify.feature.search

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSongPage
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchRepository
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.SearchSectionFilter
import ru.zpotify.core.data.SearchTrack
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule(StandardTestDispatcher())

    data class FindingCall(
        val query: String,
        val findingType: String,
        val findingId: String,
        val name: String,
        val coverPath: String?,
    )

    data class SelectCall(
        val sourceId: String,
        val tracks: List<FavoriteSong>,
        val index: Int,
        val fallbackCoverPath: String?,
    )

    private class FakeSearchRepository : SearchRepository {
        val resultsByQuery = mutableMapOf<String, SearchResults>()
        var defaultResults: SearchResults = SearchResults()
        var searchError: Throwable? = null
        var findingError: Throwable? = null
        var historyItems: List<SearchHistoryItem> = emptyList()
        val nonCancellableGates = mutableMapOf<String, CompletableDeferred<Unit>>()
        val searchedQueries = mutableListOf<String>()
        val recordedQueries = mutableListOf<String>()
        val findings = mutableListOf<FindingCall>()

        override suspend fun search(query: String): SearchResults {
            searchedQueries += query
            val gate = nonCancellableGates[query]
            if (gate != null) {
                withContext(NonCancellable) { gate.await() }
            }
            searchError?.let { throw it }
            return resultsByQuery[query] ?: defaultResults
        }

        override suspend fun recordQuery(query: String) {
            recordedQueries += query
        }

        override suspend fun recordFinding(
            query: String,
            findingType: String,
            findingId: String,
            name: String,
            coverPath: String?,
        ) {
            findingError?.let { throw it }
            findings += FindingCall(query, findingType, findingId, name, coverPath)
        }

        override suspend fun history(): List<SearchHistoryItem> = historyItems

        override fun artworkUrl(path: String?): String? = path?.let { "https://covers.test/$it" }
    }

    private class FakePlaybackController : PlaybackController {
        private val mutableState = MutableStateFlow(PlaybackUiState())
        override val state: StateFlow<PlaybackUiState> = mutableState.asStateFlow()
        val selectCalls = mutableListOf<SelectCall>()

        fun emit(value: PlaybackUiState) {
            mutableState.value = value
        }

        override fun playQueue(
            sourceId: String,
            tracks: List<FavoriteSong>,
            startIndex: Int,
            fallbackCoverPath: String?,
        ) = Unit

        override fun selectTrack(
            sourceId: String,
            tracks: List<FavoriteSong>,
            index: Int,
            fallbackCoverPath: String?,
        ) {
            selectCalls += SelectCall(sourceId, tracks, index, fallbackCoverPath)
        }

        override fun play() = Unit

        override fun pause() = Unit

        override fun togglePlayPause() = Unit

        override fun next() = Unit

        override fun previous() = Unit

        override fun seekToFraction(fraction: Float) = Unit

        override fun seekToPosition(positionMs: Long) = Unit

        override fun clear() = Unit
    }

    private class FakePlaylistRepository : PlaylistRepository {
        var user: FavoritesUser = FavoritesUser("Sabrina", null, "likes")
        var userError: Throwable? = null

        override suspend fun user(): FavoritesUser {
            userError?.let { throw it }
            return user
        }

        override suspend fun playlist(uuid: String): FavoritePlaylist =
            FavoritePlaylist(
                uuid = uuid,
                name = "Playlist $uuid",
                artists = emptyList(),
                description = null,
                songCount = 10,
                coverPath = null,
                year = 2024,
                kind = 1,
            )

        override suspend fun songs(
            uuid: String,
            offset: Long,
            limit: Long,
        ): PlaylistSongPage = PlaylistSongPage(emptyList(), 0)

        override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> = emptySet()

        override suspend fun libraryMembership(): Set<String> = emptySet()

        override suspend fun follow(uuid: String) = Unit

        override suspend fun unfollow(uuid: String) = Unit

        override suspend fun like(
            likedPlaylistId: String,
            songId: Long,
        ) = Unit

        override suspend fun unlike(
            likedPlaylistId: String,
            songId: Long,
        ) = Unit

        override fun artworkUrl(path: String?): String? = path
    }

    @Test
    fun debouncedSearchIgnoresShortQueriesAndFiresOnceAfterDelay() =
        runTest {
            val repo = FakeSearchRepository()
            repo.resultsByQuery["Sabrina"] = fullResults()
            val viewModel = SearchViewModel(repo, FakePlaybackController(), FakePlaylistRepository())
            advanceUntilIdle()

            viewModel.onQueryChange("a")
            viewModel.onQueryChange(" S ")
            advanceTimeBy(DEBOUNCE_MS + 200)
            advanceUntilIdle()

            assertTrue(repo.searchedQueries.isEmpty())
            assertFalse(viewModel.state.value.loading)
            assertNull(viewModel.state.value.results)

            viewModel.onQueryChange("Sa")
            advanceTimeBy(100)
            viewModel.onQueryChange("Sab")
            advanceTimeBy(100)
            viewModel.onQueryChange("Sabrina")
            runCurrent()
            assertTrue(repo.searchedQueries.isEmpty())

            advanceTimeBy(DEBOUNCE_MS + 1)
            advanceUntilIdle()

            assertEquals(listOf("Sabrina"), repo.searchedQueries)
            assertEquals(listOf("Sabrina"), repo.recordedQueries)
            assertEquals("Sabrina", viewModel.state.value.submittedQuery)
            assertFalse(viewModel.state.value.loading)
            assertEquals(fullResults(), viewModel.state.value.results)
        }

    @Test
    fun supersededSlowResponseDoesNotOverwriteLatestResults() =
        runTest {
            val repo = FakeSearchRepository()
            val slowGate = CompletableDeferred<Unit>()
            repo.nonCancellableGates["Slow Query"] = slowGate
            repo.resultsByQuery["Slow Query"] = fullResults().copy(tracks = listOf(track(99, "Slow Track")))
            val freshResults = fullResults().copy(tracks = listOf(track(7, "Fresh Track")))
            repo.resultsByQuery["Fresh Query"] = freshResults
            val viewModel = SearchViewModel(repo, FakePlaybackController(), FakePlaylistRepository())

            viewModel.onQueryChange("Slow Query")
            advanceTimeBy(DEBOUNCE_MS + 1)
            runCurrent()
            assertEquals(listOf("Slow Query"), repo.searchedQueries)

            viewModel.onQueryChange("Fresh Query")
            advanceTimeBy(DEBOUNCE_MS + 1)
            advanceUntilIdle()

            assertEquals(freshResults, viewModel.state.value.results)
            assertEquals("Fresh Query", viewModel.state.value.submittedQuery)

            slowGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(freshResults, viewModel.state.value.results)
            assertEquals("Fresh Query", viewModel.state.value.submittedQuery)
            assertEquals(listOf("Slow Query", "Fresh Query"), repo.searchedQueries)
        }

    @Test
    fun errorStateSetsErrorAndRetryClearsItOnSuccess() =
        runTest {
            val repo = FakeSearchRepository()
            val expected = fullResults()
            repo.resultsByQuery["sabrina"] = expected
            repo.searchError = IOException("offline")
            val viewModel = SearchViewModel(repo, FakePlaybackController(), FakePlaylistRepository())

            viewModel.onQueryChange("sabrina")
            advanceTimeBy(DEBOUNCE_MS + 1)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.error)
            assertFalse(viewModel.state.value.loading)
            assertNull(viewModel.state.value.results)

            repo.searchError = null
            viewModel.retry()
            advanceUntilIdle()

            assertFalse(viewModel.state.value.error)
            assertFalse(viewModel.state.value.loading)
            assertEquals(expected, viewModel.state.value.results)
            assertEquals("sabrina", viewModel.state.value.submittedQuery)
            assertEquals(listOf("sabrina", "sabrina"), repo.searchedQueries)
        }

    @Test
    @Suppress("LongMethod")
    fun selectFilterNarrowsVisibleResultsSections() =
        runTest {
            val repo = FakeSearchRepository().apply { defaultResults = fullResults() }
            val viewModel = SearchViewModel(repo, FakePlaybackController(), FakePlaylistRepository())
            advanceUntilIdle()

            viewModel.selectHistoryQuery("sabrina")
            advanceUntilIdle()

            assertEquals(fullResults(), viewModel.state.value.visibleResults)

            viewModel.selectFilter(SearchSectionFilter.Tracks)
            assertEquals(fullResults().tracks, viewModel.state.value.visibleResults.tracks)
            assertTrue(
                viewModel.state.value.visibleResults.artists
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.albums
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.playlists
                    .isEmpty(),
            )

            viewModel.selectFilter(SearchSectionFilter.Artists)
            assertEquals(fullResults().artists, viewModel.state.value.visibleResults.artists)
            assertTrue(
                viewModel.state.value.visibleResults.tracks
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.albums
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.playlists
                    .isEmpty(),
            )

            viewModel.selectFilter(SearchSectionFilter.Albums)
            assertEquals(fullResults().albums, viewModel.state.value.visibleResults.albums)
            assertTrue(
                viewModel.state.value.visibleResults.tracks
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.artists
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.playlists
                    .isEmpty(),
            )

            viewModel.selectFilter(SearchSectionFilter.Playlists)
            assertEquals(fullResults().playlists, viewModel.state.value.visibleResults.playlists)
            assertTrue(
                viewModel.state.value.visibleResults.tracks
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.artists
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.visibleResults.albums
                    .isEmpty(),
            )

            viewModel.selectFilter(null)
            assertEquals(fullResults(), viewModel.state.value.visibleResults)
        }

    @Test
    fun playTrackUsesVisiblePlayableQueueAndRecordsFindingBestEffort() =
        runTest {
            val first = song(1, "Espresso")
            val blankPath = song(2, "Blank Path").copy(filePath = " ")
            val third = song(3, "Please Please Please")
            val repo =
                FakeSearchRepository().apply {
                    defaultResults =
                        fullResults().copy(
                            tracks =
                                listOf(
                                    SearchTrack(first),
                                    SearchTrack(blankPath),
                                    SearchTrack(third),
                                ),
                        )
                }
            val playback = FakePlaybackController()
            val viewModel = SearchViewModel(repo, playback, FakePlaylistRepository())
            advanceUntilIdle()
            viewModel.onQueryChange("Sabrina")
            advanceTimeBy(DEBOUNCE_MS + 1)
            advanceUntilIdle()

            viewModel.selectFilter(SearchSectionFilter.Tracks)
            viewModel.playTrack(SearchTrack(third))
            advanceUntilIdle()

            val call = playback.selectCalls.single()
            assertEquals("search", call.sourceId)
            assertEquals(listOf(1L, 3L), call.tracks.map { it.id })
            assertEquals(1, call.index)
            assertNull(call.fallbackCoverPath)
            assertEquals(
                FindingCall(
                    query = "Sabrina",
                    findingType = "track",
                    findingId = "3",
                    name = "Please Please Please",
                    coverPath = third.coverPath,
                ),
                repo.findings.single(),
            )

            repo.findingError = IOException("analytics offline")
            viewModel.selectFilter(SearchSectionFilter.Artists)
            viewModel.playTrack(SearchTrack(third))
            advanceUntilIdle()

            val fallbackCall = playback.selectCalls.last()
            assertEquals(listOf(third.id), fallbackCall.tracks.map { it.id })
            assertEquals(0, fallbackCall.index)
        }

    @Test
    fun userProfileAndPlaybackStateAreReflectedAndUserFailureIsNonFatal() =
        runTest {
            val playback = FakePlaybackController()
            val playlists = FakePlaylistRepository().apply { user = FavoritesUser("Sabrina", null, "likes-1") }
            val viewModel = SearchViewModel(FakeSearchRepository(), playback, playlists)
            advanceUntilIdle()

            assertEquals(FavoritesUser("Sabrina", null, "likes-1"), viewModel.state.value.user)
            assertFalse(viewModel.state.value.userLoading)

            playback.emit(PlaybackUiState(currentSong = song(42, "Feather"), isPlaying = true))
            advanceUntilIdle()
            assertEquals(42L, viewModel.state.value.currentSongId)
            assertTrue(viewModel.state.value.isPlaying)

            val failingPlaylists = FakePlaylistRepository().apply { userError = IOException("offline") }
            val failingViewModel = SearchViewModel(FakeSearchRepository(), playback, failingPlaylists)
            advanceUntilIdle()
            assertNull(failingViewModel.state.value.user)
            assertFalse(failingViewModel.state.value.userLoading)
        }

    private fun song(
        id: Long,
        title: String,
    ) = FavoriteSong(
        id = id,
        title = title,
        artists = listOf(FavoriteArtist("artist-$id", "Sabrina Carpenter")),
        durationSec = 180 + id.toInt(),
        filePath = "$id.mp3",
        fileId = id,
        coverPath = null,
    )

    private fun track(
        id: Long,
        title: String,
    ) = SearchTrack(song(id, title), containerUuid = "album-1", containerName = "Short n' Sweet")

    private fun playlistItem(
        uuid: String,
        name: String,
    ) = FavoritePlaylist(
        uuid = uuid,
        name = name,
        artists = listOf(FavoriteArtist("artist-1", "Sabrina Carpenter")),
        description = null,
        songCount = 12,
        coverPath = null,
        year = 2024,
        kind = 1,
    )

    private fun fullResults() =
        SearchResults(
            tracks = listOf(track(1, "Espresso"), track(2, "Please Please Please")),
            artists = listOf(SearchArtist("artist-sab", "Sabrina Carpenter")),
            albums = listOf(playlistItem("album-short", "Short n' Sweet")),
            playlists = listOf(playlistItem("playlist-pop", "Pop Essentials")),
        )

    private companion object {
        const val DEBOUNCE_MS = 350L
    }
}
