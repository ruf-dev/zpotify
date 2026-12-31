@file:Suppress("MagicNumber")

package ru.zpotify

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.LocalShellActions
import ru.zpotify.designsystem.ShellActions
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.motionDuration
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.feature.downloads.DownloadsRoute
import ru.zpotify.feature.home.HomeRoute
import ru.zpotify.feature.home.HomeViewModel
import ru.zpotify.feature.home.MyAlbumsRoute
import ru.zpotify.feature.home.MyPlaylistsRoute
import ru.zpotify.feature.player.ExpandedPlayerOverlay
import ru.zpotify.feature.player.MiniPlayerBar
import ru.zpotify.feature.playlist.AlbumRoute
import ru.zpotify.feature.playlist.PLAYLIST_UUID_ARGUMENT
import ru.zpotify.feature.playlist.PlaylistRoute
import ru.zpotify.feature.playlist.PlaylistViewModel
import ru.zpotify.feature.playlist.TRACK_ID_ARGUMENT
import ru.zpotify.feature.search.SearchRoute

typealias PlaylistViewModelFactory = @Composable (uuid: String, trackId: Long?) -> PlaylistViewModel

@Suppress("LongMethod")
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatedNavigation(
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSong: (FavoriteSong) -> Unit = {},
    initialRoute: String = AuthenticatedRoutes.HOME,
    homeViewModel: HomeViewModel = hiltViewModel(),
    homeListState: LazyListState = rememberLazyListState(),
    playlistViewModelFactory: PlaylistViewModelFactory = { _, _ -> hiltViewModel() },
    playbackController: PlaybackController? = null,
    sidebarContent: (@Composable (DrawerState) -> Unit)? = null,
) {
    val navController = rememberNavController()
    val resolvedSidebarContent: @Composable (DrawerState) -> Unit =
        sidebarContent ?: { drawerState ->
            AppSidebarContent(
                drawerState = drawerState,
                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                onMyAlbums = { navController.navigateToTab(AuthenticatedRoutes.MY_ALBUMS) },
                onMyPlaylists = { navController.navigateToTab(AuthenticatedRoutes.MY_PLAYLISTS) },
                onSettings = { navController.navigateToTab(AuthenticatedRoutes.SETTINGS) },
                onOpenPlaylist = { uuid ->
                    navController.navigate(AuthenticatedRoutes.playlist(uuid)) { launchSingleTop = true }
                },
            )
        }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val playbackState =
        if (playbackController != null) {
            val collected by playbackController.state.collectAsStateWithLifecycle()
            collected
        } else {
            PlaybackUiState()
        }
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playbackState.currentSong?.id) {
        if (playbackState.currentSong == null) playerExpanded = false
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomBarClearance = SessionBottomBarHeight + navBottom
    val miniPlayerSlot: @Composable () -> Unit = {
        val controller = playbackController
        if (controller != null) {
            MiniPlayerBar(
                state = playbackState,
                onExpand = { playerExpanded = true },
                onToggle = { controller.togglePlayPause() },
                onNext = { controller.next() },
                onPrevious = { controller.previous() },
            )
        }
    }

    CompositionLocalProvider(
        LocalShellActions provides
            ShellActions(
                openSidebar = { scope.launch { drawerState.open() } },
                openSettings = {
                    navController.navigate(AuthenticatedRoutes.SETTINGS) { launchSingleTop = true }
                },
            ),
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = { resolvedSidebarContent(drawerState) },
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                BackHandler(enabled = drawerState.isOpen) {
                    scope.launch { drawerState.close() }
                }
                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    val slideDuration = motionDuration(reducedMotion, ZpotifyMotion.SLOW)
                    NavHost(
                        navController = navController,
                        startDestination = initialRoute,
                        enterTransition = {
                            if (isTabRoute(targetState.destination.route)) {
                                fadeIn(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                            } else {
                                slideInHorizontally(
                                    initialOffsetX = { it / 4 },
                                    animationSpec = tween<IntOffset>(durationMillis = slideDuration),
                                ) + fadeIn(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                            }
                        },
                        exitTransition = {
                            if (isTabRoute(targetState.destination.route)) {
                                fadeOut(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                            } else {
                                slideOutHorizontally(
                                    targetOffsetX = { -it / 5 },
                                    animationSpec = tween<IntOffset>(durationMillis = slideDuration),
                                ) + fadeOut(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                            }
                        },
                        popEnterTransition = {
                            slideInHorizontally(
                                initialOffsetX = { -it / 4 },
                                animationSpec = tween<IntOffset>(durationMillis = slideDuration),
                            ) + fadeIn(motionSpec(reducedMotion, ZpotifyMotion.QUICK))
                        },
                        popExitTransition = {
                            slideOutHorizontally(
                                targetOffsetX = { it },
                                animationSpec = tween<IntOffset>(durationMillis = slideDuration),
                            )
                        },
                    ) {
                        composable(AuthenticatedRoutes.HOME) {
                            HomeRoute(
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onSong = onSong,
                                onPlaylist = { uuid -> navController.navigate(AuthenticatedRoutes.playlist(uuid)) },
                                onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                onMyAlbums = {
                                    navController.navigate(AuthenticatedRoutes.MY_ALBUMS) { launchSingleTop = true }
                                },
                                onMyPlaylists = {
                                    navController.navigate(AuthenticatedRoutes.MY_PLAYLISTS) { launchSingleTop = true }
                                },
                                onSearch = {
                                    navController.navigate(AuthenticatedRoutes.SEARCH) { launchSingleTop = true }
                                },
                                onDownloads = {
                                    navController.navigate(AuthenticatedRoutes.DOWNLOADS) { launchSingleTop = true }
                                },
                                bottomAccessory = miniPlayerSlot,
                                viewModel = homeViewModel,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@composable,
                                listState = homeListState,
                            )
                        }
                        composable(
                            route = AuthenticatedRoutes.PLAYLIST,
                            arguments = collectionArguments(),
                        ) { entry ->
                            val uuid = requireNotNull(entry.arguments?.getString(PLAYLIST_UUID_ARGUMENT))
                            val trackId = entry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                            PlaylistRoute(
                                uuid = uuid,
                                deepLinkTrackId = trackId,
                                onBack = { navController.safeBack() },
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onAlbumRoute = { albumUuid, albumTrackId ->
                                    navController.navigate(AuthenticatedRoutes.album(albumUuid, albumTrackId)) {
                                        popUpTo(AuthenticatedRoutes.PLAYLIST) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                                viewModel = playlistViewModelFactory(uuid, trackId),
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@composable,
                            )
                        }
                        composable(
                            route = AuthenticatedRoutes.ALBUM,
                            arguments = collectionArguments(),
                        ) { entry ->
                            val uuid = requireNotNull(entry.arguments?.getString(PLAYLIST_UUID_ARGUMENT))
                            val trackId = entry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .testTag("albumRoute-${trackId ?: NO_TRACK_ID}"),
                            ) {
                                AlbumRoute(
                                    uuid = uuid,
                                    deepLinkTrackId = trackId,
                                    onBack = { navController.safeBack() },
                                    onHome = {
                                        navController.popBackStack(
                                            AuthenticatedRoutes.HOME,
                                            inclusive = false,
                                        )
                                    },
                                    onLogout = onLogout,
                                    loggingOut = loggingOut,
                                    onPlaylistRoute = { playlistUuid, playlistTrackId ->
                                        navController.navigate(
                                            AuthenticatedRoutes.playlist(playlistUuid, playlistTrackId),
                                        ) {
                                            popUpTo(AuthenticatedRoutes.ALBUM) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                    onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                    bottomAccessory = miniPlayerSlot,
                                    viewModel = playlistViewModelFactory(uuid, trackId),
                                )
                            }
                        }
                        composable(AuthenticatedRoutes.SEARCH) {
                            SearchRoute(
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onBack = { navController.safeBack() },
                                onPlaylist = { uuid -> navController.navigate(AuthenticatedRoutes.playlist(uuid)) },
                                onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                        composable(AuthenticatedRoutes.DOWNLOADS) {
                            DownloadsRoute(
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onBack = { navController.safeBack() },
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = {},
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                        composable(AuthenticatedRoutes.MY_ALBUMS) {
                            MyAlbumsRoute(
                                viewModel = homeViewModel,
                                onBack = { navController.safeBack() },
                                onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                        composable(AuthenticatedRoutes.MY_PLAYLISTS) {
                            MyPlaylistsRoute(
                                viewModel = homeViewModel,
                                onBack = { navController.safeBack() },
                                onPlaylist = { uuid -> navController.navigate(AuthenticatedRoutes.playlist(uuid)) },
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                        composable(AuthenticatedRoutes.SETTINGS) {
                            SettingsRoute(
                                onBack = { navController.safeBack() },
                                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                    }
                }

                if (playbackController != null) {
                    AnimatedVisibility(
                        visible = playerExpanded && playbackState.currentSong != null,
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxSize()
                                .padding(bottom = bottomBarClearance),
                        enter =
                            slideInVertically(
                                initialOffsetY = { it },
                                animationSpec =
                                    tween<IntOffset>(
                                        durationMillis = slideDurationForOverlay(reducedMotion),
                                    ),
                            ) + fadeIn(motionSpec(reducedMotion)),
                        exit =
                            slideOutVertically(
                                targetOffsetY = { it },
                                animationSpec =
                                    tween<IntOffset>(
                                        durationMillis = slideDurationForOverlay(reducedMotion),
                                    ),
                            ) + fadeOut(motionSpec(reducedMotion)),
                    ) {
                        ExpandedPlayerOverlay(
                            state = playbackState,
                            onClose = { playerExpanded = false },
                            onToggle = { playbackController.togglePlayPause() },
                            onNext = { playbackController.next() },
                            onPrevious = { playbackController.previous() },
                            onSeekFraction = { playbackController.seekToFraction(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

object AuthenticatedRoutes {
    const val HOME = "home"
    const val PLAYLIST = "playlist/{$PLAYLIST_UUID_ARGUMENT}?$TRACK_ID_ARGUMENT={$TRACK_ID_ARGUMENT}"
    const val ALBUM = "album/{$PLAYLIST_UUID_ARGUMENT}?$TRACK_ID_ARGUMENT={$TRACK_ID_ARGUMENT}"
    const val SEARCH = "search"
    const val DOWNLOADS = "downloads"
    const val MY_ALBUMS = "my_albums"
    const val MY_PLAYLISTS = "my_playlists"
    const val SETTINGS = "settings"

    fun playlist(
        uuid: String,
        trackId: Long? = null,
    ): String = "playlist/${Uri.encode(uuid)}?$TRACK_ID_ARGUMENT=${trackId ?: NO_TRACK_ID}"

    fun album(
        uuid: String,
        trackId: Long? = null,
    ): String = "album/${Uri.encode(uuid)}?$TRACK_ID_ARGUMENT=${trackId ?: NO_TRACK_ID}"
}

private fun androidx.navigation.NavController.safeBack() {
    if (!popBackStack()) {
        navigate(AuthenticatedRoutes.HOME) { launchSingleTop = true }
    }
}

private fun androidx.navigation.NavController.navigateToTab(route: String) {
    navigate(route) { launchSingleTop = true }
}

private fun isTabRoute(route: String?): Boolean =
    route == AuthenticatedRoutes.HOME ||
        route == AuthenticatedRoutes.SEARCH ||
        route == AuthenticatedRoutes.DOWNLOADS ||
        route == AuthenticatedRoutes.MY_ALBUMS ||
        route == AuthenticatedRoutes.MY_PLAYLISTS ||
        route == AuthenticatedRoutes.SETTINGS

private fun slideDurationForOverlay(reduced: Boolean): Int = motionDuration(reduced, ZpotifyMotion.SLOW)

private fun collectionArguments() =
    listOf(
        navArgument(PLAYLIST_UUID_ARGUMENT) { type = NavType.StringType },
        navArgument(TRACK_ID_ARGUMENT) {
            type = NavType.LongType
            defaultValue = NO_TRACK_ID
        },
    )

private fun Long?.toTrackId(): Long? = this?.takeIf { it != NO_TRACK_ID }

private const val NO_TRACK_ID = -1L
private val SessionBottomBarHeight = 54.dp
