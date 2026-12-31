package ru.zpotify.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser

class ArtworkTest {
    @Test
    fun librarySeedsUseTheWholeUuidLikeWeb() {
        assertEquals(6, uuidToSeed("g"))
        assertEquals(7, uuidToSeed("a"))
        assertEquals(1, uuidToSeed("b"))
        assertEquals(5, uuidToSeed("album"))
    }

    @Test
    fun songSeedsUseExplicitGenerativePathOrFirstIdCharacter() {
        val song = FavoriteSong(7, "Song", emptyList(), 42, "audio", 1, null)
        assertEquals(7, songCoverSeed(song))
        assertEquals(4, songCoverSeed(song.copy(coverPath = "generative:4")))
        assertEquals(7, songCoverSeed(song.copy(coverPath = "generative:invalid")))
    }

    @Test
    fun avatarFallbackIsRestrictedToLikedPlaylistWithUsableImage() {
        val user = FavoritesUser("Alex", "avatar.jpg", "likes")
        val liked = FavoritePlaylist("likes", "Likes", emptyList(), null, 1, null, null, 1)
        assertEquals("avatar.jpg", likedPlaylistAvatarUrl(user, liked))
        assertNull(likedPlaylistAvatarUrl(user, liked.copy(uuid = "other")))
        assertNull(likedPlaylistAvatarUrl(user.copy(pictureUrl = null), liked))
        assertNull(likedPlaylistAvatarUrl(user.copy(pictureUrl = " "), liked))
    }

    @Test
    fun paletteAndMotifIndexMatchesWebForEverySeedAndWrapsSafely() {
        (1..14).forEach { seed ->
            assertEquals((seed - 1) % 7, generativeIndex(seed))
        }
        assertEquals(6, generativeIndex(0))
        assertEquals(5, generativeIndex(-1))
    }
}
