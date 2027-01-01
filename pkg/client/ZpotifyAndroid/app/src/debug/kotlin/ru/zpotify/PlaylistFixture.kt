package ru.zpotify

import android.annotation.SuppressLint
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CompletableDeferred
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTag
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.PlaylistSongPage
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.feature.home.HomeViewModel
import ru.zpotify.feature.playlist.PLAYLIST_UUID_ARGUMENT
import ru.zpotify.feature.playlist.PlaylistViewModel
import ru.zpotify.feature.playlist.TRACK_ID_ARGUMENT
import java.io.IOException

@SuppressLint("ComposableNaming")
@Composable
fun PlaylistFixture(intent: Intent): Boolean {
    val scenario = intent.getStringExtra(PLAYLIST_FIXTURE) ?: return false
    if (intent.action != Intent.ACTION_MAIN) return false
    val fixture = remember(scenario) { FixtureRepository(scenario) }
    val sessionState = remember { PlaylistSessionState() }
    val viewModels = remember(scenario) { mutableMapOf<Pair<String, Long?>, PlaylistViewModel>() }
    val factory =
        remember(fixture, sessionState, viewModels) {
            { uuid: String, trackId: Long? ->
                viewModels.getOrPut(uuid to trackId) {
                    val savedState =
                        SavedStateHandle(
                            mapOf(PLAYLIST_UUID_ARGUMENT to uuid, TRACK_ID_ARGUMENT to (trackId ?: -1L)),
                        )
                    PlaylistViewModel(savedState, fixture, sessionState)
                }
            }
        }
    val homeViewModel = remember { HomeViewModel(fixture.favorites, sessionState) }
    var detailViewModel by remember { mutableStateOf<PlaylistViewModel?>(null) }
    val detailState = detailViewModel?.state?.collectAsState()
    val initialRoute =
        if (scenario == FIXTURE_CONTENT) {
            AuthenticatedRoutes.HOME
        } else {
            AuthenticatedRoutes.playlist(
                uuid = "p0",
                trackId = if (scenario == FIXTURE_DEEP_LINK) 3L else null,
            )
        }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true },
    ) {
        AuthenticatedNavigation(
            onLogout = {},
            loggingOut = false,
            onSong = {},
            initialRoute = initialRoute,
            homeViewModel = homeViewModel,
            playlistViewModelFactory = { uuid, trackId ->
                val viewModel = factory(uuid, trackId)
                LaunchedEffect(viewModel) { detailViewModel = viewModel }
                viewModel
            },
        )
        when {
            scenario == FIXTURE_SAVE_ROLLBACK && detailState?.value?.savePending == true -> {
                FixtureButton(
                    text = "Complete save failure",
                    tag = "fixtureCompleteSaveFailure",
                    onClick = fixture::completeSaveFailure,
                )
            }

            scenario == FIXTURE_LIKE_ROLLBACK && detailState?.value?.pendingLikeIds?.isNotEmpty() == true -> {
                FixtureButton(
                    text = "Complete like failure",
                    tag = "fixtureCompleteLikeFailure",
                    onClick = fixture::completeLikeFailure,
                )
            }

            scenario == FIXTURE_RECREATION -> {
                val activity = LocalActivity.current
                FixtureButton(
                    text = "Recreate activity",
                    tag = "fixtureRecreate",
                    onClick = { activity?.recreate() },
                )
            }
        }
    }
    return true
}

@Suppress("MagicNumber")
@Composable
private fun BoxScope.FixtureButton(
    text: String,
    tag: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier =
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 120.dp)
                .testTag(tag),
    ) {
        Text(text)
    }
}

