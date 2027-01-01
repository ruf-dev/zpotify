package ru.zpotify.feature.downloads

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.DownloadRepository
import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSongPage
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    data class SelectCall(
        val sourceId: String,
        val tracks: List<FavoriteSong>,
        val index: Int,
        val fallbackCoverPath: String?,
    )

    private class FakeDownloadRepository(
        initial: List<DownloadedSong>,
    ) : DownloadRepository {
        private val mutableDownloads = MutableStateFlow(initial)
        override val downloads: StateFlow<List<DownloadedSong>> = mutableDownloads.asStateFlow()
        private val mutableActiveSongIds = MutableStateFlow<Set<Long>>(emptySet())
        override val activeSongIds: StateFlow<Set<Long>> = mutableActiveSongIds.asStateFlow()
        val removedIds = mutableListOf<Long>()
        var removeError: Throwable? = null

        override fun localFileFor(songId: Long): String? = downloads.value.find { it.song.id == songId }?.localFilePath

        override fun localCoverFor(songId: Long): String? =
            downloads.value.find { it.song.id == songId }?.localCoverPath

        override suspend fun download(
            song: FavoriteSong,
            sourcePlaylistName: String?,
        ) = Unit

        override suspend fun remove(songId: Long) {
            removeError?.let { throw it }
            removedIds += songId
            mutableDownloads.value = mutableDownloads.value.filterNot { it.song.id == songId }
        }

        fun setActiveIds(ids: Set<Long>) {
            mutableActiveSongIds.value = ids
        }
    }

    private class FakePlaybackController(
        initial: PlaybackUiState = PlaybackUiState(),
    ) : PlaybackController {
        private val mutableState = MutableStateFlow(initial)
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
        var user: FavoritesUser = FavoritesUser("Alex", null, "likes")
        var userError: Throwable? = null

        override suspend fun user(): FavoritesUser {
            userError?.let { throw it }
            return user
        }

        override suspend fun playlist(uuid: String): FavoritePlaylist =
            FavoritePlaylist(uuid, "Playlist", emptyList(), null, 0, null, null, 1)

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
    fun uiStateReflectsDownloadsActiveIdsPlaybackAndUser() =
        runTest {
            val item1 = downloaded(1, "Night Drive")
            val item2 = downloaded(2, "Static Bloom")
            val downloads = FakeDownloadRepository(listOf(item1, item2))
            downloads.setActiveIds(setOf(2L))
            val playback = FakePlaybackController(PlaybackUiState(currentSong = item1.song, isPlaying = true))
            val playlists = FakePlaylistRepository().apply { user = FavoritesUser("Alex", null, "likes") }
            val viewModel = DownloadsViewModel(downloads, playback, playlists)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            var state = viewModel.uiState.value
            assertEquals(listOf(item1, item2), state.downloads)
            assertEquals(setOf(2L), state.activeSongIds)
            assertEquals(1L, state.currentSongId)
            assertTrue(state.isPlaying)
            assertFalse(state.isBuffering)
            assertEquals(FavoritesUser("Alex", null, "likes"), state.user)
            assertFalse(state.userLoading)

            downloads.setActiveIds(emptySet())
            playback.emit(PlaybackUiState(currentSong = item2.song, isPlaying = false, isBuffering = true))
            advanceUntilIdle()

            state = viewModel.uiState.value
            assertEquals(emptySet<Long>(), state.activeSongIds)
            assertEquals(2L, state.currentSongId)
            assertFalse(state.isPlaying)
            assertTrue(state.isBuffering)
        }

    @Test
    fun playOrToggleDelegatesToSelectTrackWithDownloadsSource() =
        runTest {
            val item1 = downloaded(1, "Night Drive")
            val blankPath = downloaded(2, "Corrupt Entry").copy(song = song(2, "Corrupt Entry").copy(filePath = " "))
            val item3 = downloaded(3, "Offline Anthem")
            val downloads = FakeDownloadRepository(listOf(item1, blankPath, item3))
            val playback = FakePlaybackController()
            val viewModel = DownloadsViewModel(downloads, playback, FakePlaylistRepository())
            advanceUntilIdle()

            viewModel.playOrToggle(item3)

            val call = playback.selectCalls.single()
            assertEquals("downloads", call.sourceId)
            assertEquals(listOf(1L, 3L), call.tracks.map { it.id })
            assertEquals(1, call.index)
            assertNull(call.fallbackCoverPath)

            viewModel.playOrToggle(blankPath)
            assertEquals(1, playback.selectCalls.size)
        }

    @Test
    fun removeDelegatesToRepositoryAndUpdatesDownloads() =
        runTest {
            val item1 = downloaded(1, "Night Drive")
            val item2 = downloaded(2, "Static Bloom")
            val downloads = FakeDownloadRepository(listOf(item1, item2))
            val viewModel = DownloadsViewModel(downloads, FakePlaybackController(), FakePlaylistRepository())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.remove(2L)
            advanceUntilIdle()

            assertEquals(listOf(2L), downloads.removedIds)
            assertEquals(listOf(item1), viewModel.uiState.value.downloads)
        }

    @Test
    fun userLoadFailureIsNonFatal() =
        runTest {
            val playlists = FakePlaylistRepository().apply { userError = IOException("offline") }
            val viewModel =
                DownloadsViewModel(
                    FakeDownloadRepository(listOf(downloaded(1, "Night Drive"))),
                    FakePlaybackController(),
                    playlists,
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.user)
            assertFalse(state.userLoading)
            assertEquals(1, state.downloads.size)
        }

    private fun song(
        id: Long,
        title: String,
    ) = FavoriteSong(
        id = id,
        title = title,
        artists = listOf(FavoriteArtist("artist-$id", "Aurora")),
        durationSec = 180,
        filePath = "tracks/$id.mp3",
        fileId = id,
        coverPath = null,
    )

    private fun downloaded(
        id: Long,
        title: String,
    ) = DownloadedSong(
        song = song(id, title),
        localFilePath = "/data/downloads/$id.mp3",
        localCoverPath = null,
        sourcePlaylistName = "Favorites",
        downloadedAtEpochMs = id * 1_000L,
    )
}
