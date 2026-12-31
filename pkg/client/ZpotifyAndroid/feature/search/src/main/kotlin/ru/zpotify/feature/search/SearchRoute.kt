package ru.zpotify.feature.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchSectionFilter
import ru.zpotify.core.data.SearchTrack
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.LocalSearchButtonBounds
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.genieFold
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

private enum class SearchContentMode {
    Prompt,
    Loading,
    Error,
    Empty,
    Results,
}

@Composable
fun SearchRoute(
    onHome: () -> Unit,
    onBack: () -> Unit,
    onPlaylist: (String) -> Unit,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit = {},
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onDownloads: () -> Unit,
    modifier: Modifier = Modifier,
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = viewModel::submitNow,
        onFilterSelect = viewModel::selectFilter,
        onRetry = viewModel::retry,
        onTrackClick = viewModel::playTrack,
        onTrackContainerClick = { track ->
            val uuid = track.containerUuid
            if (uuid != null) {
                viewModel.recordContainerFinding(track)
                if (track.isAlbumContainer) {
                    onAlbum(uuid)
                } else {
                    onPlaylist(uuid)
                }
            }
        },
        onAlbumClick = { album ->
            viewModel.recordAlbumFinding(album)
            onAlbum(album.uuid)
        },
        onPlaylistClick = { playlist ->
            viewModel.recordPlaylistFinding(playlist)
            onPlaylist(playlist.uuid)
        },
        onArtistClick = { artist ->
            viewModel.recordArtistFinding(artist)
            onArtist(artist.uuid)
        },
        onHistoryQueryClick = viewModel::selectHistoryQuery,
        onHistoryItemClick = { item ->
            val type = item.findingType
            val id = item.findingId
            when {
                type == "album" && !id.isNullOrBlank() -> onAlbum(id)
                type == "playlist" && !id.isNullOrBlank() -> onPlaylist(id)
                else -> viewModel.selectHistoryQuery(item.query)
            }
        },
        onBack = onBack,
        onHome = onHome,
        onLogout = onLogout,
        loggingOut = loggingOut,
        onDownloads = onDownloads,
        artworkUrl = viewModel::artworkUrl,
        user = state.user,
        userLoading = state.userLoading,
        modifier = modifier,
        bottomAccessory = bottomAccessory,
    )
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onFilterSelect: (SearchSectionFilter?) -> Unit = {},
    onRetry: () -> Unit = {},
    onTrackClick: (SearchTrack) -> Unit = {},
    onTrackContainerClick: (SearchTrack) -> Unit = {},
    onAlbumClick: (FavoritePlaylist) -> Unit = {},
    onPlaylistClick: (FavoritePlaylist) -> Unit = {},
    onArtistClick: (SearchArtist) -> Unit = {},
    onHistoryQueryClick: (String) -> Unit = {},
    onHistoryItemClick: (SearchHistoryItem) -> Unit = {},
    onBack: () -> Unit = {},
    onHome: () -> Unit = {},
    onLogout: () -> Unit = {},
    loggingOut: Boolean = false,
    onDownloads: () -> Unit = {},
    artworkUrl: (String?) -> String? = { it },
    modifier: Modifier = Modifier,
    user: FavoritesUser? = null,
    userLoading: Boolean = false,
    bottomAccessory: @Composable () -> Unit = {},
) {
    val reducedMotion = LocalReducedMotion.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(KEYBOARD_FOCUS_DELAY_MS)
        runCatching { focusRequester.requestFocus() }
        keyboardController?.show()
    }
    DisposableEffect(Unit) {
        onDispose { keyboardController?.hide() }
    }
    val backProgress = ru.zpotify.designsystem.LocalBackGestureProgress.current
    LaunchedEffect(keyboardController, backProgress) {
        snapshotFlow { backProgress.value > GENIE_KEYBOARD_HIDE_THRESHOLD }.collect { closing ->
            if (closing) keyboardController?.hide()
        }
    }
    val mode =
        when {
            state.error -> SearchContentMode.Error
            state.loading && state.results == null -> SearchContentMode.Loading
            state.results != null && state.visibleResults.isEmpty -> SearchContentMode.Empty
            state.results != null -> SearchContentMode.Results
            else -> SearchContentMode.Prompt
        }

    val searchBounds = ru.zpotify.designsystem.LocalSearchButtonBounds.current
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        BrandColors.ColorBgBase,
                        alpha = (1f - backProgress.value * 1.4f).coerceIn(0f, 1f),
                    )
                }.semantics { testTagsAsResourceId = true }
                .testTag("searchScreen"),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .genieFold(
                        progressProvider = { backProgress.value },
                        targetBoundsProvider = { searchBounds.value },
                    ),
        ) {
            Box(modifier = Modifier.statusBarsPadding()) {
                SearchTopBar(
                    query = state.query,
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmit,
                    onBack = onBack,
                    focusRequester = focusRequester,
                )
            }
            SearchFilterChips(
                selectedFilter = state.selectedFilter,
                onFilterSelect = onFilterSelect,
            )
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        fadeIn(motionSpec(reducedMotion, ZpotifyMotion.QUICK)) togetherWith
                            fadeOut(motionSpec(reducedMotion, ZpotifyMotion.QUICK))
                    },
                    label = "searchContentMode",
                    modifier = Modifier.fillMaxSize(),
                ) { targetMode ->
                    when (targetMode) {
                        SearchContentMode.Prompt -> {
                            SearchPromptContent(
                                history = state.history,
                                artworkUrl = artworkUrl,
                                onHistoryQueryClick = onHistoryQueryClick,
                                onHistoryItemClick = onHistoryItemClick,
                            )
                        }

                        SearchContentMode.Loading -> {
                            SearchResultsSkeleton()
                        }

                        SearchContentMode.Error -> {
                            SearchErrorContent(onRetry = onRetry)
                        }

                        SearchContentMode.Empty -> {
                            SearchEmptyContent(query = state.submittedQuery.ifBlank { state.query.trim() })
                        }

                        SearchContentMode.Results -> {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .testTag("searchResults"),
                                contentPadding =
                                    PaddingValues(
                                        horizontal = BrandSpacing.SpaceLg,
                                        vertical = BrandSpacing.SpaceSm,
                                    ),
                                horizontalAlignment = Alignment.Start,
                            ) {
                                searchResultsSections(
                                    results = state.visibleResults,
                                    currentSongId = state.currentSongId,
                                    isPlaying = state.isPlaying,
                                    artworkUrl = artworkUrl,
                                    onTrackClick = onTrackClick,
                                    onTrackContainerClick = onTrackContainerClick,
                                    onAlbumClick = onAlbumClick,
                                    onPlaylistClick = onPlaylistClick,
                                    onArtistClick = onArtistClick,
                                )
                            }
                        }
                    }
                }
            }
        }
        bottomAccessory()
        SessionBottomBar(
            user = user,
            userLoading = userLoading,
            onLogout = onLogout,
            loggingOut = loggingOut,
            onHome = onHome,
            onSearch = {},
            onDownloads = onDownloads,
        )
    }
}

private const val KEYBOARD_FOCUS_DELAY_MS = 120L
private const val GENIE_KEYBOARD_HIDE_THRESHOLD = 0.005f
