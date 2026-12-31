package ru.zpotify.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.zpotify.api.grpc.Playlist
import ru.zpotify.api.grpc.SongBase

class FavoritesMappingTest {
    @Test
    fun preservesOptionalFieldsAndSongIdentifiers() {
        val playlist =
            Playlist
                .newBuilder()
                .setUuid("id")
                .setName("name")
                .setSongCount(0)
                .build()
                .toFavoritePlaylist()
        assertEquals(0, playlist.songCount)
        assertNull(playlist.description)
        assertNull(playlist.coverPath)
        val song =
            SongBase
                .newBuilder()
                .setId(123)
                .setFileId(456)
                .setFilePath("songs/a.mp3")
                .build()
                .toFavoriteSong()
        assertEquals(123L, song.id)
        assertEquals(456L, song.fileId)
        assertEquals("songs/a.mp3", song.filePath)
    }

    @Test
    fun resolvesRelativeMediaPathsAndEscapesSpecialCharacters() {
        val config = NetworkConfig("example.com", 8443, true)
        assertEquals("https://example.com:8443/art/a%20b%23c.jpg", resolveArtworkUrl(config, "/art/a b#c.jpg"))
        assertNull(resolveArtworkUrl(config, ""))
        assertNull(resolveArtworkUrl(config, "generative:3"))
        assertEquals("http://10.0.2.2:8087/x.png", resolveArtworkUrl(NetworkConfig("10.0.2.2", 8087, false), "x.png"))
        assertEquals(
            "https://example.com:8443/covers/a%20b.jpg?v=0123456789ab",
            resolveArtworkUrl(config, "covers/a b.jpg?v=0123456789ab"),
        )
    }
}
