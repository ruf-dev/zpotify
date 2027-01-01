package ru.zpotify.feature.home

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.HomeSectionOrder
import ru.zpotify.designsystem.CoverFlightRegistry
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.sharedPlaylistCover
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.uuidToSeed

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun HomeCategoryContent(
    sectionKey: String,
    state: HomeUiState,
    artworkUrl: (String?) -> String?,
    actions: HomeActions,
    onMyAlbums: () -> Unit,
    onMyPlaylists: () -> Unit,
    onPlayLikedPlaylist: () -> Unit,
) {
    when (sectionKey) {
        HomeSectionOrder.LIKES -> LikedPlaylistCategory(state, artworkUrl, actions, onPlayLikedPlaylist)
        HomeSectionOrder.ALBUMS -> AlbumsCategory(state, artworkUrl, actions, onMyAlbums)
        HomeSectionOrder.PLAYLISTS -> PlaylistsCategory(state, artworkUrl, actions, onMyPlaylists)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LikedPlaylistCategory(
    state: HomeUiState,
    artworkUrl: (String?) -> String?,
    actions: HomeActions,
    onPlayLikedPlaylist: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        when {
            state.songs is Section.Loading -> {
                Box(Modifier.testTag("songsLoading")) {
                    SongSkeleton()
                }
            }

            state.user == null -> {
                SectionError(
                    sectionName = stringResource(R.string.songs),
                    retryTag = "retrySongs",
                    onRetry = actions.onRetrySongs,
                )
            }

            else -> {
                val songs = (state.songs as? Section.Content)?.value.orEmpty()
                val library =
                    (state.albums as? Section.Content)?.value.orEmpty() +
                        (state.playlists as? Section.Content)?.value.orEmpty()
                val user = state.user
                val playlist = library.firstOrNull { it.uuid == user.likedPlaylistId }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(BrandSpacing.Space4)
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                            .background(BrandColors.ColorBgCard)
                            .clickable { actions.onPlaylist(user.likedPlaylistId) }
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
                        modifier =
                            Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                                .coverRectReporter(
                                    user.likedPlaylistId,
                                    actions.onCoverRectReported,
                                    false,
                                    user.pictureUrl ?: artworkUrl(
                                        playlist?.coverPath ?: songs.firstOrNull()?.coverPath,
                                    ),
                                ).sharedPlaylistCover(
                                    user.likedPlaylistId,
                                    actions.sharedTransitionScope,
                                    actions.animatedVisibilityScope,
                                ),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = BrandSpacing.Space2)) {
                        Text(
                            stringResource(R.string.liked_playlist_title),
                            color = BrandColors.ColorFgPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (state.songs is Section.Content) {
                            Text(
                                pluralStringResource(R.plurals.song_count, songs.size, songs.size),
                                color = BrandColors.ColorFgSecondary,
                            )
                        }
                    }
                    IconButton(
                        onClick = onPlayLikedPlaylist,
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
                    SectionError(
                        sectionName = stringResource(R.string.songs),
                        retryTag = "retrySongs",
                        onRetry = actions.onRetrySongs,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumsCategory(
    state: HomeUiState,
    artworkUrl: (String?) -> String?,
    actions: HomeActions,
    onMyAlbums: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        CategoryHeader(R.string.albums, "albumsHeader", onMyAlbums)
        when (val section = state.albums) {
            Section.Loading -> {
                Box(Modifier.testTag("albumsLoading")) {
                    AlbumSkeletonRow()
                }
            }

            Section.Error -> {
                SectionError(
                    sectionName = stringResource(R.string.albums),
                    retryTag = "retryAlbums",
                    onRetry = actions.onRetryLibrary,
                )
            }

            is Section.Content -> {
                if (section.value.isEmpty()) {
                    EmptySection(id = R.string.no_albums, modifier = Modifier.testTag("albumsEmpty"))
                } else {
                    section.value.take(2).chunked(2).forEach { row ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2),
                            horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                        ) {
                            row.forEach { album ->
                                AlbumCard(
                                    item = album,
                                    artworkUrl = artworkUrl(album.coverPath),
                                    onClick = { actions.onAlbum(album.uuid) },
                                    sharedTransitionScope = actions.sharedTransitionScope,
                                    animatedVisibilityScope = actions.animatedVisibilityScope,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .coverRectReporter(
                                                album.uuid,
                                                actions.onCoverRectReported,
                                                false,
                                                artworkUrl(album.coverPath),
                                            ),
                                )
                            }
                            if (row.size < 2) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PlaylistsCategory(
    state: HomeUiState,
    artworkUrl: (String?) -> String?,
    actions: HomeActions,
    onMyPlaylists: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        CategoryHeader(R.string.liked_playlists, "playlistsHeader", onMyPlaylists)
        when (val section = state.playlists) {
            Section.Loading -> {
                Box(Modifier.testTag("playlistsLoading")) {
                    PlaylistSkeleton()
                }
            }

            Section.Error -> {
                SectionError(
                    sectionName = stringResource(R.string.playlists),
                    retryTag = "retryPlaylists",
                    onRetry = actions.onRetryLibrary,
                )
            }

            is Section.Content -> {
                if (section.value.isEmpty()) {
                    EmptySection(id = R.string.no_playlists, modifier = Modifier.testTag("playlistsEmpty"))
                } else {
                    section.value.take(2).forEach { playlist ->
                        PlaylistCardWide(
                            item = playlist,
                            artworkUrl = artworkUrl(playlist.coverPath),
                            avatarUrl = likedPlaylistAvatarUrl(state.user, playlist),
                            onRetryPreview = actions.onRetryLibrary,
                            onOpen = { actions.onPlaylist(playlist.uuid) },
                            sharedTransitionScope = actions.sharedTransitionScope,
                            animatedVisibilityScope = actions.animatedVisibilityScope,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space1)
                                    .coverRectReporter(
                                        playlist.uuid,
                                        actions.onCoverRectReported,
                                        true,
                                        artworkUrl(playlist.coverPath),
                                    ),
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.coverRectReporter(
    uuid: String,
    callback: ((String, androidx.compose.ui.geometry.Rect) -> Unit)?,
    wideCover: Boolean,
    coverUrl: String? = null,
): Modifier {
    if (callback == null && coverUrl == null) return this
    return this.onGloballyPositioned { coords ->
        if (coverUrl != null) CoverFlightRegistry.cardArtUrls[uuid] = coverUrl
        val b = coords.boundsInWindow()
        val rect =
            if (wideCover) {
                androidx.compose.ui.geometry
                    .Rect(b.left, b.top, b.left + b.height, b.bottom)
            } else {
                b
            }
        callback?.invoke(uuid, rect)
    }
}
