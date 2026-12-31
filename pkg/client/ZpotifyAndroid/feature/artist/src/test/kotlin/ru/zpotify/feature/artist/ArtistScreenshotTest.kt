package ru.zpotify.feature.artist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.data.ArtistDetails
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtistScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun content() {
        show(
            ArtistUiState(
                loading = false,
                page =
                    ArtistPageData(
                        artist = ArtistDetails("artist-uuid-1", "Aurora Lane", true, null, null, true),
                        albums =
                            listOf(
                                FavoritePlaylist(
                                    "album-1",
                                    "Northern Lights",
                                    listOf(artist()),
                                    null,
                                    10,
                                    null,
                                    2024,
                                    1,
                                ),
                                FavoritePlaylist("album-2", "Blue Hour", listOf(artist()), null, 8, null, 2023, 1),
                                FavoritePlaylist("album-3", "Skylines", listOf(artist()), null, 12, null, 2022, 1),
                            ),
                        singles =
                            listOf(
                                FavoritePlaylist("single-1", "Afterglow", listOf(artist()), null, 1, null, 2026, 1),
                            ),
                        features =
                            listOf(
                                FavoriteSong(11, "Run With You", listOf(artist()), 213, "p/11", 11, null),
                                FavoriteSong(12, "Winter Melody", listOf(artist()), 195, "p/12", 12, null),
                                FavoriteSong(13, "Starlight", listOf(artist()), 204, "p/13", 13, null),
                            ),
                    ),
            ),
        )
        capture("artist_content")
    }

    @Test
    fun loading() {
        show(ArtistUiState(loading = true))
        capture("artist_loading")
    }

    @Test
    fun empty() {
        show(
            ArtistUiState(
                loading = false,
                page =
                    ArtistPageData(
                        ArtistDetails("artist-uuid-1", "Aurora Lane", false, null, null, false),
                        emptyList(),
                        emptyList(),
                        emptyList(),
                    ),
            ),
        )
        capture("artist_empty")
    }

    private fun show(state: ArtistUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ArtistScreen(
                        state = state,
                        playbackState = PlaybackUiState(),
                        artworkUrl = { null },
                        onBack = {},
                        onAlbum = {},
                        onPlayFeature = {},
                        onToggleLike = {},
                        onOpenEdit = {},
                        onDismissEdit = {},
                        onEditNameChange = {},
                        onSaveEdit = {},
                        onRetry = {},
                    )
                }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private fun artist() = FavoriteArtist("artist-uuid-1", "Aurora Lane")
}
