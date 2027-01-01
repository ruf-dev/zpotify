package ru.zpotify.feature.home

import android.content.Context
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.HomeSectionOrder
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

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
    previewCoverCallback: ((String, androidx.compose.ui.geometry.Rect) -> Unit)? = null,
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
        previewCoverCallback = previewCoverCallback,
    )
}

@Suppress("LongMethod", "CyclomaticComplexMethod", "MagicNumber")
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
    previewCoverCallback: ((String, androidx.compose.ui.geometry.Rect) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(HomeSectionOrder.PREFS_NAME, Context.MODE_PRIVATE) }
    val sectionOrder = remember { mutableStateListOf<String>().apply { addAll(HomeSectionOrder.read(prefs)) } }
    val heights = remember { mutableStateMapOf<String, Int>() }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    val dragOffset = remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val haptics = LocalHapticFeedback.current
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
            onCoverRectReported = previewCoverCallback,
        )
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .statusBarsPadding()
                .semantics { testTagsAsResourceId = true }
                .testTag("homeScreen"),
    ) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("homeContentCard"),
            contentPadding = PaddingValues(top = BrandSpacing.Space3, bottom = BrandSpacing.Space4),
        ) {
            items(items = sectionOrder, key = { it }) { key ->
                val activeDrag = draggingKey == key
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size -> heights[key] = size.height }
                            .then(
                                if (activeDrag) {
                                    Modifier
                                        .zIndex(4f)
                                        .graphicsLayer {
                                            translationY = dragOffset.floatValue
                                            scaleX = 1.03f
                                            scaleY = 1.03f
                                            shadowElevation = 18f
                                            shape = RoundedCornerShape(BrandShape.BorderRadiusMd)
                                            clip = false
                                        }.background(
                                            BrandColors.ColorBgBase.copy(alpha = 0.96f),
                                            RoundedCornerShape(BrandShape.BorderRadiusMd),
                                        )
                                } else {
                                    Modifier.animateItem(
                                        fadeInSpec = null,
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        fadeOutSpec = null,
                                    )
                                },
                            ).pointerInput(key) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        settleJob?.cancel()
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dragOffset.floatValue = 0f
                                        draggingKey = key
                                    },
                                    onDragCancel = {
                                        settleJob?.cancel()
                                        val start = dragOffset.floatValue
                                        settleJob =
                                            scope.launch {
                                                Animatable(start).animateTo(0f, spring()) {
                                                    dragOffset.floatValue =
                                                        value
                                                }
                                                draggingKey = null
                                            }
                                    },
                                    onDragEnd = {
                                        HomeSectionOrder.write(prefs, sectionOrder.toList())
                                        settleJob?.cancel()
                                        val start = dragOffset.floatValue
                                        settleJob =
                                            scope.launch {
                                                Animatable(start).animateTo(0f, spring()) {
                                                    dragOffset.floatValue =
                                                        value
                                                }
                                                draggingKey = null
                                            }
                                    },
                                    onDrag = { change, dragAmount ->
                                        settleJob?.cancel()
                                        change.consume()
                                        val currentKey = draggingKey ?: return@detectDragGesturesAfterLongPress
                                        val idxNow = sectionOrder.indexOf(currentKey)
                                        if (idxNow < 0) return@detectDragGesturesAfterLongPress
                                        val ownHeight = (heights[currentKey] ?: 1).coerceAtLeast(1).toFloat()
                                        var idx = idxNow
                                        var newOffset = dragOffset.floatValue + dragAmount.y
                                        while (idx < sectionOrder.lastIndex) {
                                            val nextKey = sectionOrder[idx + 1]
                                            val nextHeight =
                                                (heights[nextKey] ?: ownHeight.toInt()).coerceAtLeast(1).toFloat()
                                            if (HomeReorderMath.shouldSwapDown(newOffset, ownHeight, nextHeight)) {
                                                val mutable = sectionOrder.toMutableList()
                                                val tmp = mutable[idx]
                                                mutable[idx] = mutable[idx + 1]
                                                mutable[idx + 1] = tmp
                                                sectionOrder.clear()
                                                sectionOrder.addAll(mutable)
                                                newOffset = HomeReorderMath.offsetAfterSwapDown(newOffset, nextHeight)
                                                idx++
                                            } else {
                                                break
                                            }
                                        }
                                        while (idx > 0) {
                                            val prevKey = sectionOrder[idx - 1]
                                            val prevHeight =
                                                (heights[prevKey] ?: ownHeight.toInt()).coerceAtLeast(1).toFloat()
                                            if (HomeReorderMath.shouldSwapUp(newOffset, ownHeight, prevHeight)) {
                                                val mutable = sectionOrder.toMutableList()
                                                val tmp = mutable[idx]
                                                mutable[idx] = mutable[idx - 1]
                                                mutable[idx - 1] = tmp
                                                sectionOrder.clear()
                                                sectionOrder.addAll(mutable)
                                                newOffset = HomeReorderMath.offsetAfterSwapUp(newOffset, prevHeight)
                                                idx--
                                            } else {
                                                break
                                            }
                                        }
                                        dragOffset.floatValue = newOffset
                                    },
                                )
                            },
                ) {
                    HomeCategoryContent(
                        sectionKey = key,
                        state = state,
                        artworkUrl = artworkUrl,
                        actions = actions,
                        onMyAlbums = onMyAlbums,
                        onMyPlaylists = onMyPlaylists,
                        onPlayLikedPlaylist = onPlayLikedPlaylist,
                    )
                }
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
