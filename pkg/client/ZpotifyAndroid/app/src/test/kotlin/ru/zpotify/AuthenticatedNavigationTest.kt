@file:android.annotation.SuppressLint("ViewModelConstructorInComposable")

package ru.zpotify

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.PlaylistSongPage
import ru.zpotify.feature.home.HomeViewModel
import ru.zpotify.feature.playlist.PLAYLIST_UUID_ARGUMENT
import ru.zpotify.feature.playlist.PlaylistViewModel
import ru.zpotify.feature.playlist.TRACK_ID_ARGUMENT

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthenticatedNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var homeListState = LazyListState()

    @Test
    fun backRestoresHomeEntryAndScrollPosition() {
        setContent()
        composeRule.runOnIdle {
            kotlinx.coroutines.runBlocking { homeListState.scrollToItem(0, 90) }
        }
        val before =
            composeRule
                .onNodeWithTag("playlist-p0")
                .getUnclippedBoundsInRoot()
                .top.value

        composeRule.onNodeWithTag("playlist-p0").performClick()
        composeRule.onNodeWithTag("playlistScreen").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistBack").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("homeContentCard").assertIsDisplayed()
        val after =
            composeRule
                .onNodeWithTag("playlist-p0")
                .getUnclippedBoundsInRoot()
                .top.value
        assertEquals(before, after, 1f)
    }

    @Test
    fun recreationRetainsDetailAndBackStack() {
        setContent()
        composeRule.onNodeWithTag("playlist-p0").performClick()
        composeRule.onNodeWithTag("playlistScreen").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()
        setContent()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("playlistScreen").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistBack").performClick()
        composeRule.onNodeWithTag("homeContentCard").assertIsDisplayed()
    }

    @Test
    fun singleHomeInstanceStaysMountedBehindDetail() {
        setContent()
        composeRule.onNodeWithTag("playlist-p0").performClick()
        composeRule.onNodeWithTag("playlistScreen").assertIsDisplayed()
        assertEquals(1, composeRule.onAllNodesWithTag("homeContentCard").fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodesWithTag("playlist-p0").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("playlistBack").performClick()
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithTag("homeContentCard").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("homeContentCard").assertIsDisplayed()
    }

    @Test
    fun artistBasedTypeReplacesRouteAndPreservesTrackId() {
        setContent(
            initialRoute = AuthenticatedRoutes.playlist("wrong", 42),
            wrongType = true,
        )

        composeRule.onNodeWithTag("albumRoute-42").assertIsDisplayed()
        composeRule.onNodeWithTag("playlistBack").performClick()
        composeRule.onNodeWithTag("homeContentCard").assertIsDisplayed()
    }

    @Test
    fun drawerFollowsFingerFromMiddleOfHomeAndScrimClosesIt() {
        setContent(
            sidebarContent = { onClose ->
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .fillMaxSize()
                        .testTag("fakeDrawer"),
                )
            },
        )

        val home = composeRule.onNodeWithTag("homeContentCard")
        home.performTouchInput {
            down(
                androidx.compose.ui.geometry
                    .Offset(width * 0.5f, height * 0.4f),
            )
            repeat(12) {
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(55f, 0f),
                    delayMillis = 20,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(50)
        val midLeft =
            composeRule
                .onNodeWithTag("homeContentCard")
                .getBoundsInRoot()
                .left.value
        org.junit.Assert.assertTrue("Home should move mid-drag, was $midLeft", midLeft > 100f)
        composeRule.onNodeWithTag("fakeDrawer").assertIsDisplayed()

        home.performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        val openLeft =
            with(composeRule.density) {
                minOf(308.dp, (411.dp * 0.86f)).toPx()
            }
        org.junit.Assert.assertEquals(
            openLeft,
            composeRule
                .onNodeWithTag("homeContentCard")
                .getBoundsInRoot()
                .left.value,
            3f,
        )

        composeRule.onNodeWithTag("homeDrawerScrim").performClick()
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            0f,
            composeRule
                .onNodeWithTag("homeContentCard")
                .getBoundsInRoot()
                .left.value,
            2f,
        )
    }

    @Test
    fun smallHorizontalPullOnHomeSpringsBackWithoutOpening() {
        setContent()
        composeRule.onNodeWithTag("homeContentCard").performTouchInput {
            down(
                androidx.compose.ui.geometry
                    .Offset(width * 0.5f, height * 0.4f),
            )
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(90f, 2f),
                delayMillis = 40,
            )
            up()
        }
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            0f,
            composeRule
                .onNodeWithTag("homeContentCard")
                .getBoundsInRoot()
                .left.value,
            2f,
        )
    }

    @Test
    fun routeBuildersUseTypedUuidAndOptionalTrack() {
        assertEquals("playlist/a%20b?trackId=42", AuthenticatedRoutes.playlist("a b", 42))
        assertEquals("album/playlist?trackId=-1", AuthenticatedRoutes.album("playlist"))
    }

    private fun setContent(
        initialRoute: String = AuthenticatedRoutes.HOME,
        wrongType: Boolean = false,
        sidebarContent: @androidx.compose.runtime.Composable (onClose: () -> Unit) -> Unit = {},
    ) {
        homeListState = LazyListState()
        val homeViewModel = HomeViewModel(FakeFavoritesRepository())
        val playlistRepository = FakePlaylistRepository(wrongType)
        val cachedPlaylistViewModels = mutableMapOf<Pair<String, Long?>, PlaylistViewModel>()
        composeRule.setContent {
            AuthenticatedNavigation(
                onLogout = {},
                loggingOut = false,
                onSong = {},
                initialRoute = initialRoute,
                sidebarContent = sidebarContent,
                homeViewModel = homeViewModel,
                homeListState = homeListState,
                playerLikeViewModel = PlayerLikeViewModel(FakePlaylistRepository(wrongType), PlaylistSessionState()),
                playlistViewModelFactory = { uuid, trackId ->
                    cachedPlaylistViewModels.getOrPut(uuid to trackId) {
                        val savedState =
                            SavedStateHandle(
                                mapOf(PLAYLIST_UUID_ARGUMENT to uuid, TRACK_ID_ARGUMENT to (trackId ?: -1L)),
                            )
                        PlaylistViewModel(savedState, playlistRepository, PlaylistSessionState())
                    }
                },
            )
        }
    }

    private class FakeFavoritesRepository : FavoritesRepository {
        override suspend fun user(): FavoritesUser = FavoritesUser("Alex", null, "likes")

        override suspend fun songs(playlistId: String): List<FavoriteSong> = emptyList()

        override suspend fun playlists(): List<FavoritePlaylist> =
            (0 until 12).map { index ->
                FavoritePlaylist(
                    uuid = "p$index",
                    name = "Playlist $index",
                    artists = emptyList(),
                    description = null,
                    songCount = 3,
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

    private class FakePlaylistRepository(
        private val wrongType: Boolean,
    ) : PlaylistRepository {
        override suspend fun user(): FavoritesUser = FavoritesUser("Alex", null, "likes")

        override suspend fun playlist(uuid: String): FavoritePlaylist =
            FavoritePlaylist(
                uuid = uuid,
                name = "Night Drive",
                artists = if (wrongType) listOf(FavoriteArtist("artist", "Aurora")) else emptyList(),
                description = null,
                songCount = 3,
                coverPath = null,
                year = null,
                kind = 1,
            )

        override suspend fun songs(
            uuid: String,
            offset: Long,
            limit: Long,
        ): PlaylistSongPage = PlaylistSongPage(emptyList(), 0)

        override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> = emptySet()

        override suspend fun libraryMembership(): Set<String> = emptySet()

        override suspend fun follow(uuid: String) = Unit

        override suspend fun unfollow(uuid: String) = Unit

        override suspend fun like(
            likedPlaylistId: String,
            songId: Long,
        ) = Unit

        override suspend fun unlike(
            likedPlaylistId: String,
            songId: Long,
        ) = Unit

        override fun artworkUrl(path: String?): String? = null
    }
}
