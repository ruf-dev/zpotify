package ru.zpotify.feature.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.sharedPlaylistCover
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.uuidToSeed

@Suppress("LongMethod")
internal fun LazyListScope.likedPlaylistSection(
    state: HomeUiState,
    artworkUrl: (String?) -> String?,
    onPlaylist: (String) -> Unit,
    onPlay: () -> Unit,
    onRetry: () -> Unit,
) {
    item(key = "liked-playlist-card") {
        val user = state.user
        if (state.songs is Section.Loading) {
            SongSkeleton(Modifier.testTag("songsLoading"))
        } else if (user == null) {
            SectionError(stringResource(R.string.songs), "retrySongs", onRetry)
        } else {
            val songs = (state.songs as? Section.Content)?.value.orEmpty()
            val library =
                (state.albums as? Section.Content)?.value.orEmpty() +
                    (state.playlists as? Section.Content)?.value.orEmpty()
            val playlist = library.firstOrNull { it.uuid == user.likedPlaylistId }
            Column {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(BrandSpacing.Space4)
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                            .background(BrandColors.ColorBgCard)
                            .clickable { onPlaylist(user.likedPlaylistId) }
                            .padding(BrandSpacing.Space2)
                            .testTag("likedPlaylistCard"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverWithFallback(
                        coverUrl = artworkUrl(playlist?.coverPath ?: songs.firstOrNull()?.coverPath),
                        avatarUrl = user.pictureUrl,
                        avatarLabel = user.username,
                        preferAvatar = true,
                        collectionUuid = user.likedPlaylistId,
                        seed = uuidToSeed(user.likedPlaylistId),
                        name = stringResource(R.string.liked_playlist_title),
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = BrandSpacing.Space2)) {
                        Text(stringResource(R.string.liked_playlist_title), color = BrandColors.ColorFgPrimary)
                        if (state.songs is Section.Content) {
                            Text(
                                pluralStringResource(R.plurals.song_count, songs.size, songs.size),
                                color = BrandColors.ColorFgSecondary,
                            )
                        }
                    }
                    IconButton(
                        onClick = onPlay,
                        enabled = songs.isNotEmpty(),
                        modifier = Modifier.testTag("likedPlaylistPlay"),
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            stringResource(R.string.play_liked_playlist),
                            tint = BrandColors.ColorFgAccent,
                        )
                    }
                }
                if (state.songs is Section.Error) {
                    SectionError(stringResource(R.string.songs), "retrySongs", onRetry)
                }
            }
        }
    }
}

@Composable
internal fun CategoryHeader(
    id: Int,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = BrandSpacing.Space4)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id),
            Modifier.weight(1f),
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.titleMedium,
        )
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = BrandColors.ColorFgSecondary)
    }
}

@Composable
fun MyAlbumsRoute(
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    onHome: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectionShell(
        state,
        R.string.my_albums,
        "myAlbumsBack",
        onBack,
        onHome,
        onLogout,
        loggingOut,
        onSearch,
        onDownloads,
        bottomAccessory,
        modifier,
    ) {
        when (val albums = state.albums) {
            Section.Loading -> {
                Column { repeat(COLLECTION_SKELETON_ROWS) { AlbumSkeletonRow() } }
            }

            Section.Error -> {
                SectionError(stringResource(R.string.albums), "retryMyAlbums", viewModel::retryLibrary)
            }

            is Section.Content -> {
                if (albums.value.isEmpty()) {
                    EmptySection(R.string.no_albums)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        contentPadding = PaddingValues(BrandSpacing.Space4),
                        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                        verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                    ) {
                        items(albums.value, key = { it.uuid }) { album ->
                            AlbumCard(
                                album,
                                viewModel.artworkUrl(album.coverPath),
                                onClick = { onAlbum(album.uuid) },
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MyPlaylistsRoute(
    onBack: () -> Unit,
    onPlaylist: (String) -> Unit,
    onHome: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSearch: () -> Unit = {},
    onDownloads: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectionShell(
        state,
        R.string.my_playlists,
        "myPlaylistsBack",
        onBack,
        onHome,
        onLogout,
        loggingOut,
        onSearch,
        onDownloads,
        bottomAccessory,
        modifier,
    ) {
        when (val playlists = state.playlists) {
            Section.Loading -> {
                Column { repeat(COLLECTION_SKELETON_ROWS) { PlaylistSkeleton() } }
            }

            Section.Error -> {
                SectionError(stringResource(R.string.playlists), "retryMyPlaylists", viewModel::retryLibrary)
            }

            is Section.Content -> {
                if (playlists.value.isEmpty()) {
                    EmptySection(R.string.no_playlists)
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(BrandSpacing.Space4),
                        verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                    ) {
                        items(playlists.value, key = { it.uuid }) { playlist ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                                        .background(BrandColors.ColorBgCard)
                                        .border(
                                            HomeSizes.Hairline,
                                            BrandColors.ColorBorder,
                                            RoundedCornerShape(BrandShape.BorderRadiusMd),
                                        ).clickable { onPlaylist(playlist.uuid) }
                                        .padding(BrandSpacing.Space3)
                                        .testTag("playlist-${playlist.uuid}"),
                            ) {
                                CoverWithFallback(
                                    coverUrl = viewModel.artworkUrl(playlist.coverPath),
                                    avatarUrl = likedPlaylistAvatarUrl(state.user, playlist),
                                    preferAvatar =
                                        likedPlaylistAvatarUrl(state.user, playlist) != null &&
                                            playlist.uuid == state.user?.likedPlaylistId,
                                    collectionUuid = playlist.uuid,
                                    seed = uuidToSeed(playlist.uuid),
                                    name = playlist.name,
                                    modifier =
                                        Modifier
                                            .size(68.dp)
                                            .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                                            .sharedPlaylistCover(
                                                playlist.uuid,
                                                sharedTransitionScope,
                                                animatedVisibilityScope,
                                            ),
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = BrandSpacing.Space3)) {
                                    Text(
                                        text = playlist.name,
                                        color = BrandColors.ColorFgPrimary,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    playlist.songCount?.let { count ->
                                        Text(
                                            text = stringResource(R.string.tracks, count.toString()),
                                            color = BrandColors.ColorFgSecondary,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = BrandColors.ColorFgSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionShell(
    state: HomeUiState,
    title: Int,
    backTag: String,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    bottomAccessory: @Composable () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize().background(BrandColors.ColorBgBase)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp).testTag(backTag)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.back),
                    tint = BrandColors.ColorFgPrimary,
                )
            }
            Text(
                stringResource(title),
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        bottomAccessory()
        SessionBottomBar(
            user = state.user,
            userLoading = state.userLoading,
            onLogout = onLogout,
            loggingOut = loggingOut,
            onHome = onHome,
            onSearch = onSearch,
            onDownloads = onDownloads,
        )
    }
}

private const val COLLECTION_SKELETON_ROWS = 3
