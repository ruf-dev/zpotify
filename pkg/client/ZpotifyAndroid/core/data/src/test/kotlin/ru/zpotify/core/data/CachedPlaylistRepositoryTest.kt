package ru.zpotify.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CachedPlaylistRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun cachesOpenedPlaylistsAndEvictsLeastRecentlyUsedAboveLimit() =
        runTest {
            val dir = temp.newFolder("playlist_cache")
            val settings = InMemoryCacheSettingsStore(initial = 2)
            val delegate = FakeDelegate()
            val cache = CachedPlaylistRepository(delegate, dir, settings)

            for (id in listOf("a", "b")) {
                cache.playlist(id)
                cache.songs(id, offset = 0L, limit = 100)
            }
            assertEquals(2, cache.cachedCount.value)
            assertNotNull(cache.cachedPlaylist("b"))
            assertNotNull(cache.cachedSongs("b"))
            // Touching "b" makes "b" most recently used, so "a" is oldest and evicted next.

            cache.playlist("c")
            assertEquals(2, cache.cachedCount.value)
            assertNull(cache.cachedPlaylist("a"))
            assertNotNull(cache.cachedPlaylist("b"))
            assertNotNull(cache.cachedPlaylist("c"))

            // Restored from disk in a fresh repository instance
            val restored = CachedPlaylistRepository(delegate, dir, settings)
            assertEquals("c", restored.cachedPlaylist("c")?.uuid)
            assertNotNull(restored.cachedSongs("b"))

            settings.setMaxCachedCollections(1)
            restored.pruneToLimit()
            assertEquals(1, restored.cachedCount.value)
        }

    @Test
    fun mutationsInvalidateCachedListOrSongs() =
        runTest {
            val dir = temp.newFolder("cache2")
            val cache = CachedPlaylistRepository(FakeDelegate(), dir, InMemoryCacheSettingsStore(10))
            cache.playlist("a")
            cache.songs("a", 0L, 100)
            cache.removeSong("a", 1L)
            assertNull(cache.cachedSongs("a"))
            assertNotNull(cache.cachedPlaylist("a"))
            cache.clearCache()
            assertTrue(cache.cachedCount.value == 0)
            assertEquals(0, cache.cachedCount.value)
        }

    @Test
    fun artistAvatarsRoundTripAndLegacyArtistsDecode() =
        runTest {
            val dir = temp.newFolder("artists")
            val settings = InMemoryCacheSettingsStore(10)
            val delegate = FakeDelegate()
            val cache = CachedPlaylistRepository(delegate, dir, settings)
            cache.playlist("a")
            val restored = CachedPlaylistRepository(delegate, dir, settings)
            assertEquals(
                listOf(FavoriteArtist("artist", "Artist", "avatars/a.jpg")),
                restored.cachedPlaylist("a")?.artists,
            )

            val file = java.io.File(dir, "a.properties")
            val properties = java.util.Properties()
            file.inputStream().use { properties.load(it) }
            properties.setProperty("artists", "legacy\u001ELegacy")
            file.outputStream().use { properties.store(it, null) }
            val legacy = CachedPlaylistRepository(delegate, dir, settings)
            assertEquals(listOf(FavoriteArtist("legacy", "Legacy")), legacy.cachedPlaylist("a")?.artists)
        }

    private class FakeDelegate : PlaylistRepository {
        private val songsById =
            listOf(
                FavoriteSong(1L, "One", listOf(FavoriteArtist("u", "A")), 120, "songs/1.mp3", 11L, null),
                FavoriteSong(2L, "Two", listOf(FavoriteArtist("u", "A")), 90, "songs/2.mp3", 12L, null),
            )

        override suspend fun user(): FavoritesUser = FavoritesUser("tester", null, "likes")

        override suspend fun playlist(uuid: String): FavoritePlaylist = makePlaylist(uuid)

        override suspend fun songs(
            uuid: String,
            offset: Long,
            limit: Long,
        ): PlaylistSongPage = PlaylistSongPage(songsById.drop(offset.toInt()).take(limit.toInt().coerceAtLeast(1)), 2L)

        override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> = setOf(1L, 2L)

        override suspend fun libraryMembership(): Set<String> = setOf("a", "b", "c")

        override suspend fun follow(uuid: String) = Unit

        override suspend fun unfollow(uuid: String) = Unit

        override suspend fun like(
            likedPlaylistId: String,
            songId: Long,
        ) = Unit

        override suspend fun unlike(
            playlistId: String,
            songId: Long,
        ) = Unit

        override suspend fun addSong(
            playlistUuid: String,
            songId: Long,
        ) = Unit

        override suspend fun removeSong(
            playlistUuid: String,
            songId: Long,
        ) = Unit

        override fun artworkUrl(path: String?): String? = path?.let { "https://example.com/$it" }

        private fun makePlaylist(uuid: String) =
            FavoritePlaylist(
                uuid,
                "Playlist $uuid",
                listOf(FavoriteArtist("artist", "Artist", "avatars/a.jpg")),
                null,
                2,
                null,
                null,
                1,
            )
    }
}
