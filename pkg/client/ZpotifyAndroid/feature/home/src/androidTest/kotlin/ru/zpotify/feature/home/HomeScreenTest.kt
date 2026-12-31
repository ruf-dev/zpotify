package ru.zpotify.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun likedPlaylistAndUserMenuInvokeCallbacks() {
        var opened: String? = null
        var plays = 0
        var logoutCalls = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeScreen(
                    state = contentState(songs = listOf(song(1))),
                    onRetrySongs = {},
                    onRetryLibrary = {},
                    onUnlike = {},
                    onDismissError = {},
                    artworkUrl = { null },
                    onLogout = { logoutCalls++ },
                    loggingOut = false,
                    onSong = {},
                    onPlaylist = { opened = it },
                    onPlayLikedPlaylist = { plays++ },
                )
            }
        }
        composeRule.onNodeWithTag("likedPlaylistPlay").performClick()
        composeRule.onNodeWithTag("likedPlaylistCard").performClick()
        composeRule.onNodeWithTag("userMenu").performClick()
        composeRule.onNodeWithTag("logout").performClick()
        assertEquals("likes", opened)
        assertEquals(1, plays)
        assertEquals(1, logoutCalls)
    }

    @Test
    fun playlistCardOpensTypedUuidAndAlbumIsClickable() {
        var opened: String? = null
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeScreen(
                    state = contentState(),
                    onRetrySongs = {},
                    onRetryLibrary = {},
                    onUnlike = {},
                    onDismissError = {},
                    artworkUrl = { null },
                    onLogout = {},
                    loggingOut = false,
                    onSong = {},
                    onPlaylist = { opened = it },
                )
            }
        }

        composeRule.onNodeWithTag("album-album").assertHasClickAction()
        composeRule.onNodeWithTag("playlist-playlist").assertHasClickAction().performClick()

        assertEquals("playlist", opened)
    }

    @Test
    fun loadingEmptyErrorAndContentAreDistinctRetryableStates() {
        var state by mutableStateOf(HomeUiState(user = user))
        var songsRetries = 0
        var libraryRetries = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeScreen(
                    state = state,
                    onRetrySongs = { songsRetries++ },
                    onRetryLibrary = { libraryRetries++ },
                    onUnlike = {},
                    onDismissError = {},
                    artworkUrl = { null },
                    onLogout = {},
                    loggingOut = false,
                    onSong = {},
                    onPlaylist = {},
                )
            }
        }

        composeRule.onNodeWithTag("albumsLoading").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistsLoading").assertIsDisplayed()

        composeRule.runOnIdle {
            state =
                HomeUiState(
                    user = user,
                    albums = Section.Content(emptyList()),
                    songs = Section.Content(emptyList()),
                    playlists = Section.Content(emptyList()),
                )
        }
        composeRule.onNodeWithText("No liked albums yet").assertIsDisplayed()
        composeRule.onNodeWithTag("likedPlaylistCard").assertIsDisplayed()
        composeRule.onNodeWithText("No saved playlists yet").assertIsDisplayed()

        composeRule.runOnIdle {
            state = HomeUiState(user = user, albums = Section.Error, songs = Section.Error, playlists = Section.Error)
        }
        composeRule.onNodeWithTag("retrySongs").performClick()
        composeRule.onNodeWithTag("retryAlbums").performClick()
        composeRule.onNodeWithTag("retryPlaylists").performClick()
        assertEquals(1, songsRetries)
        assertEquals(2, libraryRetries)

        composeRule.runOnIdle { state = contentState(songs = listOf(song(1))) }
        composeRule.onNodeWithTag("likedPlaylistCard").assertIsDisplayed()
        composeRule.onNodeWithTag("album-album").assertIsDisplayed()
        composeRule.onNodeWithTag("playlist-playlist").assertIsDisplayed()
    }

    @Test
    fun previewFailureKeepsCardAndRetriesWithoutDroppingOtherContent() {
        var libraryRetries = 0
        val saved = playlist("playlist").copy(previewError = true)
        setContent(
            state = contentState(playlists = listOf(saved)),
            onRetryLibrary = { libraryRetries++ },
        )

        composeRule.onNodeWithText("Late Night Coding").assertIsDisplayed()
        composeRule.onNodeWithText("Preview unavailable").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Retry preview for Late Night Coding").performClick()

        assertEquals(1, libraryRetries)
    }

    @Test
    fun logoutDisablesDuringRequest() {
        var state by mutableStateOf(contentState(songs = listOf(song(1))).copy(unlikeError = true))
        var logoutCalls = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeScreen(
                    state = state,
                    onRetrySongs = {},
                    onRetryLibrary = {},
                    onUnlike = {},
                    onDismissError = { state = state.copy(unlikeError = false) },
                    artworkUrl = { null },
                    onLogout = { logoutCalls++ },
                    loggingOut = true,
                    onSong = {},
                    onPlaylist = {},
                )
            }
        }

        composeRule.onNodeWithTag("userMenu").performClick()
        composeRule.onNodeWithTag("logout").assertIsNotEnabled()
        assertTrue(logoutCalls == 0)
    }

    private fun setContent(
        state: HomeUiState,
        onRetryLibrary: () -> Unit = {},
        onUnlike: (FavoriteSong) -> Unit = {},
        onSong: (FavoriteSong) -> Unit = {},
        onLogout: () -> Unit = {},
    ) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeScreen(
                    state = state,
                    onRetrySongs = {},
                    onRetryLibrary = onRetryLibrary,
                    onUnlike = onUnlike,
                    onDismissError = {},
                    artworkUrl = { null },
                    onLogout = onLogout,
                    loggingOut = false,
                    onSong = onSong,
                    onPlaylist = {},
                )
            }
        }
    }

    private val user = FavoritesUser("Alex", null, "likes")

    private fun song(id: Long) =
        FavoriteSong(
            id = id,
            title = "Song $id",
            artists = listOf(FavoriteArtist("artist", "Neon Echo")),
            durationSec = 214,
            filePath = "song-$id.mp3",
            fileId = id,
            coverPath = null,
        )

    private fun playlist(uuid: String) =
        FavoritePlaylist(
            uuid = uuid,
            name = "Late Night Coding",
            artists = emptyList(),
            description = "Focus beats",
            songCount = 14,
            coverPath = null,
            year = null,
            kind = 1,
        )

    private fun contentState(
        songs: List<FavoriteSong> = emptyList(),
        playlists: List<FavoritePlaylist> = listOf(playlist("playlist")),
    ) = HomeUiState(
        user = user,
        albums =
            Section.Content(
                listOf(
                    FavoritePlaylist(
                        "album",
                        "Night Telemetry",
                        listOf(FavoriteArtist("artist", "Neon Echo")),
                        null,
                        12,
                        null,
                        2026,
                        1,
                    ),
                ),
            ),
        songs = Section.Content(songs),
        playlists = Section.Content(playlists),
    )
}
