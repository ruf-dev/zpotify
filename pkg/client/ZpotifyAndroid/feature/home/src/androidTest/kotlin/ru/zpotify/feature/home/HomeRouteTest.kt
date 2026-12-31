package ru.zpotify.feature.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

class HomeRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun likedPlaylistActivationCrossesRouteCallbackBoundary() {
        val song = FavoriteSong(1, "Midnight Signal", emptyList(), 214, "song.mp3", 1, null)
        val repository = FakeFavoritesRepository(song)
        val viewModel = HomeViewModel(repository)
        var selected: String? = null
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                HomeRoute(
                    onLogout = {},
                    loggingOut = false,
                    onPlaylist = { selected = it },
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithTag("likedPlaylistCard").performClick()

        assertEquals("likes", selected)
    }

    private class FakeFavoritesRepository(
        private val song: FavoriteSong,
    ) : FavoritesRepository {
        override suspend fun user(): FavoritesUser = FavoritesUser("Alex", null, "likes")

        override suspend fun songs(playlistId: String): List<FavoriteSong> = listOf(song)

        override suspend fun playlists(): List<FavoritePlaylist> = emptyList()

        override suspend fun unlike(
            playlistId: String,
            songId: Long,
        ) = Unit

        override fun artworkUrl(path: String?): String? = null
    }
}
