@file:Suppress("MagicNumber")

package ru.zpotify

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.CoverFlightRegistry
import ru.zpotify.designsystem.LocalBackGestureProgress
import ru.zpotify.designsystem.LocalCoverCardFlightEnabled
import ru.zpotify.designsystem.LocalInteractiveBackController
import ru.zpotify.designsystem.LocalIsBackPreview
import ru.zpotify.designsystem.LocalOpenCoverProgress
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.LocalSearchButtonBounds
import ru.zpotify.designsystem.LocalSharedCoverEnabled
import ru.zpotify.designsystem.LocalShellActions
import ru.zpotify.designsystem.ShellActions
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.motionDuration
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.rememberInteractiveBackController
import ru.zpotify.designsystem.scrubbableSwipeBack
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.feature.artist.ARTIST_UUID_ARGUMENT
import ru.zpotify.feature.artist.ArtistRoute
import ru.zpotify.feature.artist.ArtistViewModel
import ru.zpotify.feature.downloads.DownloadsRoute
import ru.zpotify.feature.home.HomeRoute
import ru.zpotify.feature.home.HomeViewModel
import ru.zpotify.feature.home.MyAlbumsRoute
import ru.zpotify.feature.home.MyPlaylistsRoute
import ru.zpotify.feature.player.CrossPlayUiActions
import ru.zpotify.feature.player.CrossPlayViewModel
import ru.zpotify.feature.player.ExpandedPlayerOverlay
import ru.zpotify.feature.player.MiniPlayerBar
import ru.zpotify.feature.playlist.AlbumRoute
import ru.zpotify.feature.playlist.PLAYLIST_UUID_ARGUMENT
import ru.zpotify.feature.playlist.PlaylistRoute
import ru.zpotify.feature.playlist.PlaylistViewModel
import ru.zpotify.feature.playlist.TRACK_ID_ARGUMENT
import ru.zpotify.feature.search.SearchRoute
import ru.zpotify.feature.upload.AddTrackDialog

typealias PlaylistViewModelFactory = @Composable (uuid: String, trackId: Long?) -> PlaylistViewModel

