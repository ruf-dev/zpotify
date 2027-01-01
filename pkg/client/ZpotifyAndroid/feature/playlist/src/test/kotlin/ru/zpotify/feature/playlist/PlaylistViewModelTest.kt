package ru.zpotify.feature.playlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.ArtistDetails
import ru.zpotify.core.data.ArtistMediaUpdate
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.PlaylistSongPage
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private class Fake : PlaylistRepository {
        var user = FavoritesUser("alex", null, "likes")
        var playlist = Companion.playlist("playlist")
        var cachedMetadata: FavoritePlaylist? = null
        var cachedPage: PlaylistSongPage? = null
        var playlistError: Throwable? = null
        var playlistGate: CompletableDeferred<Unit>? = null
        val pages = mutableMapOf<Long, PlaylistSongPage>()
        val pageErrors = mutableMapOf<Long, Throwable>()
        val pageGates = mutableMapOf<Long, CompletableDeferred<Unit>>()
        var likedIds = setOf<Long>()
        var likedError: Throwable? = null
        var membershipGate: CompletableDeferred<Unit>? = null
        var libraryIds = setOf<String>()
        var followError: Throwable? = null
        var unfollowError: Throwable? = null
        val likeErrors = mutableMapOf<Long, Throwable>()
        val unlikeErrors = mutableMapOf<Long, Throwable>()
        var followGate: CompletableDeferred<Unit>? = null
        var unfollowGate: CompletableDeferred<Unit>? = null
        var likeGate: CompletableDeferred<Unit>? = null
        val songOffsets = mutableListOf<Long>()
        val follows = mutableListOf<String>()
        val unfollows = mutableListOf<String>()
        val likes = mutableListOf<Long>()
        val unlikes = mutableListOf<Long>()
        var userCalls = 0

        override fun cachedPlaylist(uuid: String): FavoritePlaylist? = cachedMetadata

        override suspend fun cachedSongs(
            uuid: String,
            limit: Long,
        ): PlaylistSongPage? = cachedPage

        override suspend fun user(): FavoritesUser {
            userCalls++
            return user
        }

        override suspend fun playlist(uuid: String): FavoritePlaylist {
            playlistGate?.await()
            playlistError?.let { throw it }
            return playlist
        }

        override suspend fun songs(
            uuid: String,
            offset: Long,
            limit: Long,
        ): PlaylistSongPage {
            songOffsets += offset
            pageGates[offset]?.await()
            pageErrors[offset]?.let { throw it }
            return pages[offset] ?: PlaylistSongPage(emptyList(), 0)
        }

        override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> {
            membershipGate?.await()
            likedError?.let { throw it }
            return likedIds
        }

        override suspend fun libraryMembership(): Set<String> = libraryIds

        override suspend fun follow(uuid: String) {
            follows += uuid
            followGate?.await()
            followError?.let { throw it }
        }

        override suspend fun unfollow(uuid: String) {
            unfollows += uuid
            unfollowGate?.await()
            unfollowError?.let { throw it }
        }

        override suspend fun like(
            likedPlaylistId: String,
            songId: Long,
        ) {
            likes += songId
            likeGate?.await()
            likeErrors[songId]?.let { throw it }
        }

        override suspend fun unlike(
            likedPlaylistId: String,
            songId: Long,
        ) {
            unlikes += songId
            unlikeErrors[songId]?.let { throw it }
        }

        override fun artworkUrl(path: String?): String? = path
    }

    @Test
    fun metadataAndSongsHaveIndependentInitialStates() =
        runTest {
            val fake =
                Fake().apply {
                    playlistGate = CompletableDeferred()
                    pageGates[0] = CompletableDeferred()
                    membershipGate = CompletableDeferred()
                }
            val viewModel = viewModel(fake)
            runCurrent()

            assertEquals(PlaylistMetadataStatus.Loading, viewModel.state.value.metadataStatus)
            assertEquals(PlaylistSongsStatus.Loading, viewModel.state.value.songsStatus)
            fake.playlistGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(PlaylistMetadataStatus.Content, viewModel.state.value.metadataStatus)
            assertEquals(PlaylistSongsStatus.Loading, viewModel.state.value.songsStatus)

            fake.pages[0] = page(0, 2, 2)
            fake.pageGates[0]?.complete(Unit)
            advanceUntilIdle()
            assertEquals(PlaylistSongsStatus.Content, viewModel.state.value.songsStatus)
            assertEquals(LikedMembershipStatus.Loading, viewModel.state.value.membershipStatus)
            fake.membershipGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(LikedMembershipStatus.Known, viewModel.state.value.membershipStatus)
        }

    @Test
    fun pagesUseNaturalTotalAndMinutesOnlyAfterCompletion() =
        runTest {
            val fake =
                Fake().apply {
                    pages[0] = page(0, 100, 102)
                    pages[100] = page(100, 2, 102)
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()

            assertEquals(100, viewModel.state.value.songs.size)
            assertEquals(102L, viewModel.state.value.totalTracks)
            assertNull(viewModel.state.value.totalMinutes)
            assertTrue(viewModel.state.value.hasMorePages)

            viewModel.loadNextPage()
            advanceUntilIdle()

            assertEquals(listOf(0L, 100L), fake.songOffsets)
            assertEquals(102, viewModel.state.value.songs.size)
            assertTrue(viewModel.state.value.allTracksLoaded)
            assertFalse(viewModel.state.value.hasMorePages)
            assertEquals(102L, viewModel.state.value.totalMinutes)
            val selection = viewModel.playerSelection(101)
            assertEquals("playlist", selection?.sourceId)
            assertEquals(102, selection?.orderedTracks?.size)
            assertEquals(101, selection?.selectedIndex)
            assertFalse(selection?.remainingPages ?: true)
            assertEquals("cover.jpg", selection?.fallbackCoverPath)
        }

    @Test
    fun appendFailureRetriesSameOffsetWithoutDuplicates() =
        runTest {
            val fake =
                Fake().apply {
                    pages[0] = page(0, 100, 102)
                    pageErrors[100] = IOException("offline")
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()
            viewModel.loadNextPage()
            advanceUntilIdle()

            assertEquals(100, viewModel.state.value.songs.size)
            assertEquals(100L, viewModel.state.value.nextOffset)
            assertTrue(viewModel.state.value.appendError)
            fake.pageErrors.remove(100)
            fake.pages[100] =
                page(100, 2, 102).let {
                    it.copy(songs = it.songs + song(1))
                }
            viewModel.retrySongs()
            advanceUntilIdle()

            assertEquals(listOf(0L, 100L, 100L), fake.songOffsets)
            assertEquals(
                102,
                viewModel.state.value.songs
                    .map { it.id }
                    .distinct()
                    .size,
            )
            assertEquals(102, viewModel.state.value.songs.size)
            assertFalse(viewModel.state.value.appendError)
        }

    @Test
    fun duplicatePageRowsTerminateWithoutChangingOrder() =
        runTest {
            val fake =
                Fake().apply {
                    pages[0] = PlaylistSongPage(listOf(song(1), song(1), song(2)), 3)
                    pages[2] = PlaylistSongPage(listOf(song(2)), 3)
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()
            assertEquals(
                listOf(1L, 2L),
                viewModel.state.value.songs
                    .map { it.id },
            )

            viewModel.loadNextPage()
            advanceUntilIdle()

            assertEquals(
                listOf(1L, 2L),
                viewModel.state.value.songs
                    .map { it.id },
            )
            assertEquals(3L, viewModel.state.value.nextOffset)
            assertTrue(viewModel.state.value.isListEnded)
            assertTrue(viewModel.state.value.allTracksLoaded)
        }

    @Test
    fun duplicatePageRequestsAreSuppressed() =
        runTest {
            val fake =
                Fake().apply {
                    pages[0] = page(0, 100, 102)
                    pageGates[100] = CompletableDeferred()
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()

            viewModel.loadNextPage()
            viewModel.loadNextPage()
            viewModel.retrySongs()
            runCurrent()

            assertEquals(listOf(0L, 100L), fake.songOffsets)
            fake.pages[100] = page(100, 2, 102)
            fake.pageGates[100]?.complete(Unit)
            advanceUntilIdle()
            assertEquals(102, viewModel.state.value.songs.size)
        }

    @Test
    fun canceledInitialResponseDoesNotUpdateState() =
        runTest {
            val fake =
                Fake().apply {
                    pageGates[0] = CompletableDeferred()
                }
            val viewModel = viewModel(fake)
            runCurrent()
            viewModel.viewModelScope.cancel()

            fake.pages[0] = page(0, 2, 2)
            fake.pageGates[0]?.complete(Unit)
            advanceUntilIdle()

            assertEquals(PlaylistSongsStatus.Loading, viewModel.state.value.songsStatus)
            assertTrue(
                viewModel.state.value.songs
                    .isEmpty(),
            )
        }

    @Test
    fun metadataErrorsAreDistinctAndRetryable() =
        runTest {
            val fake = Fake().apply { playlistError = StatusException(Status.NOT_FOUND) }
            val viewModel = viewModel(fake)
            advanceUntilIdle()
            assertEquals(PlaylistMetadataStatus.NotFound, viewModel.state.value.metadataStatus)

            fake.playlistError = IOException("offline")
            viewModel.retryMetadata()
            advanceUntilIdle()
            assertEquals(PlaylistMetadataStatus.Error, viewModel.state.value.metadataStatus)

            fake.playlistError = null
            viewModel.retryMetadata()
            advanceUntilIdle()
            assertEquals(PlaylistMetadataStatus.Content, viewModel.state.value.metadataStatus)
        }

    @Test
    fun saveDuplicateFailureRollsBackAndSuccessInvalidatesLibrary() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val sessionState = PlaylistSessionState()
            val fake =
                Fake().apply {
                    playlist = playlist("playlist", saved = false)
                    followGate = gate
                    followError = IOException("offline")
                }
            val viewModel = viewModel(fake, sessionState)
            advanceUntilIdle()

            viewModel.toggleSave()
            viewModel.toggleSave()
            assertTrue(viewModel.state.value.isSaved)
            assertTrue(viewModel.state.value.savePending)
            assertEquals(listOf("playlist"), fake.follows)
            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isSaved)
            assertTrue(viewModel.state.value.saveError)
            assertFalse(viewModel.state.value.savePending)
            assertEquals(0L, sessionState.libraryVersion.value)

            fake.followError = null
            viewModel.toggleSave()
            advanceUntilIdle()
            assertTrue(viewModel.state.value.isSaved)
            assertEquals(1L, sessionState.libraryVersion.value)
        }

    @Test
    fun privateKnownSavedAlwaysAllowsUnsave() =
        runTest {
            val fake =
                Fake().apply {
                    playlist = playlist("private", saved = true, public = false)
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.saveVisible)
            viewModel.toggleSave()
            advanceUntilIdle()

            assertEquals(listOf("private"), fake.unfollows)
            assertFalse(viewModel.state.value.isSaved)
        }

    @Test
    fun heartsWaitForMembershipAndRollbackOnFailure() =
        runTest {
            val membershipGate = CompletableDeferred<Unit>()
            val likeGate = CompletableDeferred<Unit>()
            val sessionState = PlaylistSessionState()
            val fake =
                Fake().apply {
                    this.membershipGate = membershipGate
                    this.likeGate = likeGate
                    likeErrors[7] = IOException("offline")
                }
            val viewModel = viewModel(fake, sessionState)
            advanceUntilIdle()

            viewModel.toggleLike(7)
            assertTrue(fake.likes.isEmpty())
            membershipGate.complete(Unit)
            advanceUntilIdle()
            viewModel.toggleLike(7)
            viewModel.toggleLike(7)
            assertTrue(
                viewModel.state.value.likedSongIds
                    .contains(7),
            )
            assertEquals(listOf(7L), fake.likes)

            likeGate.complete(Unit)
            advanceUntilIdle()
            assertFalse(
                viewModel.state.value.likedSongIds
                    .contains(7),
            )
            assertTrue(
                viewModel.state.value.likeErrorIds
                    .contains(7),
            )
            assertTrue(
                viewModel.state.value.pendingLikeIds
                    .isEmpty(),
            )
            assertEquals(0L, sessionState.likedVersion.value)

            fake.likeErrors.clear()
            viewModel.toggleLike(7)
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.likedSongIds
                    .contains(7),
            )
            assertEquals(1L, sessionState.likedVersion.value)
        }

    @Test
    fun differentTracksCanMutateConcurrentlyWithPerTrackDuplicatesBlocked() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val fake = Fake().apply { likeGate = gate }
            val viewModel = viewModel(fake)
            advanceUntilIdle()

            viewModel.toggleLike(1)
            viewModel.toggleLike(1)
            viewModel.toggleLike(2)
            runCurrent()

            assertEquals(listOf(1L, 2L), fake.likes)
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.pendingLikeIds
                    .isEmpty(),
            )
        }

    @Test
    fun cachedContentPaintsBeforeNetworkAndRefreshes() =
        runTest {
            val metadataGate = CompletableDeferred<Unit>()
            val songsGate = CompletableDeferred<Unit>()
            val fake =
                Fake().apply {
                    cachedMetadata = playlist.copy(name = "Cached")
                    cachedPage = page(1, 1, 1)
                    playlist = playlist.copy(name = "Fresh")
                    playlistGate = metadataGate
                    pageGates[0] = songsGate
                    pages[0] = page(2, 1, 1)
                }
            val viewModel = viewModel(fake)
            runCurrent()
            assertEquals(
                "Cached",
                viewModel.state.value.metadata
                    ?.name,
            )
            assertEquals(
                listOf(1L),
                viewModel.state.value.songs
                    .map { it.id },
            )
            assertEquals(PlaylistSongsStatus.Content, viewModel.state.value.songsStatus)
            metadataGate.complete(Unit)
            songsGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                "Fresh",
                viewModel.state.value.metadata
                    ?.name,
            )
            assertEquals(
                listOf(2L),
                viewModel.state.value.songs
                    .map { it.id },
            )
        }

    @Test
    fun cachedContentSurvivesNetworkFailure() =
        runTest {
            val fake =
                Fake().apply {
                    cachedMetadata = playlist.copy(name = "Cached")
                    cachedPage = page(1, 1, 1)
                    playlistError = IOException("offline")
                    pageErrors[0] = IOException("offline")
                }
            val viewModel = viewModel(fake)
            advanceUntilIdle()
            assertEquals(
                "Cached",
                viewModel.state.value.metadata
                    ?.name,
            )
            assertEquals(PlaylistMetadataStatus.Content, viewModel.state.value.metadataStatus)
            assertEquals(
                listOf(1L),
                viewModel.state.value.songs
                    .map { it.id },
            )
            assertEquals(PlaylistSongsStatus.Content, viewModel.state.value.songsStatus)
        }

    @Test
    fun reorderDisabledByDefaultAndEnabledByToggle() {
        val fake = Fake()
        val vm = viewModel(fake)
        assertEquals(false, vm.state.value.reorderEnabled)
        vm.beginTrackReorder()
        vm.setReorderEnabled(true)
        assertEquals(true, vm.state.value.reorderEnabled)
        vm.setReorderEnabled(false)
        assertEquals(false, vm.state.value.reorderEnabled)
    }

    @Test
    fun artistAvatarsResolvedViaArtistPageForFirstTwoArtists() =
        runTest {
            val fake = Fake()
            fake.playlist =
                playlist("playlist").copy(
                    artists =
                        listOf(
                            FavoriteArtist("a1", "Sabrina Carpenter"),
                            FavoriteArtist("a2", "Second Artist"),
                            FavoriteArtist("a3", "Third Artist"),
                        ),
                )
            val requested = mutableListOf<String>()
            val artists =
                object : ArtistRepository {
                    override suspend fun page(uuid: String): ArtistPageData {
                        requested += uuid
                        return ArtistPageData(
                            artist =
                                ArtistDetails(
                                    uuid = uuid,
                                    name = uuid,
                                    liked = false,
                                    avatarPath = "avatars/$uuid.jpg?v=1",
                                    backgroundCoverPath = null,
                                    canEdit = false,
                                ),
                            albums = emptyList(),
                            singles = emptyList(),
                            features = emptyList(),
                        )
                    }

                    override suspend fun setLiked(
                        uuid: String,
                        liked: Boolean,
                    ) = Unit

                    override suspend fun updateArtist(
                        uuid: String,
                        name: String,
                        avatarFileId: Long?,
                        backgroundFileId: Long?,
                    ): ArtistMediaUpdate = throw UnsupportedOperationException()

                    override suspend fun listLikedArtists(limit: Int): List<FavoriteArtist> = emptyList()

                    override fun artworkUrl(path: String?): String? = path
                }
            val savedState =
                SavedStateHandle(mapOf(PLAYLIST_UUID_ARGUMENT to "playlist", TRACK_ID_ARGUMENT to 2L))
            val vm = PlaylistViewModel(savedState, fake, PlaylistSessionState(), artistRepository = artists)
            advanceUntilIdle()
            assertEquals(setOf("a1", "a2"), vm.state.value.artistAvatarPaths.keys)
            assertEquals("avatars/a1.jpg?v=1", vm.state.value.artistAvatarPaths["a1"])
            assertEquals(setOf("a1", "a2"), requested.toSet())
        }

    private fun viewModel(
        fake: Fake,
        sessionState: PlaylistSessionState = PlaylistSessionState(),
    ): PlaylistViewModel {
        val savedState = SavedStateHandle(mapOf(PLAYLIST_UUID_ARGUMENT to "playlist", TRACK_ID_ARGUMENT to 2L))
        return PlaylistViewModel(savedState, fake, sessionState)
    }

    private fun page(
        offset: Int,
        count: Int,
        total: Int,
    ): PlaylistSongPage = PlaylistSongPage((0 until count).map { song(offset + it) }, total.toLong())

    private fun song(id: Int) =
        FavoriteSong(
            id = id.toLong(),
            title = "Track $id",
            artists = listOf(FavoriteArtist("artist", "Aurora")),
            durationSec = 60,
            filePath = "$id.mp3",
            fileId = id.toLong(),
            coverPath = null,
        )

    companion object {
        private fun playlist(
            uuid: String,
            saved: Boolean? = null,
            public: Boolean = true,
        ) = FavoritePlaylist(
            uuid = uuid,
            name = "Night Drive",
            artists = emptyList(),
            description = "Late-night synths",
            songCount = 102,
            coverPath = "cover.jpg",
            year = 2025,
            kind = 1,
            isPublic = public,
            isSaved = saved,
            ownerUsername = "alex",
        )
    }
}
