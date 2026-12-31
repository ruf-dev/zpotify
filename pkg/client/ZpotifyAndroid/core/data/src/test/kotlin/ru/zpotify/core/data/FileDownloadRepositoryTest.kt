package ru.zpotify.core.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileDownloadRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val song =
        FavoriteSong(
            id = 42L,
            title = "Track #1",
            artists = listOf(FavoriteArtist("u1", "Artist, One")),
            durationSec = 125,
            filePath = "songs/42.mp3",
            fileId = 99L,
            coverPath = "covers/42.jpg?v=abc",
        )

    @Test
    fun downloadsPersistsAndRemovesSongWithCover() =
        runBlocking {
            val dir = temp.newFolder("downloads")
            val repo =
                FileDownloadRepository(
                    downloadsDir = dir,
                    mediaUrlResolver = { path -> "https://example.com/${path?.substringBefore('?')}" },
                    fetchToFile = { url, dest -> dest.writeBytes(url.toByteArray()) },
                )
            repo.download(song, sourcePlaylistName = "Favorites")
            assertNotNull(repo.localFileFor(song.id))
            assertNotNull(repo.localCoverFor(song.id))
            assertEquals(1, repo.downloads.value.size)

            val restored =
                FileDownloadRepository(
                    downloadsDir = dir,
                    mediaUrlResolver = { null },
                    fetchToFile = { _, _ -> error("should not fetch") },
                )
            assertEquals(
                "Track #1",
                restored.downloads.value
                    .single()
                    .song.title,
            )
            assertEquals(
                listOf("Artist, One"),
                restored.downloads.value
                    .single()
                    .song.artists
                    .map { it.name },
            )
            assertEquals(
                "Favorites",
                restored.downloads.value
                    .single()
                    .sourcePlaylistName,
            )
            assertNotNull(restored.localCoverFor(song.id))

            restored.remove(song.id)
            assertNull(restored.localFileFor(song.id))
            assertEquals(emptyList<DownloadedSong>(), restored.downloads.value)
        }
}
