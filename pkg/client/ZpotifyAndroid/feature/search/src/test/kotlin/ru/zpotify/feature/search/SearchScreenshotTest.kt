package ru.zpotify.feature.search

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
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
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.SearchSectionFilter
import ru.zpotify.core.data.SearchTrack
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchScreenshotTest {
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
    fun loading() {
        show(SearchUiState(query = "Sabrina", loading = true, user = user, userLoading = false))
        capture("search_loading")
    }

    @Test
    fun content() {
        show(
            SearchUiState(
                query = "Sabrina",
                submittedQuery = "Sabrina",
                results = results(),
                currentSongId = 1L,
                isPlaying = true,
                user = user,
                userLoading = false,
            ),
        )
        capture("search_content")
    }

    @Test
    fun filteredContent() {
        show(
            SearchUiState(
                query = "Sabrina",
                submittedQuery = "Sabrina",
                results = results(),
                selectedFilter = SearchSectionFilter.Tracks,
                currentSongId = 1L,
                isPlaying = true,
                user = user,
                userLoading = false,
            ),
        )
        capture("search_filtered_tracks")
    }

    @Test
    fun empty() {
        show(
            SearchUiState(
                query = "Neon Desert Orchestra",
                submittedQuery = "Neon Desert Orchestra",
                results = SearchResults(),
                user = user,
                userLoading = false,
            ),
        )
        capture("search_empty")
    }

    @Test
    fun error() {
        show(
            SearchUiState(
                query = "Sabrina",
                submittedQuery = "Sabrina",
                error = true,
                user = user,
                userLoading = false,
            ),
        )
        capture("search_error")
    }

    @Test
    fun historyPrompt() {
        show(
            SearchUiState(
                query = "",
                history =
                    listOf(
                        SearchHistoryItem(query = "Sabrina Carpenter"),
                        SearchHistoryItem(query = "late night synthwave"),
                        SearchHistoryItem(query = "cozy jazz"),
                        SearchHistoryItem(
                            query = "sabrina sweet",
                            findingType = "album",
                            findingId = "album-1",
                            findingName = "Short n' Sweet",
                        ),
                        SearchHistoryItem(
                            query = "pink pop hits",
                            findingType = "playlist",
                            findingId = "playlist-1",
                            findingName = "Pop Essentials",
                        ),
                    ),
                user = user,
                userLoading = false,
            ),
        )
        capture("search_history_prompt")
    }

    private fun show(state: SearchUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                SearchScreen(
                    state = state,
                    artworkUrl = { null },
                    user = state.user,
                    userLoading = state.userLoading,
                    bottomAccessory = {},
                )
            }
        }
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val user = FavoritesUser("Alex", null, "likes")

    private val artist = FavoriteArtist("artist-sab", "Sabrina Carpenter")

    private fun song(
        id: Long,
        title: String,
    ) = FavoriteSong(
        id = id,
        title = title,
        artists = listOf(artist),
        durationSec = 175 + id.toInt() * 6,
        filePath = "$id.mp3",
        fileId = id,
        coverPath = null,
    )

    private fun collection(
        uuid: String,
        name: String,
        count: Int,
    ) = FavoritePlaylist(
        uuid = uuid,
        name = name,
        artists = listOf(artist),
        description = null,
        songCount = count,
        coverPath = null,
        year = 2024,
        kind = 1,
    )

    private fun results() =
        SearchResults(
            tracks =
                listOf(
                    SearchTrack(song(1, "Espresso"), "album-1", "Short n' Sweet", isAlbumContainer = true),
                    SearchTrack(song(2, "Please Please Please")),
                ),
            artists =
                listOf(
                    SearchArtist("artist-sab", "Sabrina Carpenter"),
                    SearchArtist("artist-sab-fan", "Sabrina Covers"),
                ),
            albums =
                listOf(
                    collection("album-1", "Short n' Sweet", 12),
                    collection("album-2", "emails i can't send", 13),
                ),
            playlists =
                listOf(
                    collection("playlist-1", "Pop Essentials", 48),
                    collection("playlist-2", "Sabrina Radio", 30),
                ),
        )
}