private class FixtureRepository(
    private val scenario: String,
) : PlaylistRepository {
    val favorites =
        object : FavoritesRepository {
            override suspend fun user(): FavoritesUser = FavoritesUser("Alex", null, "likes")

            override suspend fun songs(playlistId: String): List<FavoriteSong> = emptyList()

            override suspend fun playlists(): List<FavoritePlaylist> =
                (0 until 12).map { index ->
                    FavoritePlaylist(
                        uuid = "p$index",
                        name = "Playlist $index",
                        artists = if (index % 2 == 0) listOf(FavoriteArtist("artist", "Aurora")) else emptyList(),
                        description = null,
                        songCount = 12,
                        coverPath = null,
                        year = null,
                        kind = 1,
                    )
                }

            override suspend fun unlike(
                playlistId: String,
                songId: Long,
            ) = Unit

            override fun artworkUrl(path: String?): String? = null
        }

    private val metadataGate = if (scenario == FIXTURE_LOADING) CompletableDeferred<Unit>() else null
    private val songsGate = if (scenario == FIXTURE_LOADING) CompletableDeferred<Unit>() else null
    private val membershipGate = if (scenario == FIXTURE_LOADING) CompletableDeferred<Unit>() else null
    private val saveGate = if (scenario == FIXTURE_SAVE_ROLLBACK) CompletableDeferred<Unit>() else null
    private val likeGate = if (scenario == FIXTURE_LIKE_ROLLBACK) CompletableDeferred<Unit>() else null
    private val artist = FavoriteArtist("artist", "Aurora")

    override suspend fun user(): FavoritesUser {
        membershipGate?.await()
        return FavoritesUser("Alex", null, "likes")
    }

    override suspend fun playlist(uuid: String): FavoritePlaylist {
        metadataGate?.await()
        if (scenario == FIXTURE_NOT_FOUND) throw StatusException(Status.NOT_FOUND)
        return FavoritePlaylist(
            uuid = uuid,
            name = "Night Drive",
            artists = emptyList(),
            description = "Late-night synths, soft percussion and neon arpeggios.",
            songCount = if (scenario == FIXTURE_PAGINATION_ERROR) 102 else 12,
            coverPath = null,
            year = 2025,
            kind = 1,
            isSaved = false,
            tags = listOf(FavoriteTag(1, "late night"), FavoriteTag(2, "synthwave")),
            ownerUsername = "alex",
        )
    }

    override suspend fun songs(
        uuid: String,
        offset: Long,
        limit: Long,
    ): PlaylistSongPage {
        songsGate?.await()
        if (scenario == FIXTURE_PAGINATION_ERROR && offset == 100L) {
            if (pageError) {
                pageError = false
                throw IOException("offline")
            }
            return PlaylistSongPage((100 until 102).map(::song), 102)
        }
        val count =
            when (scenario) {
                FIXTURE_EMPTY -> 0
                FIXTURE_PAGINATION_ERROR -> 100
                else -> 12
            }
        return PlaylistSongPage(
            (0 until count).map(::song),
            if (scenario ==
                FIXTURE_PAGINATION_ERROR
            ) {
                102
            } else {
                count.toLong()
            },
        )
    }

    override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> {
        membershipGate?.await()
        return setOf(2L)
    }

    override suspend fun libraryMembership(): Set<String> = emptySet()

    override suspend fun follow(uuid: String) {
        saveGate?.await()
        if (scenario == FIXTURE_SAVE_ROLLBACK) throw IOException("offline")
    }

    override suspend fun unfollow(uuid: String) = Unit

    override suspend fun like(
        likedPlaylistId: String,
        songId: Long,
    ) {
        likeGate?.await()
        if (scenario == FIXTURE_LIKE_ROLLBACK) throw IOException("offline")
    }

    override suspend fun unlike(
        likedPlaylistId: String,
        songId: Long,
    ) = Unit

    override fun artworkUrl(path: String?): String? = null

    fun completeSaveFailure() {
        saveGate?.complete(Unit)
    }

    fun completeLikeFailure() {
        likeGate?.complete(Unit)
    }

    private var pageError = true

    private fun song(id: Int) =
        FavoriteSong(
            id = id.toLong(),
            title = "Playlist track $id",
            artists = listOf(artist),
            durationSec = 180 + id,
            filePath = "$id.mp3",
            fileId = id.toLong(),
            coverPath = null,
        )
}

private const val PLAYLIST_FIXTURE = "playlist_fixture"
private const val FIXTURE_CONTENT = "content"
private const val FIXTURE_LOADING = "loading"
private const val FIXTURE_EMPTY = "empty"
private const val FIXTURE_NOT_FOUND = "not_found"
private const val FIXTURE_PAGINATION_ERROR = "pagination_error"
private const val FIXTURE_SAVE_ROLLBACK = "save_rollback"
private const val FIXTURE_LIKE_ROLLBACK = "like_rollback"
private const val FIXTURE_DEEP_LINK = "deep_link"
private const val FIXTURE_RECREATION = "recreate"
