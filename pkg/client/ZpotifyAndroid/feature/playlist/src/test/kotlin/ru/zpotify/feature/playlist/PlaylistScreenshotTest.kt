package ru.zpotify.feature.playlist

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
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
import ru.zpotify.core.data.FavoriteTag
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaylistScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var listState: LazyListState

    @Before
    fun setUp() {
        listState = LazyListState()
    }

    @Test
    fun trackReorderHiddenByDefaultAndVisibleWhenEnabled() {
        var state by mutableStateOf(contentState().copy(metadata = metadata.copy(canEdit = true)))
        val firstTag = "trackDrag-" + state.songs.first().id
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PlaylistScreen(
                    state = state,
                    deepLinkTrackId = null,
                    actions = actions,
                    loggingOut = false,
                    artworkUrl = { null },
                    listState = listState,
                )
            }
        }
        composeRule.waitForIdle()
        assert(composeRule.onAllNodesWithTag(firstTag, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.runOnIdle { state = state.copy(reorderEnabled = true) }
        composeRule.waitForIdle()
        assert(composeRule.onAllNodesWithTag(firstTag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun loading() {
        show(PlaylistUiState())
        capture("playlist_loading")
    }

    @Test
    fun content() {
        show(contentState())
        capture("playlist_content")
    }

    @Test
    fun lockMovedOutOfHeroAndOverflowMenuHasIcons() {
        show(contentState().copy(metadata = metadata.copy(canEdit = true, isPublic = false, isSaved = true)))
        assert(composeRule.onAllNodesWithTag("playlistPublicToggle").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("playlistOverflow").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menuEditPlaylist").assertIsDisplayed()
        composeRule.onNodeWithTag("menuAddTracks").assertIsDisplayed()
        composeRule.onNodeWithTag("menuToggleSave").assertIsDisplayed()
        composeRule.onNodeWithTag("menuShare").assertIsDisplayed()
        capture("playlist_overflow_menu")
    }

    @Test
    fun albumArtistAvatarStack() {
        val artists =
            listOf(
                FavoriteArtist("a1", "Aurora Waves", null),
                FavoriteArtist("a2", "Velvet Wire", null),
                FavoriteArtist("a3", "Unshown Third", null),
            )
        show(
            contentState().copy(metadata = metadata.copy(name = "Neon Harbor", artists = artists, isPublic = false)),
            isAlbum = true,
        )
        composeRule.onNodeWithTag("playlistArtistBadge").assertIsDisplayed()
        capture("playlist_album_artist_badge")
    }

    @Test
    fun collapsedHero() {
        show(contentState())
        scrollTo("track-3")
        capture("playlist_collapsed")
    }

    @Test
    fun collapsedHeroGivesTracksMostOfViewport() {
        show(contentState())
        composeRule.waitForIdle()
        val initialTrackTop =
            composeRule
                .onNodeWithTag("playlistContent")
                .getUnclippedBoundsInRoot()
                .top.value
        val rootHeight =
            composeRule
                .onRoot()
                .getUnclippedBoundsInRoot()
                .bottom.value
        scrollTo("track-3")
        composeRule.waitForIdle()
        val collapsedTrackTop =
            composeRule
                .onNodeWithTag("playlistContent")
                .getUnclippedBoundsInRoot()
                .top.value
        check(collapsedTrackTop < initialTrackTop - 80f) {
            "Expected track list to move up on scroll: initial=$initialTrackTop collapsed=$collapsedTrackTop"
        }
        check(rootHeight - collapsedTrackTop > rootHeight * 0.6f) {
            "Expected tracks to occupy majority of viewport: top=$collapsedTrackTop height=$rootHeight"
        }
    }

    @Test
    fun coverReexpandsOnlyAfterListReachesTop() {
        show(contentState(count = 30))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlistContent").performTouchInput {
            swipeUp(startY = height * 0.85f, endY = height * 0.1f)
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()
        val collapsedTop =
            composeRule
                .onNodeWithTag("playlistContent")
                .getUnclippedBoundsInRoot()
                .top.value

        composeRule.onNodeWithTag("playlistContent").performTouchInput {
            swipeDown(startY = height * 0.2f, endY = height * 0.42f)
        }
        composeRule.waitForIdle()
        val midListIndex = composeRule.runOnIdle { listState.firstVisibleItemIndex }
        val afterMidPullTop =
            composeRule
                .onNodeWithTag("playlistContent")
                .getUnclippedBoundsInRoot()
                .top.value
        check(midListIndex > 0) { "Expected list still above top after small pull, index=$midListIndex" }
        check(kotlin.math.abs(afterMidPullTop - collapsedTop) < 4f) {
            "Cover must not expand while list is not at top: collapsed=$collapsedTop afterPull=$afterMidPullTop"
        }

        composeRule.runOnIdle { runBlocking { listState.scrollToItem(0, 0) } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlistContent").performTouchInput {
            swipeDown(startY = height * 0.2f, endY = height * 0.7f)
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        val atTopPullTop =
            composeRule
                .onNodeWithTag("playlistContent")
                .getUnclippedBoundsInRoot()
                .top.value
        check(atTopPullTop > collapsedTop + 20f) {
            "Expected cover to expand once pulled past top: collapsed=$collapsedTop afterTopPull=$atTopPullTop"
        }
    }

    @Test
    fun shortContent() {
        show(contentState(count = 3))
        capture("playlist_short_content")
    }

    @Test
    fun singleTrack() {
        show(contentState(count = 1))
        capture("playlist_single_track")
    }

    @Test
    fun empty() {
        show(contentState(count = 0))
        capture("playlist_empty")
    }

    @Test
    fun metadataNotFound() {
        show(PlaylistUiState(metadataStatus = PlaylistMetadataStatus.NotFound))
        capture("playlist_metadata_not_found")
    }

    @Test
    fun metadataError() {
        show(PlaylistUiState(metadataStatus = PlaylistMetadataStatus.Error))
        capture("playlist_metadata_error")
    }

    @Test
    fun songsError() {
        show(contentState().copy(songsStatus = PlaylistSongsStatus.Error))
        scrollTo("playlistTracksError")
        capture("playlist_songs_error")
    }

    @Test
    fun membershipError() {
        show(contentState().copy(membershipStatus = LikedMembershipStatus.Error))
        scrollTo("playlistMembershipError")
        capture("playlist_membership_error")
    }

    @Test
    fun savePending() {
        show(contentState().copy(savePending = true, saveOverride = true))
        capture("playlist_save_pending")
    }

    @Test
    fun saveRollback() {
        show(contentState().copy(saveError = true, saveOverride = false))
        scrollTo("saveError")
        capture("playlist_save_rollback")
    }

    @Test
    fun likePending() {
        show(contentState().copy(pendingLikeIds = setOf(2L)))
        scrollTo("track-2")
        capture("playlist_like_pending")
    }

    @Test
    fun likeRollback() {
        show(contentState().copy(likeErrorIds = setOf(2L)))
        scrollTo("playlistLikeError")
        capture("playlist_like_rollback")
    }

    @Test
    fun paginationLoading() {
        show(paginationState().copy(appendLoading = true))
        scrollTo("append-skeleton-2")
        capture("playlist_pagination_loading")
    }

    @Test
    fun paginationError() {
        show(paginationState().copy(appendError = true))
        scrollTo("playlistAppendError")
        capture("playlist_pagination_error")
    }

    @Test
    fun deepLink() {
        composeRule.mainClock.autoAdvance = false
        show(contentState(), deepLinkTrackId = 3, reducedMotion = false)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/playlist_deep_link.png")
    }

    @Test
    fun descriptionExpanded() {
        show(contentState())
        composeRule.onNodeWithTag("descriptionToggle").assertIsDisplayed()
        composeRule.onNodeWithTag("descriptionToggle").performClick()
        composeRule.waitForIdle()
        capture("playlist_description_expanded")
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun compactLargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        val longMetadata =
            metadata.copy(
                name = "Night Drive and Other Late-Night Neon Stories",
                description = metadata.description + " More atmospheric notes for a compact large-font layout.",
            )
        show(contentState(count = 3).copy(metadata = longMetadata))
        capture("playlist_compact_large_font")
    }

    @Test
    fun reducedMotionDeepLink() {
        show(contentState(), deepLinkTrackId = 3, reducedMotion = true)
        composeRule.waitForIdle()
        capture("playlist_reduced_motion")
    }

    @Test
    fun coverTransitionFrame() {
        composeRule.mainClock.autoAdvance = false
        show(contentState(), reducedMotion = false)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(6) } }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/playlist_cover_transition_frame.png")
    }

    @Test
    fun contentTransitionFrame() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(PlaylistUiState())
        showAnimated { state }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.runOnIdle { state = contentState() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/playlist_content_transition_frame.png")
    }

    private fun show(
        state: PlaylistUiState,
        deepLinkTrackId: Long? = null,
        reducedMotion: Boolean = true,
        isAlbum: Boolean = false,
    ) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = reducedMotion) {
                PlaylistScreen(
                    state = state,
                    deepLinkTrackId = deepLinkTrackId,
                    actions = actions,
                    loggingOut = false,
                    artworkUrl = { null },
                    listState = listState,
                    isAlbum = isAlbum,
                )
            }
        }
    }

    private fun showAnimated(state: () -> PlaylistUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                PlaylistScreen(
                    state = state(),
                    deepLinkTrackId = null,
                    actions = actions,
                    loggingOut = false,
                    artworkUrl = { null },
                    listState = listState,
                )
            }
        }
    }

    private fun scrollTo(tag: String) {
        val index =
            when (tag) {
                "playlistMembershipError", "playlistLikeError" -> 0
                "playlistTracksError" -> 1
                "append-skeleton-2" -> 104
                "playlistAppendError" -> 102
                else -> if (tag.startsWith("track-")) tag.removePrefix("track-").toInt() + 2 else 0
            }
        val offset = if (tag == "saveError" || tag == "descriptionToggle") 600 else 0
        composeRule.onNodeWithTag("playlistContent").performTouchInput {
            swipeUp(startY = height * 0.85f, endY = height * 0.1f)
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(index, offset) } }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val actions =
        PlaylistActions(
            onBack = {},
            onHome = {},
            onLogout = {},
            onRetryMetadata = {},
            onRetrySongs = {},
            onLoadMore = {},
            onRetryMembership = {},
            onToggleSave = {},
            onToggleLike = {},
        )

    private val metadata =
        FavoritePlaylist(
            uuid = "b",
            name = "Night Drive",
            artists = emptyList(),
            description = "Late-night synths, soft percussion and neon arpeggios for an extended drive.",
            songCount = 12,
            coverPath = null,
            year = 2025,
            kind = 1,
            isSaved = null,
            tags = listOf(FavoriteTag(1, "late night"), FavoriteTag(2, "synthwave")),
            ownerUsername = "alex",
        )

    private fun contentState(count: Int = 12) =
        PlaylistUiState(
            metadata = metadata,
            metadataStatus = PlaylistMetadataStatus.Content,
            songs = (0 until count).map(::song),
            songsStatus = PlaylistSongsStatus.Content,
            total = count.toLong(),
            nextOffset = count.toLong(),
            allTracksLoaded = true,
            isListEnded = true,
            user = FavoritesUser("Alex", null, "likes"),
            membershipStatus = LikedMembershipStatus.Known,
            likedSongIds = setOf(2L),
        )

    private fun paginationState() =
        contentState(count = 100).copy(
            total = 102,
            nextOffset = 100,
            allTracksLoaded = false,
            isListEnded = false,
        )

    private fun song(id: Int) =
        FavoriteSong(
            id = id.toLong(),
            title = "Playlist track $id",
            artists = listOf(FavoriteArtist("artist", "Aurora")),
            durationSec = 180 + id,
            filePath = "$id.mp3",
            fileId = id.toLong(),
            coverPath = null,
        )
}
