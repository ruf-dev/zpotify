package ru.zpotify.feature.artist

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.core.data.ArtistDetails
import ru.zpotify.core.data.ArtistMediaUpdate
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistViewModelTest {
    @Test
    fun loadsArtistPageAndMapsSections() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            try {
                val vm =
                    ArtistViewModel(
                        SavedStateHandle(mapOf(ARTIST_UUID_ARGUMENT to "artist-1")),
                        FakeArtistRepo(),
                    )
                val s = vm.state.value
                assertFalse(s.loading)
                assertEquals("Aurora", s.page?.artist?.name)
                assertEquals(1, s.page?.albums?.size)
                assertEquals(1, s.page?.singles?.size)
                assertEquals(2, s.page?.features?.size)
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun toggleLikeOptimisticallyUpdatesAndRollsBackOnFailure() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            try {
                val repo = FakeArtistRepo(failLike = true)
                val vm =
                    ArtistViewModel(
                        SavedStateHandle(mapOf(ARTIST_UUID_ARGUMENT to "artist-1")),
                        repo,
                    )
                assertTrue(repo.failLike)
                val before =
                    vm.state.value.page!!
                        .artist.liked
                vm.toggleLike()
                assertEquals(
                    before,
                    vm.state.value.page!!
                        .artist.liked,
                )
                assertFalse(vm.state.value.likeInFlight)
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun saveEditUpdatesArtistName() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            try {
                val vm =
                    ArtistViewModel(
                        SavedStateHandle(mapOf(ARTIST_UUID_ARGUMENT to "artist-1")),
                        FakeArtistRepo(),
                    )
                vm.openEdit()
                vm.onEditNameChange("New Name")
                vm.saveEdit()
                assertEquals(
                    "New Name",
                    vm.state.value.page!!
                        .artist.name,
                )
                assertFalse(vm.state.value.editVisible)
            } finally {
                Dispatchers.resetMain()
            }
        }

    private class FakeArtistRepo(
        val failLike: Boolean = false,
    ) : ArtistRepository {
        override suspend fun page(uuid: String): ArtistPageData =
            ArtistPageData(
                artist = ArtistDetails(uuid, "Aurora", false, null, null, true),
                albums =
                    listOf(
                        FavoritePlaylist("a1", "Album", emptyList(), null, 10, null, 2024, 1),
                    ),
                singles = listOf(FavoritePlaylist("s1", "Single", emptyList(), null, 1, null, 2025, 1)),
                features =
                    listOf(
                        FavoriteSong(1, "Track 1", listOf(FavoriteArtist("artist-1", "Aurora")), 120, "p/1", 1, null),
                        FavoriteSong(2, "Track 2", listOf(FavoriteArtist("artist-1", "Aurora")), 180, "p/2", 2, null),
                    ),
            )

        override suspend fun setLiked(
            uuid: String,
            liked: Boolean,
        ) {
            if (failLike) throw IllegalStateException("boom")
        }

        override suspend fun updateArtist(
            uuid: String,
            name: String,
            avatarFileId: Long?,
            backgroundFileId: Long?,
        ): ArtistMediaUpdate = ArtistMediaUpdate(null, null)

        override suspend fun listLikedArtists(limit: Int): List<FavoriteArtist> = emptyList()

        override fun artworkUrl(path: String?): String? = null
    }
}
