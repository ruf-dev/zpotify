package ru.zpotify.feature.playlist

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTag
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

class PlaylistScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var listState: LazyListState

    @Before
    fun setUp() {
        listState = LazyListState()
    }

    @Test
    fun independentLoadingHasBackAndNoOmittedControls() {
        var backCalls = 0
        show(PlaylistUiState(), actions(onBack = { backCalls++ }))

        composeRule.onNodeWithTag("playlistBack").performClick()
        composeRule.onNodeWithTag("playlistTrackHeader").assertDoesNotExist()
        composeRule.onNodeWithTag("playlistLoadMore").assertDoesNotExist()
        composeRule.onNodeWithText("Play").assertDoesNotExist()
        composeRule.onNodeWithText("Shuffle").assertDoesNotExist()
        composeRule.onNodeWithText("Share").assertDoesNotExist()
        composeRule.onNodeWithText("Download").assertDoesNotExist()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
        assertEquals(1, backCalls)
    }

    @Test
    fun independentErrorsExposeTheirOwnRetries() {
        var metadataRetries = 0
        var songsRetries = 0
        var membershipRetries = 0
        show(
            PlaylistUiState(
                metadataStatus = PlaylistMetadataStatus.Error,
                songsStatus = PlaylistSongsStatus.Error,
                membershipStatus = LikedMembershipStatus.Error,
            ),
            actions(
                onRetryMetadata = { metadataRetries++ },
                onRetrySongs = { songsRetries++ },
                onRetryMembership = { membershipRetries++ },
            ),
        )

        composeRule.onNodeWithTag("playlistMetadataRetry").performClick()
        composeRule.onNodeWithTag("playlistTracksError-Retry").performClick()
        composeRule.onNodeWithTag("playlistMembershipError-Retry").performClick()
        composeRule.onNodeWithTag("likeTrack-1").assertDoesNotExist()

        assertEquals(1, metadataRetries)
        assertEquals(1, songsRetries)
        assertEquals(1, membershipRetries)
    }

    @Test
    fun emptyContentRetainsHeroAndHasNoLoadMore() {
        show(contentState(songs = emptyList()))

        composeRule.onNodeWithTag("playlistCover").assertIsDisplayed()
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(2) } }
        composeRule.onNodeWithTag("playlistEmpty").assertIsDisplayed()
        composeRule.onNodeWithText("No tracks yet").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistLoadMore").assertDoesNotExist()
    }

    @Test
    fun pendingControlsAreDisabledAndKnownMutationsInvokeCallbacks() {
        var saved = false
        var liked: FavoriteSong? = null
        val song = song(1)
        show(
            contentState(songs = listOf(song)).copy(savePending = true, pendingLikeIds = setOf(1L)),
            actions(onToggleSave = { saved = true }, onToggleLike = { liked = it }),
        )
        composeRule.onNodeWithTag("playlistSave").assertIsNotEnabled()
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(4) } }
        composeRule.onNodeWithTag("likeTrack-1").assertIsNotEnabled()

        show(
            contentState(songs = listOf(song)),
            actions(onToggleSave = { saved = true }, onToggleLike = { liked = it }),
        )
        composeRule.onNodeWithTag("playlistSave").performClick()
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(4) } }
        composeRule.onNodeWithTag("likeTrack-1").performClick()

        assertEquals(true, saved)
        assertEquals(song, liked)
    }

    @Test
    fun retainedAppendErrorRetriesWithoutDroppingRows() {
        var retryCalls = 0
        val songs = (0 until 100).map(::song)
        show(
            contentState(songs = songs).copy(appendError = true, isListEnded = false),
            actions(onRetrySongs = { retryCalls++ }),
        )

        composeRule.runOnIdle { runBlocking { listState.scrollToItem(103) } }
        composeRule.onNodeWithTag("track-99").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistAppendError-Retry").performClick()

        assertEquals(1, retryCalls)
    }

    @Test
    fun descriptionToggleAndDeepLinkWorkWithoutPlaybackRows() {
        show(contentState(songs = (0 until 12).map(::song)), deepLinkTrackId = 3)

        composeRule.runOnIdle { runBlocking { listState.scrollToItem(0, 600) } }
        composeRule.onNodeWithTag("descriptionToggle").performClick()
        composeRule.onNodeWithText("show less").assertIsDisplayed()
        composeRule.onNodeWithTag("descriptionToggle").performClick()
        composeRule.onNodeWithText("read more").assertIsDisplayed()
        composeRule.onNodeWithTag("track-3").assertIsDisplayed()
        composeRule.onNodeWithTag("track-3").assert(!hasClickAction())
    }

    private fun show(
        state: PlaylistUiState,
        actions: PlaylistActions = actions(),
        deepLinkTrackId: Long? = null,
    ) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PlaylistScreen(
                    state = state,
                    deepLinkTrackId = deepLinkTrackId,
                    actions = actions,
                    loggingOut = false,
                    artworkUrl = { null },
                    listState = listState,
                )
            }
        }
    }

    @Suppress("LongParameterList")
    private fun actions(
        onBack: () -> Unit = {},
        onRetryMetadata: () -> Unit = {},
        onRetrySongs: () -> Unit = {},
        onRetryMembership: () -> Unit = {},
        onToggleSave: () -> Unit = {},
        onToggleLike: (FavoriteSong) -> Unit = {},
    ) = PlaylistActions(
        onBack = onBack,
        onHome = {},
        onLogout = {},
        onRetryMetadata = onRetryMetadata,
        onRetrySongs = onRetrySongs,
        onLoadMore = {},
        onRetryMembership = onRetryMembership,
        onToggleSave = onToggleSave,
        onToggleLike = onToggleLike,
    )

    private fun contentState(songs: List<FavoriteSong>) =
        PlaylistUiState(
            metadata = metadata,
            metadataStatus = PlaylistMetadataStatus.Content,
            songs = songs,
            songsStatus = PlaylistSongsStatus.Content,
            total = songs.size.toLong(),
            nextOffset = songs.size.toLong(),
            allTracksLoaded = true,
            isListEnded = true,
            user = FavoritesUser("Alex", null, "likes"),
            membershipStatus = LikedMembershipStatus.Known,
        )

    private val metadata =
        FavoritePlaylist(
            uuid = "playlist",
            name = "Night Drive",
            artists = emptyList(),
            description = "Late-night synths, neon arpeggios and a long description used for expansion.",
            songCount = 12,
            coverPath = null,
            year = 2025,
            kind = 1,
            tags = listOf(FavoriteTag(1, "synthwave")),
            ownerUsername = "alex",
        )

    private fun song(id: Int) =
        FavoriteSong(
            id = id.toLong(),
            title = "Track $id",
            artists = listOf(FavoriteArtist("artist", "Aurora")),
            durationSec = 180 + id,
            filePath = "$id.mp3",
            fileId = id.toLong(),
            coverPath = null,
        )
}