@Suppress("LongMethod", "CyclomaticComplexMethod")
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
    artistViewModel: @Composable () -> ArtistViewModel = { hiltViewModel() },
    playbackController: PlaybackController? = null,
    sidebarContent: (@Composable (onClose: () -> Unit) -> Unit)? = null,
    playerLikeViewModel: PlayerLikeViewModel = hiltViewModel(),
    crossPlayViewModel: CrossPlayViewModel? = null,
) {
    val navController = rememberNavController()
    val drawerController = rememberHomeDrawerController()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val drawerWidth =
        minOf(308.dp, LocalConfiguration.current.screenWidthDp.dp * 0.86f)
    val drawerWidthPx = with(density) { drawerWidth.toPx() }

    val reducedMotion = LocalReducedMotion.current
    val playbackState =
        if (playbackController != null) {
            val collected by playbackController.state.collectAsStateWithLifecycle()
            collected
        } else {
            PlaybackUiState()
        }
    val crossPlayState =
        if (crossPlayViewModel != null) {
            val collected by crossPlayViewModel.state.collectAsStateWithLifecycle()
            collected
        } else {
            CrossPlayUiState()
        }
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    val backController = rememberInteractiveBackController(scope)
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val activityLifecycleOwner = LocalLifecycleOwner.current
    val previousRouteForFlight = navController.previousBackStackEntry?.destination?.route
    val coverCardFlightAllowed =
        previousRouteForFlight == AuthenticatedRoutes.HOME ||
            previousRouteForFlight == AuthenticatedRoutes.MY_ALBUMS ||
            previousRouteForFlight == AuthenticatedRoutes.MY_PLAYLISTS
    var handledRoute by remember { mutableStateOf(currentRoute) }
    if (handledRoute != currentRoute) {
        handledRoute = currentRoute
        backController.onDestinationChanged()
    }
    val isHomeRoute =
        currentRoute == AuthenticatedRoutes.HOME || (currentRoute == null && initialRoute == AuthenticatedRoutes.HOME)
    val playerLikeState by playerLikeViewModel.state.collectAsStateWithLifecycle()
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

    var showAddTrack by rememberSaveable { mutableStateOf(false) }
    val resolvedSidebarContent: @Composable (onClose: () -> Unit) -> Unit =
        sidebarContent ?: { onClose ->
            AppSidebarContent(
                onClose = onClose,
                onHome = { navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false) },
                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                onMyAlbums = { navController.navigateToTab(AuthenticatedRoutes.MY_ALBUMS) },
                onMyPlaylists = { navController.navigateToTab(AuthenticatedRoutes.MY_PLAYLISTS) },
                onSettings = { navController.navigateToTab(AuthenticatedRoutes.SETTINGS) },
                onOpenPlaylist = { uuid ->
                    navController.navigate(AuthenticatedRoutes.playlist(uuid)) { launchSingleTop = true }
                },
                onOpenArtist = { uuid ->
                    navController.navigate(AuthenticatedRoutes.artist(uuid)) { launchSingleTop = true }
                },
                onAddTrack = {
                    onClose()
                    showAddTrack = true
                },
            )
        }
    LaunchedEffect(isHomeRoute) { if (!isHomeRoute) drawerController.resetClosed() }
    CompositionLocalProvider(
        LocalShellActions provides
            ShellActions(
                openSidebar = {
                    if (isHomeRoute) drawerController.open(drawerWidthPx, reducedMotion)
                },
                openSettings = {
                    navController.navigate(AuthenticatedRoutes.SETTINGS) { launchSingleTop = true }
                },
            ),
        LocalBackGestureProgress provides backController.progress,
        LocalInteractiveBackController provides backController,
        LocalCoverCardFlightEnabled provides coverCardFlightAllowed,
        LocalOpenCoverProgress provides backController.openProgress,
        LocalSearchButtonBounds provides backController.searchBounds,
        LocalSharedCoverEnabled provides backController.sharedCoverEnabled,
    ) {
        val drawerScrimVisible by remember(drawerWidthPx) {
            derivedStateOf { drawerController.offsetPx > 1f }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .homeDrawerGestures(
                        controller = drawerController,
                        drawerWidthPx = drawerWidthPx,
                        enabled = isHomeRoute && !playerExpanded,
                        reducedMotion = reducedMotion,
                    ).scrubbableSwipeBack(
                        controller = backController,
                        enabled = !isHomeRoute && !playerExpanded && !drawerController.isOpen,
                        onCommitPop = { navController.safeBack() },
                    ),
        ) {
            if (isHomeRoute) {
                Box(
                    modifier =
                        Modifier
                            .width(drawerWidth)
                            .fillMaxHeight()
                            .testTag("homeDrawerPanel"),
                ) {
                    resolvedSidebarContent { drawerController.close(reducedMotion) }
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationX = drawerController.offsetPx },
            ) {
                HomeRoute(
                    onLogout = onLogout,
                    loggingOut = loggingOut,
                    onSong = onSong,
                    onPlaylist = { uuid -> navController.navigate(AuthenticatedRoutes.playlist(uuid)) },
                    onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                    onSearch = {
                        navController.navigate(AuthenticatedRoutes.SEARCH) { launchSingleTop = true }
                    },
                    onDownloads = {
                        navController.navigate(AuthenticatedRoutes.DOWNLOADS) { launchSingleTop = true }
                    },
                    bottomAccessory = miniPlayerSlot,
                    viewModel = homeViewModel,
                    sharedTransitionScope = null,
                    animatedVisibilityScope = null,
                    listState = homeListState,
                    onMyAlbums = {
                        navController.navigate(AuthenticatedRoutes.MY_ALBUMS) { launchSingleTop = true }
                    },
                    onMyPlaylists = {
                        navController.navigate(AuthenticatedRoutes.MY_PLAYLISTS) { launchSingleTop = true }
                    },
                    previewCoverCallback = { uuid, rect ->
                        CoverFlightRegistry.cardRects[uuid] = rect
                    },
                )
                if (drawerScrimVisible) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha =
                                        (drawerController.offsetPx / drawerWidthPx).coerceIn(0f, 1f) * 0.45f
                                }.background(Color.Black)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { drawerController.close(reducedMotion) },
                                ).testTag("homeDrawerScrim"),
                    )
                }
            }
            if (!isHomeRoute) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(pass = PointerEventPass.Initial).consume()
                                }
                            },
                )
            }

            val myAlbumsGridState = remember { LazyGridState() }
            val myPlaylistsListState = remember { LazyListState() }
            val previewMyAlbumsGridState = remember { LazyGridState() }
            val previewMyPlaylistsListState = remember { LazyListState() }
            val collectionListStates = remember { mutableMapOf<String, LazyListState>() }
            val openedCollectionEntries = remember { mutableSetOf<String>() }
            val zeroProgress = remember { mutableFloatStateOf(0f) }
            val fullOpen = remember { mutableFloatStateOf(1f) }

            var previewEntry by remember { mutableStateOf(navController.previousBackStackEntry) }
            var handoffEntryId by remember { mutableStateOf<String?>(null) }
            var lastDrawnEntryId by remember { mutableStateOf<String?>(null) }
            var lastCurrentEntryId by remember { mutableStateOf(currentBackStackEntry?.id) }

            val currentEntryId = currentBackStackEntry?.id
            if (lastCurrentEntryId != currentEntryId) {
                lastCurrentEntryId = currentEntryId
                if (currentEntryId != null && previewEntry?.id == currentEntryId && !isHomeRoute) {
                    handoffEntryId = currentEntryId
                } else {
                    handoffEntryId = null
                    previewEntry = navController.previousBackStackEntry
                }
            }
            val handoffTargetId = handoffEntryId
            if (handoffTargetId != null) {
                when {
                    currentEntryId != handoffTargetId -> {
                        handoffEntryId = null
                        previewEntry = navController.previousBackStackEntry
                    }

                    isHomeRoute || lastDrawnEntryId == handoffTargetId -> {
                        handoffEntryId = null
                        previewEntry = navController.previousBackStackEntry
                    }
                }
            } else if (!isHomeRoute && backController.progress.value == 0f && !backController.isPreviewActive) {
                val prevNow = navController.previousBackStackEntry
                if (previewEntry?.id != prevNow?.id) previewEntry = prevNow
            }

            val previewRoute = previewEntry?.destination?.route
            LaunchedEffect(previewRoute, isHomeRoute) {
                if (!isHomeRoute) {
                    when (previewRoute) {
                        AuthenticatedRoutes.MY_ALBUMS -> {
                            snapshotFlow {
                                myAlbumsGridState.firstVisibleItemIndex to
                                    myAlbumsGridState.firstVisibleItemScrollOffset
                            }.collect { (index, offset) ->
                                if (!backController.isDragging && backController.progress.value == 0f) {
                                    previewMyAlbumsGridState.scrollToItem(index, offset)
                                }
                            }
                        }

                        AuthenticatedRoutes.MY_PLAYLISTS -> {
                            snapshotFlow {
                                myPlaylistsListState.firstVisibleItemIndex to
                                    myPlaylistsListState.firstVisibleItemScrollOffset
                            }.collect { (index, offset) ->
                                if (!backController.isDragging && backController.progress.value == 0f) {
                                    previewMyPlaylistsListState.scrollToItem(index, offset)
                                }
                            }
                        }
                    }
                }
            }

            val onDestinationDrawn: (String) -> Unit = { id ->
                if (lastDrawnEntryId != id) lastDrawnEntryId = id
            }

            previewEntry
                ?.takeIf { prevEntry ->
                    !isHomeRoute &&
                        prevEntry.destination.route != AuthenticatedRoutes.HOME
                }?.let { prevEntry ->
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(BrandColors.ColorBgBase)
                                .clearAndSetSemantics {}
                                .testTag("stackPreviousPreview")
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(pass = PointerEventPass.Initial).consume()
                                    }
                                },
                    ) {
                        CompositionLocalProvider(
                            LocalIsBackPreview provides true,
                            LocalBackGestureProgress provides zeroProgress,
                            LocalOpenCoverProgress provides fullOpen,
                            LocalViewModelStoreOwner provides prevEntry,
                            LocalLifecycleOwner provides activityLifecycleOwner,
                        ) {
                            when (prevEntry.destination.route) {
                                AuthenticatedRoutes.MY_ALBUMS -> {
                                    MyAlbumsRoute(
                                        viewModel = homeViewModel,
                                        onBack = {},
                                        onAlbum = {},
                                        onHome = {},
                                        onLogout = {},
                                        loggingOut = false,
                                        bottomAccessory = miniPlayerSlot,
                                        sharedTransitionScope = null,
                                        animatedVisibilityScope = null,
                                        gridState = previewMyAlbumsGridState,
                                    )
                                }

                                AuthenticatedRoutes.MY_PLAYLISTS -> {
                                    MyPlaylistsRoute(
                                        viewModel = homeViewModel,
                                        onBack = {},
                                        onPlaylist = {},
                                        onHome = {},
                                        onLogout = {},
                                        loggingOut = false,
                                        bottomAccessory = miniPlayerSlot,
                                        sharedTransitionScope = null,
                                        animatedVisibilityScope = null,
                                        listState = previewMyPlaylistsListState,
                                    )
                                }

                                AuthenticatedRoutes.PLAYLIST -> {
                                    val uuid = prevEntry.arguments?.getString(PLAYLIST_UUID_ARGUMENT).orEmpty()
                                    if (uuid.isNotBlank()) {
                                        val trackId = prevEntry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                                        val previewListState =
                                            remember(prevEntry.id) {
                                                val realListState = collectionListStates[prevEntry.id]
                                                LazyListState(
                                                    firstVisibleItemIndex =
                                                        realListState?.firstVisibleItemIndex ?: 0,
                                                    firstVisibleItemScrollOffset =
                                                        realListState?.firstVisibleItemScrollOffset ?: 0,
                                                )
                                            }
                                        PlaylistRoute(
                                            uuid = uuid,
                                            deepLinkTrackId = null,
                                            onBack = {},
                                            onHome = {},
                                            onLogout = {},
                                            loggingOut = false,
                                            onAlbumRoute = { _, _ -> },
                                            onSearch = {},
                                            onDownloads = {},
                                            onArtist = {},
                                            bottomAccessory = miniPlayerSlot,
                                            viewModel = playlistViewModelFactory(uuid, trackId),
                                            listState = previewListState,
                                            entryKey = prevEntry.id,
                                        )
                                    }
                                }

                                AuthenticatedRoutes.ALBUM -> {
                                    val uuid = prevEntry.arguments?.getString(PLAYLIST_UUID_ARGUMENT).orEmpty()
                                    if (uuid.isNotBlank()) {
                                        val trackId = prevEntry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                                        val previewListState =
                                            remember(prevEntry.id) {
                                                val realListState = collectionListStates[prevEntry.id]
                                                LazyListState(
                                                    firstVisibleItemIndex =
                                                        realListState?.firstVisibleItemIndex ?: 0,
                                                    firstVisibleItemScrollOffset =
                                                        realListState?.firstVisibleItemScrollOffset ?: 0,
                                                )
                                            }
                                        AlbumRoute(
                                            uuid = uuid,
                                            deepLinkTrackId = null,
                                            onBack = {},
                                            onHome = {},
                                            onLogout = {},
                                            loggingOut = false,
                                            onPlaylistRoute = { _, _ -> },
                                            onSearch = {},
                                            onDownloads = {},
                                            onArtist = {},
                                            bottomAccessory = miniPlayerSlot,
                                            viewModel = playlistViewModelFactory(uuid, trackId),
                                            listState = previewListState,
                                            entryKey = prevEntry.id,
                                        )
                                    }
                                }

                                AuthenticatedRoutes.ARTIST -> {
                                    ArtistRoute(
                                        onBack = {},
                                        onAlbum = {},
                                        playbackController = playbackController,
                                        bottomAccessory = miniPlayerSlot,
                                        viewModel = artistViewModel(),
                                    )
                                }
                            }
                        }
                    }
                }

            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                val genericBackLayer: @Composable (entryId: String, content: @Composable () -> Unit) -> Unit =
                    { entryId, content ->
                        if (entryId == currentBackStackEntry?.id) {
                            val p = backController.progress
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        drawContent()
                                        onDestinationDrawn(entryId)
                                    }.graphicsLayer {
                                        val progress = p.value
                                        translationX = size.width * progress
                                        alpha = 1f
                                    },
                            ) { content() }
                        }
                    }
                val searchBackLayer: @Composable (
                    content: @Composable () -> Unit,
                ) -> Unit = { content -> content() }

                NavHost(
                    navController = navController,
                    startDestination = initialRoute,
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        fadeIn(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                    },
                    exitTransition = {
                        fadeOut(motionSpec(reducedMotion, ZpotifyMotion.SLOW))
                    },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    composable(AuthenticatedRoutes.HOME) {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                    composable(
                        route = AuthenticatedRoutes.PLAYLIST,
                        arguments = collectionArguments(),
                    ) { entry ->
                        val uuid = requireNotNull(entry.arguments?.getString(PLAYLIST_UUID_ARGUMENT))
                        LaunchedEffect(entry.id, uuid) {
                            if (openedCollectionEntries.add(entry.id)) backController.startOpen()
                        }
                        val trackId = entry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                        if (entry.id == currentBackStackEntry?.id) {
                            val sharedListState = collectionListStates.getOrPut(entry.id) { LazyListState() }
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            onDestinationDrawn(entry.id)
                                        },
                            ) {
                                PlaylistRoute(
                                    uuid = uuid,
                                    deepLinkTrackId = trackId,
                                    onBack = { backController.closeAnimatedVisual { navController.safeBack() } },
                                    onHome = {
                                        navController.popBackStack(
                                            AuthenticatedRoutes.HOME,
                                            inclusive = false,
                                        )
                                    },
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
                                    onArtist = { navController.navigate(AuthenticatedRoutes.artist(it)) },
                                    bottomAccessory = miniPlayerSlot,
                                    viewModel = playlistViewModelFactory(uuid, trackId),
                                    listState = sharedListState,
                                    entryKey = entry.id,
                                )
                            }
                        }
                    }
                    composable(
                        route = AuthenticatedRoutes.ALBUM,
                        arguments = collectionArguments(),
                    ) { entry ->
                        val uuid = requireNotNull(entry.arguments?.getString(PLAYLIST_UUID_ARGUMENT))
                        val trackId = entry.arguments?.getLong(TRACK_ID_ARGUMENT).toTrackId()
                        LaunchedEffect(entry.id, uuid) {
                            if (openedCollectionEntries.add(entry.id)) backController.startOpen()
                        }
                        if (entry.id == currentBackStackEntry?.id) {
                            val sharedListState = collectionListStates.getOrPut(entry.id) { LazyListState() }
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            onDestinationDrawn(entry.id)
                                        }.testTag("albumRoute-${trackId ?: NO_TRACK_ID}"),
                            ) {
                                AlbumRoute(
                                    uuid = uuid,
                                    deepLinkTrackId = trackId,
                                    onBack = {
                                        backController.closeAnimatedVisual { navController.safeBack() }
                                    },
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
                                    onArtist = { navController.navigate(AuthenticatedRoutes.artist(it)) },
                                    bottomAccessory = miniPlayerSlot,
                                    viewModel = playlistViewModelFactory(uuid, trackId),
                                    listState = sharedListState,
                                    entryKey = entry.id,
                                )
                            }
                        }
                    }
                    composable(
                        route = AuthenticatedRoutes.ARTIST,
                        arguments = listOf(navArgument(ARTIST_UUID_ARGUMENT) { type = NavType.StringType }),
                    ) { entry ->
                        genericBackLayer(entry.id) {
                            ArtistRoute(
                                onBack = {
                                    backController.closeAnimatedVisual { navController.safeBack() }
                                },
                                onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                playbackController = playbackController,
                                bottomAccessory = miniPlayerSlot,
                                viewModel = artistViewModel(),
                            )
                        }
                    }
                    composable(AuthenticatedRoutes.SEARCH) { entry ->
                        if (entry.id == currentBackStackEntry?.id) {
                            searchBackLayer {
                                SearchRoute(
                                    onHome = {
                                        navController.popBackStack(
                                            AuthenticatedRoutes.HOME,
                                            inclusive = false,
                                        )
                                    },
                                    onBack = {
                                        backController.closeAnimatedVisual { navController.safeBack() }
                                    },
                                    onPlaylist = { uuid ->
                                        navController.navigate(AuthenticatedRoutes.playlist(uuid))
                                    },
                                    onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                    onArtist = { uuid -> navController.navigate(AuthenticatedRoutes.artist(uuid)) },
                                    onLogout = onLogout,
                                    loggingOut = loggingOut,
                                    onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                    bottomAccessory = miniPlayerSlot,
                                )
                            }
                        }
                    }
                    composable(AuthenticatedRoutes.DOWNLOADS) { entry ->
                        genericBackLayer(entry.id) {
                            DownloadsRoute(
                                onHome = {
                                    navController.popBackStack(
                                        AuthenticatedRoutes.HOME,
                                        inclusive = false,
                                    )
                                },
                                onBack = {
                                    backController.closeAnimatedVisual { navController.safeBack() }
                                },
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = {},
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                    }
                    composable(AuthenticatedRoutes.MY_ALBUMS) { entry ->
                        genericBackLayer(entry.id) {
                            MyAlbumsRoute(
                                viewModel = homeViewModel,
                                onBack = {
                                    backController.closeAnimatedVisual { navController.safeBack() }
                                },
                                onAlbum = { uuid -> navController.navigate(AuthenticatedRoutes.album(uuid)) },
                                onHome = {
                                    navController.popBackStack(
                                        AuthenticatedRoutes.HOME,
                                        inclusive = false,
                                    )
                                },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                                gridState = myAlbumsGridState,
                            )
                        }
                    }
                    composable(AuthenticatedRoutes.MY_PLAYLISTS) { entry ->
                        genericBackLayer(entry.id) {
                            MyPlaylistsRoute(
                                viewModel = homeViewModel,
                                onBack = {
                                    backController.closeAnimatedVisual { navController.safeBack() }
                                },
                                onPlaylist = { uuid -> navController.navigate(AuthenticatedRoutes.playlist(uuid)) },
                                onHome = {
                                    navController.popBackStack(
                                        AuthenticatedRoutes.HOME,
                                        inclusive = false,
                                    )
                                },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                bottomAccessory = miniPlayerSlot,
                                listState = myPlaylistsListState,
                            )
                        }
                    }
                    composable(AuthenticatedRoutes.SETTINGS) { entry ->
                        genericBackLayer(entry.id) {
                            SettingsRoute(
                                onBack = {
                                    backController.closeAnimatedVisual { navController.safeBack() }
                                },
                                onHome = {
                                    navController.popBackStack(
                                        AuthenticatedRoutes.HOME,
                                        inclusive = false,
                                    )
                                },
                                onSearch = { navController.navigateToTab(AuthenticatedRoutes.SEARCH) },
                                onDownloads = { navController.navigateToTab(AuthenticatedRoutes.DOWNLOADS) },
                                onLogout = onLogout,
                                loggingOut = loggingOut,
                                bottomAccessory = miniPlayerSlot,
                            )
                        }
                    }
                }
            }

            BackHandler(enabled = drawerController.isOpen || drawerController.isDragging) {
                drawerController.close(reducedMotion)
            }
            BackHandler(enabled = !isHomeRoute && !drawerController.isOpen && !playerExpanded) {
                backController.closeAnimatedVisual { navController.safeBack() }
            }

            if (showAddTrack) {
                AddTrackDialog(onDismiss = { showAddTrack = false })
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
                        crossPlayState = crossPlayState,
                        crossPlayActions =
                            crossPlayViewModel?.let { vm ->
                                CrossPlayUiActions(
                                    onRefresh = vm::refresh,
                                    onPlayPause = vm::playPause,
                                    onNext = vm::next,
                                    onPrevious = vm::previous,
                                    onSeek = vm::seek,
                                    onPlayOnThisDevice = vm::playOnThisDevice,
                                    onDismissError = vm::dismissError,
                                )
                            } ?: CrossPlayUiActions(),
                        isCurrentLiked = (playbackState.currentSong?.id in playerLikeState.likedIds),
                        onToggleLike = {
                            playbackState.currentSong?.let { playerLikeViewModel.toggleLike(it.id) }
                        },
                        onToggleShuffle = { playbackController.toggleShuffle() },
                        onToggleRepeat = { playbackController.cycleRepeatMode() },
                        onArtistClick = {
                            val artistUuid =
                                playbackState.currentSong
                                    ?.artists
                                    ?.firstOrNull()
                                    ?.uuid
                                    ?.takeIf { it.isNotBlank() }
                            if (artistUuid != null) {
                                playerExpanded = false
                                navController.navigate(AuthenticatedRoutes.artist(artistUuid)) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onTrackClick = {
                            val source = playbackState.sourceId?.takeIf { it.isNotBlank() }
                            playerExpanded = false
                            if (source != null) {
                                navController.navigate(AuthenticatedRoutes.playlist(source)) {
                                    launchSingleTop =
                                        true
                                }
                            } else {
                                val likedId = playerLikeState.likedPlaylistId
                                if (likedId != null) {
                                    navController.navigate(AuthenticatedRoutes.playlist(likedId)) {
                                        launchSingleTop =
                                            true
                                    }
                                } else {
                                    navController.popBackStack(AuthenticatedRoutes.HOME, inclusive = false)
                                }
                            }
                        },
                    )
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
    const val ARTIST = "artist/{$ARTIST_UUID_ARGUMENT}"

    fun playlist(
        uuid: String,
        trackId: Long? = null,
    ): String = "playlist/${Uri.encode(uuid)}?$TRACK_ID_ARGUMENT=${trackId ?: NO_TRACK_ID}"

    fun album(
        uuid: String,
        trackId: Long? = null,
    ): String = "album/${Uri.encode(uuid)}?$TRACK_ID_ARGUMENT=${trackId ?: NO_TRACK_ID}"

    fun artist(uuid: String): String = "artist/${Uri.encode(uuid)}"
}

private fun androidx.navigation.NavController.safeBack() {
    if (!popBackStack()) {
        navigate(AuthenticatedRoutes.HOME) { launchSingleTop = true }
    }
}

private fun androidx.navigation.NavController.navigateToTab(route: String) {
    navigate(route) { launchSingleTop = true }
}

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
