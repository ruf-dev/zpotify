package ru.zpotify.feature.downloads

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetFontScaleBefore() {
        RuntimeEnvironment.setFontScale(1f)
    }

    @After
    fun resetFontScaleAfter() {
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    fun content() {
        show(contentState())
        capture("downloads_content")
    }

    @Test
    fun empty() {
        show(DownloadsUiState(user = user, userLoading = false))
        capture("downloads_empty")
    }

    @Test
    fun removeDialog() {
        show(contentState())
        composeRule.onNodeWithTag("removeDownload-2").performClick()
        composeRule.waitForIdle()
        capture("downloads_dialog")
    }

    @Test
    fun removeDialogConfirmAndDismissCallbacks() {
        val removed = mutableListOf<Long>()
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                DownloadsScreen(
                    state = contentState(),
                    onBack = {},
                    onPlayOrToggle = {},
                    onRemove = { removed += it },
                    onHome = {},
                    onSearch = {},
                    onLogout = {},
                    loggingOut = false,
                )
            }
        }

        composeRule.onNodeWithTag("removeDownload-2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remove download").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertTrue(removed.isEmpty())
        composeRule.onNodeWithText("Remove download").assertDoesNotExist()

        composeRule.onNodeWithTag("removeDownload-2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(2L), removed)
        composeRule.onNodeWithText("Remove download").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun compactLargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        show(contentState().copy(downloads = contentState().downloads.take(2)))
        capture("downloads_compact_large_font")
    }

    private fun show(state: DownloadsUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                DownloadsScreen(
                    state = state,
                    onBack = {},
                    onPlayOrToggle = {},
                    onRemove = {},
                    onHome = {},
                    onSearch = {},
                    onLogout = {},
                    loggingOut = false,
                )
            }
        }
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val user = FavoritesUser("Alex", null, "likes")

    private fun song(
        id: Long,
        title: String,
        artist: String,
    ) = FavoriteSong(
        id = id,
        title = title,
        artists = listOf(FavoriteArtist("artist-$id", artist)),
        durationSec = 200,
        filePath = "tracks/$id.mp3",
        fileId = id,
        coverPath = null,
    )

    private fun downloaded(
        id: Long,
        title: String,
        artist: String,
        playlist: String,
    ) = DownloadedSong(
        song = song(id, title, artist),
        localFilePath = "/data/downloads/$id.audio",
        localCoverPath = null,
        sourcePlaylistName = playlist,
        downloadedAtEpochMs = id * 10_000L,
    )

    private fun contentState() =
        DownloadsUiState(
            downloads =
                listOf(
                    downloaded(1, "Midnight Signal", "Neon Echo", "Night Drive"),
                    downloaded(2, "Static Bloom", "Velvet Wire", "Late Night Coding"),
                    downloaded(3, "Glass Corridor", "Low Orbit", "Favorites"),
                ),
            activeSongIds = setOf(1L, 2L),
            currentSongId = 1L,
            isPlaying = true,
            isBuffering = false,
            user = user,
            userLoading = false,
        )
}
