package ru.zpotify

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTrackPreview
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.feature.home.HomeScreen
import ru.zpotify.feature.home.HomeUiState
import ru.zpotify.feature.home.Section

@Composable
fun HomeFixture(intent: Intent): Boolean {
    if (intent.action != Intent.ACTION_MAIN || intent.getStringExtra(HOME_FIXTURE) != FIXTURE_FAVORITES) return false
    val scenario = intent.getStringExtra(HOME_FIXTURE_STATE).orEmpty()
    var state by remember { mutableStateOf(fixtureState(scenario)) }
    var rollbackPending by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true },
    ) {
        HomeScreen(
            state = state,
            onRetrySongs = { state = state.copy(songs = Section.Content(FixtureSongs)) },
            onRetryLibrary = {
                state =
                    state.copy(
                        albums = Section.Content(FixtureAlbums),
                        playlists = Section.Content(FixturePlaylists),
                    )
            },
            onUnlike = { song ->
                state =
                    state.copy(
                        songs =
                            Section.Content(
                                (state.songs as? Section.Content)?.value.orEmpty().filterNot { it.id == song.id },
                            ),
                        unlikeError = false,
                    )
                if (scenario == FIXTURE_UNLIKE_ROLLBACK) rollbackPending = true
            },
            onDismissError = { state = state.copy(unlikeError = false) },
            artworkUrl = { null },
            onLogout = { notice = "Logout callback invoked" },
            loggingOut = false,
            onSong = { song -> notice = "Song callback: ${song.title}" },
            onPlaylist = { uuid -> notice = "Playlist callback: $uuid" },
            onAlbum = { uuid -> notice = "Album callback: $uuid" },
            onMyAlbums = { notice = "My albums opened" },
            onMyPlaylists = { notice = "My playlists opened" },
            onPlayLikedPlaylist = { notice = "Play liked playlist invoked" },
        )
        if (rollbackPending) {
            Button(
                onClick = {
                    state = state.copy(songs = Section.Content(FixtureSongs), unlikeError = true)
                    rollbackPending = false
                },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = BrandSpacing.Space8)
                        .testTag("fixtureRollbackUnlike"),
            ) {
                Text("Simulate unlike failure")
            }
        }
        notice?.let { message ->
            Text(
                text = message,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = BrandSpacing.Space8)
                        .background(
                            color = BrandColors.ColorBgAccent,
                            shape = RoundedCornerShape(BrandShape.BorderRadiusSm),
                        ).padding(BrandSpacing.Space3)
                        .fillMaxWidth()
                        .testTag("fixtureNotice"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    return true
}

private fun fixtureState(scenario: String): HomeUiState =
    when (scenario) {
        FIXTURE_LOADING -> {
            HomeUiState(user = FixtureUser)
        }

        FIXTURE_EMPTY -> {
            HomeUiState(
                user = FixtureUser,
                albums = Section.Content(emptyList()),
                songs = Section.Content(emptyList()),
                playlists = Section.Content(emptyList()),
            )
        }

        FIXTURE_ERROR -> {
            HomeUiState(
                user = FixtureUser,
                albums = Section.Error,
                songs = Section.Error,
                playlists = Section.Error,
            )
        }

        else -> {
            HomeUiState(
                user = FixtureUser,
                albums = Section.Content(FixtureAlbums),
                songs = Section.Content(FixtureSongs),
                playlists = Section.Content(FixturePlaylists),
            )
        }
    }

private val FixtureUser = FavoritesUser("Alex", null, "likes")
private val NeonEcho = FavoriteArtist("artist-neon", "Neon Echo")
private val VelvetWire = FavoriteArtist("artist-velvet", "Velvet Wire")
private val FixtureAlbums =
    listOf(
        FavoritePlaylist("g", "Night Telemetry", listOf(NeonEcho), null, 12, null, 2026, 1),
        FavoritePlaylist("a", "Copper & Chrome", listOf(VelvetWire), null, 9, null, 2025, 1),
    )
private val FixtureSongs =
    listOf(
        FavoriteSong(1, "Midnight Signal", listOf(NeonEcho), 214, "song-1.mp3", 1, null),
        FavoriteSong(2, "Static Bloom", listOf(VelvetWire), 187, "song-2.mp3", 2, null),
    )
private val FixturePlaylists =
    listOf(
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
                ),
        ),
        FavoritePlaylist(
            uuid = "c",
            name = "Morning Synths",
            artists = emptyList(),
            description = "Bright synth mornings",
            songCount = 8,
            coverPath = null,
            year = null,
            kind = 1,
        ),
    )

private const val HOME_FIXTURE = "home_fixture"
private const val HOME_FIXTURE_STATE = "home_fixture_state"
private const val FIXTURE_FAVORITES = "favorites"
private const val FIXTURE_LOADING = "loading"
private const val FIXTURE_EMPTY = "empty"
private const val FIXTURE_ERROR = "error"
private const val FIXTURE_UNLIKE_ROLLBACK = "unlike_rollback"
