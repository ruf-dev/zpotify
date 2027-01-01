package ru.zpotify.feature.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private class Fake : FavoritesRepository {
        var user = FavoritesUser("user", null, "likes")
        var songsResult = listOf<FavoriteSong>()
        var libraryResult = listOf<FavoritePlaylist>()
        var userError: Throwable? = null
        var songsError: Throwable? = null
        var libraryError: Throwable? = null
        var userGate: CompletableDeferred<Unit>? = null
        var songsGate: CompletableDeferred<Unit>? = null
        var libraryGate: CompletableDeferred<Unit>? = null
        var unlikeGate: CompletableDeferred<Unit>? = null
        val unlikeErrors = mutableMapOf<Long, Throwable>()
        var userCalls = 0
        var songsCalls = 0
        var libraryCalls = 0
        val unlikeCalls = mutableListOf<Long>()

        override suspend fun user(): FavoritesUser {
            userCalls++
            userGate?.await()
            userError?.let { throw it }
            return user
        }

        override suspend fun songs(playlistId: String): List<FavoriteSong> {
            songsCalls++
            songsGate?.await()
            songsError?.let { throw it }
            return songsResult
        }

        override suspend fun playlists(): List<FavoritePlaylist> {
            libraryCalls++
            libraryGate?.await()
            libraryError?.let { throw it }
            return libraryResult
        }

        override suspend fun unlike(
            playlistId: String,
            songId: Long,
        ) {
            unlikeCalls += songId
            unlikeGate?.await()
            unlikeErrors[songId]?.let { throw it }
        }

        override fun artworkUrl(path: String?): String? = path
    }

    @Test
    fun playLikedPlaylistUsesLikedSourceAndLoadedTracks() =
        runTest {
            val songs = listOf(song(1), song(2))
            val fake = Fake().apply { songsResult = songs }
            val playback = RecordingPlayback()
            val viewModel = HomeViewModel(fake, playback = playback)
            advanceUntilIdle()
            viewModel.playLikedPlaylist()
            assertEquals("likes", playback.sourceId)
            assertEquals(songs, playback.tracks)
            assertEquals(0, playback.index)
        }

    private class RecordingPlayback : PlaybackController {
        override val state = MutableStateFlow(PlaybackUiState())
        var sourceId: String? = null
        var tracks: List<FavoriteSong> = emptyList()
        var index = -1

        override fun playQueue(
            sourceId: String,
            tracks: List<FavoriteSong>,
            startIndex: Int,
            fallbackCoverPath: String?,
        ) {
            this.sourceId = sourceId
            this.tracks = tracks
            index = startIndex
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

    @Test
    fun initialStateHasIndependentLayoutMatchedLoadingSections() =
        runTest {
            val fake =
                Fake().apply {
                    userGate = CompletableDeferred()
                    songsGate = CompletableDeferred()
                    libraryGate = CompletableDeferred()
                }

            val viewModel = HomeViewModel(fake)
            runCurrent()

            assertEquals(Section.Loading, viewModel.state.value.albums)
            assertEquals(Section.Loading, viewModel.state.value.songs)
            assertEquals(Section.Loading, viewModel.state.value.playlists)
            assertTrue(viewModel.state.value.userLoading)
            fake.userGate?.complete(Unit)
            fake.songsGate?.complete(Unit)
            fake.libraryGate?.complete(Unit)
        }

    @Test
    fun contentPartitionsLibraryInApprovedOrder() =
        runTest {
            val album = playlist("album", withArtist = true)
            val saved = playlist("playlist")
            val fake =
                Fake().apply {
                    libraryResult = listOf(saved, album)
                    songsResult = listOf(song(1), song(2))
                }

            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            assertEquals(Section.Content(listOf(album)), viewModel.state.value.albums)
            assertEquals(Section.Content(listOf(song(1), song(2))), viewModel.state.value.songs)
            assertEquals(Section.Content(listOf(saved)), viewModel.state.value.playlists)
            assertEquals(fake.user, viewModel.state.value.user)
            assertFalse(viewModel.state.value.userLoading)
        }

    @Test
    fun partialSongFailurePreservesLibraryAndRetriesIndependently() =
        runTest {
            val album = playlist("album", withArtist = true)
            val fake =
                Fake().apply {
                    songsError = IOException("offline")
                    libraryResult = listOf(album)
                }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.songs is Section.Error)
            assertEquals(Section.Content(listOf(album)), viewModel.state.value.albums)
            assertEquals(fake.user, viewModel.state.value.user)
            assertFalse(viewModel.state.value.userLoading)

            fake.songsError = null
            fake.songsResult = listOf(song(7))
            viewModel.retrySongs()
            advanceUntilIdle()

            assertEquals(Section.Content(listOf(song(7))), viewModel.state.value.songs)
            assertEquals(Section.Content(listOf(album)), viewModel.state.value.albums)
            assertEquals(1, fake.libraryCalls)
            assertEquals(1, fake.userCalls)
        }

    @Test
    fun libraryFailurePreservesSongsAndCanRetry() =
        runTest {
            val fake =
                Fake().apply {
                    songsResult = listOf(song(1))
                    libraryError = IOException("offline")
                }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.albums is Section.Error)
            assertTrue(viewModel.state.value.playlists is Section.Error)
            assertEquals(Section.Content(listOf(song(1))), viewModel.state.value.songs)

            fake.libraryError = null
            fake.libraryResult = listOf(playlist("playlist"))
            viewModel.retryLibrary()
            advanceUntilIdle()

            assertEquals(Section.Content(emptyList<FavoritePlaylist>()), viewModel.state.value.albums)
            assertEquals(Section.Content(fake.libraryResult), viewModel.state.value.playlists)
            assertEquals(1, fake.songsCalls)
        }

    @Test
    fun duplicateRetriesShareInFlightRequests() =
        runTest {
            val songsGate = CompletableDeferred<Unit>()
            val libraryGate = CompletableDeferred<Unit>()
            val fake =
                Fake().apply {
                    this.songsGate = songsGate
                    this.libraryGate = libraryGate
                }
            val viewModel = HomeViewModel(fake)
            runCurrent()

            viewModel.retrySongs()
            viewModel.retrySongs()
            viewModel.retryLibrary()
            viewModel.retryLibrary()
            runCurrent()

            assertEquals(1, fake.userCalls)
            assertEquals(1, fake.songsCalls)
            assertEquals(1, fake.libraryCalls)
            songsGate.complete(Unit)
            libraryGate.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun cancellationDoesNotBecomeErrorOrBlockLaterRetry() =
        runTest {
            val fake = Fake().apply { songsError = CancellationException("cancelled") }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            assertEquals(Section.Loading, viewModel.state.value.songs)
            assertFalse(viewModel.state.value.userLoading)

            fake.songsError = null
            fake.songsResult = listOf(song(9))
            viewModel.retrySongs()
            advanceUntilIdle()

            assertEquals(Section.Content(listOf(song(9))), viewModel.state.value.songs)
        }

    @Test
    fun optimisticUnlikeRejectsDuplicatesAndRestoresOriginalPosition() =
        runTest {
            val first = song(1)
            val second = song(2)
            val gate = CompletableDeferred<Unit>()
            val fake =
                Fake().apply {
                    songsResult = listOf(first, second)
                    unlikeGate = gate
                    unlikeErrors[first.id] = IOException("offline")
                }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            viewModel.unlike(first)
            viewModel.unlike(first)

            assertEquals(Section.Content(listOf(second)), viewModel.state.value.songs)
            assertEquals(listOf(first.id), fake.unlikeCalls)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(Section.Content(listOf(first, second)), viewModel.state.value.songs)
            assertTrue(viewModel.state.value.unlikeError)
            viewModel.dismissUnlikeError()
            assertFalse(viewModel.state.value.unlikeError)
        }

    @Test
    fun successfulUnlikeRemainsRemoved() =
        runTest {
            val liked = song(1)
            val fake = Fake().apply { songsResult = listOf(liked) }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            viewModel.unlike(liked)
            advanceUntilIdle()

            assertEquals(listOf(liked.id), fake.unlikeCalls)
            assertEquals(Section.Content(emptyList<FavoriteSong>()), viewModel.state.value.songs)
            assertFalse(viewModel.state.value.unlikeError)
        }

    @Test
    fun concurrentUnlikeFailureDoesNotRestoreSuccessfulRemoval() =
        runTest {
            val first = song(1)
            val second = song(2)
            val third = song(3)
            val fake =
                Fake().apply {
                    songsResult = listOf(first, second, third)
                    unlikeErrors[first.id] = IOException("offline")
                }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()

            viewModel.unlike(first)
            viewModel.unlike(second)
            advanceUntilIdle()

            assertEquals(listOf(first.id, second.id), fake.unlikeCalls)
            assertEquals(Section.Content(listOf(first, third)), viewModel.state.value.songs)
            assertTrue(viewModel.state.value.unlikeError)
        }

    @Test
    fun retryWhileUnlikeIsPendingDoesNotResurrectSong() =
        runTest {
            val liked = song(1)
            val gate = CompletableDeferred<Unit>()
            val fake =
                Fake().apply {
                    songsResult = listOf(liked)
                    unlikeGate = gate
                }
            val viewModel = HomeViewModel(fake)
            advanceUntilIdle()
            viewModel.unlike(liked)
            runCurrent()

            fake.songsResult = listOf(liked, song(2))
            viewModel.retrySongs()
            advanceUntilIdle()

            assertEquals(Section.Content(listOf(song(2))), viewModel.state.value.songs)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(Section.Content(listOf(song(2))), viewModel.state.value.songs)
        }

    @Test
    fun unlikeBeforeUserLoadsHasNoEffect() =
        runTest {
            val userGate = CompletableDeferred<Unit>()
            val fake =
                Fake().apply {
                    this.userGate = userGate
                    songsResult = listOf(song(1))
                }
            val viewModel = HomeViewModel(fake)
            runCurrent()

            viewModel.unlike(song(1))

            assertTrue(fake.unlikeCalls.isEmpty())
            assertNull(viewModel.state.value.user)
            userGate.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun detailMutationsInvalidateHomeSections() =
        runTest {
            val sessionState = PlaylistSessionState()
            val fake = Fake()
            val viewModel = HomeViewModel(fake, sessionState)
            advanceUntilIdle()
            assertEquals(1, fake.libraryCalls)
            assertEquals(1, fake.songsCalls)

            sessionState.invalidateLibrary()
            advanceUntilIdle()
            assertEquals(2, fake.libraryCalls)

            sessionState.invalidateLiked()
            advanceUntilIdle()
            assertEquals(2, fake.songsCalls)
            assertTrue(viewModel.state.value.albums is Section.Content)
        }

    private fun song(id: Long) = FavoriteSong(id, "Song $id", emptyList(), 42, "audio-$id", id, null)

    private fun playlist(
        uuid: String,
        withArtist: Boolean = false,
    ) = FavoritePlaylist(
        uuid = uuid,
        name = uuid,
        artists = if (withArtist) listOf(FavoriteArtist("artist", "Artist")) else emptyList(),
        description = null,
        songCount = 1,
        coverPath = null,
        year = null,
        kind = 1,
    )
}
