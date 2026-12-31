package ru.zpotify.feature.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaylistSessionState

class PlaylistUiStateTest {
    @Test
    fun followVisibilityHonorsSavedPrivateOwnedAndLegacyStates() {
        val user = FavoritesUser("alex", null, "likes")
        assertTrue(state(saved = true, public = false, user = user).saveVisible)
        assertFalse(state(saved = false, public = false, user = user).saveVisible)
        assertFalse(state(saved = null, canEdit = true, owner = "alex", user = user).saveVisible)
        assertTrue(state(saved = null, canEdit = true, owner = "other", user = user).saveVisible)
        assertTrue(state(saved = null, canEdit = true, owner = null, user = user).saveVisible)

        val legacySaved = state(saved = null, public = false, legacyIds = setOf("playlist"), user = user)
        assertTrue(legacySaved.isSaved)
        assertTrue(legacySaved.saveVisible)
        val explicitUnsaved = state(saved = false, legacyIds = setOf("playlist"), user = user)
        assertFalse(explicitUnsaved.isSaved)
        val overridden = state(saved = null, legacyIds = emptySet(), user = user).copy(saveOverride = true)
        assertTrue(overridden.isSaved)
    }

    @Test
    fun totalUsesServerCountAndMinutesRequireAllRows() {
        val partial =
            PlaylistUiState(
                metadata = playlist(),
                total = 102,
                songs = listOf(song(1, 59), song(2, 61)),
                allTracksLoaded = false,
            )
        assertEquals(102L, partial.totalTracks)
        assertNull(partial.totalMinutes)

        val complete = partial.copy(allTracksLoaded = true)
        assertEquals(2L, complete.totalMinutes)
    }

    @Test
    fun playerSelectionUsesOrderedLoadedRowsAndCollectionFallback() {
        val songs = listOf(song(1), song(2), song(3))
        val state =
            PlaylistUiState(
                metadata = playlist(),
                songs = songs,
                songsStatus = PlaylistSongsStatus.Content,
                isListEnded = false,
            )

        val selection = state.playerSelection(2)
        assertEquals("playlist", selection?.sourceId)
        assertEquals(songs, selection?.orderedTracks)
        assertEquals(songs[1], selection?.selectedEntry)
        assertEquals(1, selection?.selectedIndex)
        assertTrue(selection?.remainingPages ?: false)
        assertEquals("cover.jpg", selection?.fallbackCoverPath)
        assertNull(state.playerSelection(99))
    }

    @Test
    fun sessionInvalidationVersionsCanBeClearedOnLogout() {
        val session = PlaylistSessionState()
        session.invalidateLibrary()
        session.invalidateLibrary()
        session.invalidateLiked()
        assertEquals(2L, session.libraryVersion.value)
        assertEquals(1L, session.likedVersion.value)

        session.clear()

        assertEquals(0L, session.libraryVersion.value)
        assertEquals(0L, session.likedVersion.value)
    }

    @Suppress("LongParameterList")
    private fun state(
        saved: Boolean?,
        public: Boolean = true,
        canEdit: Boolean? = null,
        owner: String? = null,
        legacyIds: Set<String> = emptySet(),
        user: FavoritesUser,
    ) = PlaylistUiState(
        metadata = playlist(saved = saved, public = public, canEdit = canEdit, owner = owner),
        legacyLibraryIds = legacyIds,
        user = user,
    )

    private fun playlist(
        saved: Boolean? = null,
        public: Boolean = true,
        canEdit: Boolean? = null,
        owner: String? = null,
    ) = FavoritePlaylist(
        uuid = "playlist",
        name = "Night Drive",
        artists = emptyList(),
        description = null,
        songCount = 102,
        coverPath = "cover.jpg",
        year = 2025,
        kind = 1,
        isPublic = public,
        canEdit = canEdit,
        isSaved = saved,
        ownerUsername = owner,
    )

    private fun song(
        id: Int,
        duration: Int = 60,
    ) = FavoriteSong(
        id = id.toLong(),
        title = "Track $id",
        artists = emptyList(),
        durationSec = duration,
        filePath = "$id.mp3",
        fileId = id.toLong(),
        coverPath = null,
    )
}
