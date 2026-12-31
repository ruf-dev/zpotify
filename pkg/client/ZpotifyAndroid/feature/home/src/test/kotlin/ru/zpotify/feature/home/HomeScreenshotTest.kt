package ru.zpotify.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTrackPreview
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loading() {
        show(HomeUiState())
        capture("home_loading")
    }

    @Test
    fun content() {
        show(contentState())
        capture("home_content")
    }

    @Test
    fun empty() {
        show(
            HomeUiState(
                user = user,
                albums = Section.Content(emptyList()),
                songs = Section.Content(emptyList()),
                playlists = Section.Content(emptyList()),
            ),
        )
        capture("home_empty")
    }

    @Test
    fun error() {
        show(HomeUiState(user = user, albums = Section.Error, songs = Section.Error, playlists = Section.Error))
        capture("home_error")
    }

    @Test
    fun partialFailure() {
        show(
            contentState().copy(
                playlists = Section.Content(listOf(playlist.copy(previewError = true))),
            ),
        )
        capture("home_partial_failure")
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun narrowLargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        val longAlbum = album.copy(name = "Night Telemetry: An Exceptionally Long Album Title")
        val longSong = song.copy(title = "Midnight Signal With a Very Long Subtitle")
        val longPlaylist =
            playlist.copy(
                name = "Late Night Coding and Focus Sessions",
                description = "A long playlist description",
            )
        show(
            HomeUiState(
                user = user,
                albums = Section.Content(listOf(longAlbum, album.copy(uuid = "a", name = "Copper & Chrome"))),
                songs = Section.Content(listOf(longSong)),
                playlists = Section.Content(listOf(longPlaylist)),
            ),
        )
        capture("home_narrow_large_font")
    }

    @Test
    fun userMenu() {
        show(contentState())
        composeRule.onNodeWithTag("userMenu").performClick()
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/home_user_menu.png")
    }

    @Test
    fun loadingShimmerFrame() {
        composeRule.mainClock.autoAdvance = false
        show(HomeUiState(user = user), reducedMotion = false)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(700)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/home_loading_shimmer_frame.png")
    }

    @Test
    fun contentTransitionFrame() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(HomeUiState(user = user))
        showAnimated { state }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.runOnIdle { state = contentState() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/home_content_transition_frame.png")
    }

    @Test
    fun unlikeRollbackFrame() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(contentState())
        showAnimated { state }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.runOnIdle { state = state.copy(songs = Section.Content(emptyList())) }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle {
            state = state.copy(songs = Section.Error)
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/home_unlike_rollback_frame.png")
    }

    private fun show(
        state: HomeUiState,
        reducedMotion: Boolean = true,
    ) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = reducedMotion) {
                TestHome(state)
            }
        }
    }

    private fun showAnimated(state: () -> HomeUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                TestHome(state())
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun TestHome(state: HomeUiState) {
        HomeScreen(
            state = state,
            onRetrySongs = {},
            onRetryLibrary = {},
            onUnlike = {},
            onDismissError = {},
            artworkUrl = { null },
            onLogout = {},
            loggingOut = false,
            onSong = {},
            onPlaylist = {},
        )
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val user = FavoritesUser("Alex", null, "likes")
    private val artist = FavoriteArtist("artist", "Neon Echo")
    private val album = FavoritePlaylist("g", "Night Telemetry", listOf(artist), null, 12, null, 2026, 1)
    private val song = FavoriteSong(1, "Midnight Signal", listOf(artist), 214, "song.mp3", 1, null)
    private val playlist =
        FavoritePlaylist(
            uuid = "b",
            name = "Late Night Coding",
            artists = emptyList(),
            description = "Focus beats",
            songCount = 14,
            coverPath = null,
            year = null,
            kind = 1,
            previews =
                listOf(
                    FavoriteTrackPreview("Midnight Signal", "Neon Echo"),
                    FavoriteTrackPreview("Static Bloom", "Velvet Wire"),
                    FavoriteTrackPreview("Glass Corridor", "Neon Echo"),
                    FavoriteTrackPreview("Rain Over Terminal 4", "Low Orbit"),
                    FavoriteTrackPreview("Afterglow Loop", "Velvet Wire"),
                ),
        )

    private fun contentState() =
        HomeUiState(
            user = user,
            albums =
                Section.Content(
                    listOf(
                        album,
                        album.copy(
                            uuid = "a",
                            name = "Copper & Chrome",
                            artists = listOf(FavoriteArtist("v", "Velvet Wire")),
                        ),
                    ),
                ),
            songs =
                Section.Content(
                    listOf(
                        song,
                        song.copy(
                            id = 2,
                            title = "Static Bloom",
                            artists = listOf(FavoriteArtist("v", "Velvet Wire")),
                        ),
                    ),
                ),
            playlists = Section.Content(listOf(playlist)),
        )
}
