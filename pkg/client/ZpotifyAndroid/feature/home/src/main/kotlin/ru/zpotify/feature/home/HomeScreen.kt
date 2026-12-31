package ru.zpotify.feature.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.motionDuration
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeRoute(
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSong: (FavoriteSong) -> Unit = {},
    onPlaylist: (String) -> Unit,
    onAlbum: (String) -> Unit = {},
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listState: LazyListState = rememberLazyListState(),
    onMyAlbums: () -> Unit = {},
    onMyPlaylists: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onRetrySongs = viewModel::retrySongs,
        onRetryLibrary = viewModel::retryLibrary,
        onUnlike = viewModel::unlike,
        onDismissError = viewModel::dismissUnlikeError,
        artworkUrl = viewModel::artworkUrl,
        onLogout = onLogout,
        loggingOut = loggingOut,
        onSong = { song ->
            viewModel.playSong(song)
            onSong(song)
        },
        onPlaylist = onPlaylist,
        onAlbum = onAlbum,
        onSearch = onSearch,
        onDownloads = onDownloads,
        bottomAccessory = bottomAccessory,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        listState = listState,
        onMyAlbums = onMyAlbums,
        onMyPlaylists = onMyPlaylists,
        onPlayLikedPlaylist = viewModel::playLikedPlaylist,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onRetrySongs: () -> Unit,
    onRetryLibrary: () -> Unit,
    onUnlike: (FavoriteSong) -> Unit,
    onDismissError: () -> Unit,
    artworkUrl: (String?) -> String?,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSong: (FavoriteSong) -> Unit,
    onPlaylist: (String) -> Unit,
    onAlbum: (String) -> Unit = {},
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listState: LazyListState = rememberLazyListState(),
    onMyAlbums: () -> Unit = {},
    onMyPlaylists: () -> Unit = {},
    onPlayLikedPlaylist: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val actions =
        HomeActions(
            onRetrySongs = onRetrySongs,
            onRetryLibrary = onRetryLibrary,
            onUnlike = onUnlike,
            onDismissError = onDismissError,
            onSong = onSong,
            onPlaylist = onPlaylist,
            onAlbum = onAlbum,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true }
                .testTag("homeScreen"),
    ) {
        HomeEntrance(modifier = Modifier.statusBarsPadding()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = BrandSpacing.Space4),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.favorites),
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                            .background(BrandColors.ColorBgAccent)
                            .border(
                                width = HomeSizes.Hairline,
                                color = BrandColors.ColorBorderBright,
                                shape = RoundedCornerShape(BrandShape.BorderRadiusPill),
                            ).padding(
                                horizontal = BrandSpacing.Space4,
                                vertical = HomeSizes.SegmentVerticalPadding,
                            ).testTag("favorites"),
                    color = BrandColors.ColorFgPrimary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = BrandTypography.FontSizeBase),
                    fontWeight = FontWeight.Medium,
                    letterSpacing = HomeTypography.SegmentLetterSpacing,
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(HomeSizes.CONTENT_CARD_WIDTH_FRACTION)
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = BrandSpacing.Space3)
                    .clip(RoundedCornerShape(BrandShape.BorderRadius))
                    .background(BrandColors.ColorBgSecondary)
                    .border(
                        width = HomeSizes.Hairline,
                        color = BrandColors.ColorBorderBright,
                        shape = RoundedCornerShape(BrandShape.BorderRadius),
                    ).testTag("homeContentCard"),
        ) {
            likedPlaylistSection(state, artworkUrl, onPlaylist, onPlayLikedPlaylist, onRetrySongs)
            albumsSection(
                section = state.albums,
                onRetry = actions.onRetryLibrary,
                artworkUrl = artworkUrl,
                actions = actions,
                onHeader = onMyAlbums,
            )
            playlistsSection(
                section = state.playlists,
                user = state.user,
                actions = actions,
                artworkUrl = artworkUrl,
                onHeader = onMyPlaylists,
            )
            item(key = "bottom-spacer") {
                Spacer(Modifier.height(BrandSpacing.Space4))
            }
        }
        bottomAccessory()
        BottomBar(
            user = state.user,
            userLoading = state.userLoading,
            onLogout = onLogout,
            loggingOut = loggingOut,
            onHome = {
                scope.launch {
                    if (reducedMotion) {
                        listState.scrollToItem(0)
                    } else {
                        listState.animateScrollToItem(0)
                    }
                }
            },
            onSearch = onSearch,
            onDownloads = onDownloads,
        )
    }
}

@Composable
private fun HomeEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { entered = true }
    val duration = motionDuration(reducedMotion, HomeMotion.ENTRANCE_MILLIS)
    val delay = if (reducedMotion) 0 else HomeMotion.ENTRANCE_DELAY_MILLIS
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(duration, delayMillis = delay, easing = ZpotifyMotion.EmphasizedEasing),
        label = "homeEntranceAlpha",
    )
    val offset by animateDpAsState(
        targetValue = if (entered) HomeSizes.Zero else HomeSizes.EntranceOffset,
        animationSpec = tween(duration, delayMillis = delay, easing = ZpotifyMotion.EmphasizedEasing),
        label = "homeEntranceOffset",
    )
    Box(
        modifier =
            modifier.graphicsLayer {
                this.alpha = alpha
                translationY = offset.toPx()
            },
    ) {
        content()
    }
}

@Composable
private fun BottomBar(
    user: FavoritesUser?,
    userLoading: Boolean,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
) {
    ru.zpotify.designsystem.SessionBottomBar(
        user = user,
        userLoading = userLoading,
        onLogout = onLogout,
        loggingOut = loggingOut,
        onHome = onHome,
        onSearch = onSearch,
        onDownloads = onDownloads,
    )
}
