package ru.zpotify.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

@OptIn(ExperimentalSharedTransitionApi::class)
internal data class HomeActions(
    val onRetrySongs: () -> Unit,
    val onRetryLibrary: () -> Unit,
    val onUnlike: (FavoriteSong) -> Unit,
    val onDismissError: () -> Unit,
    val onSong: (FavoriteSong) -> Unit,
    val onPlaylist: (String) -> Unit,
    val onAlbum: (String) -> Unit = { _ -> },
    val sharedTransitionScope: SharedTransitionScope? = null,
    val animatedVisibilityScope: AnimatedVisibilityScope? = null,
    val onCoverRectReported: ((String, androidx.compose.ui.geometry.Rect) -> Unit)? = null,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Suppress("LongMethod")
internal fun LazyListScope.albumsSection(
    section: Section<List<FavoritePlaylist>>,
    onRetry: () -> Unit,
    artworkUrl: (String?) -> String?,
    actions: HomeActions,
    onHeader: () -> Unit,
) {
    item(key = "albums-title", contentType = "sectionTitle") {
        CategoryHeader(R.string.albums, "albumsHeader", onHeader)
    }
    when (section) {
        Section.Loading -> {
            item(key = "albums-loading", contentType = "albumSkeleton") {
                Box(homeItemModifier().testTag("albumsLoading")) {
                    AlbumSkeletonRow()
                }
            }
        }

        Section.Error -> {
            item(key = "albums-error", contentType = "sectionError") {
                SectionError(
                    sectionName = stringResource(R.string.albums),
                    retryTag = "retryAlbums",
                    onRetry = onRetry,
                    modifier = homeItemModifier(),
                )
            }
        }

        is Section.Content -> {
            if (section.value.isEmpty()) {
                item(key = "albums-empty", contentType = "empty") {
                    EmptySection(
                        id = R.string.no_albums,
                        modifier = homeItemModifier().testTag("albumsEmpty"),
                    )
                }
            } else {
                items(
                    items = section.value.take(ALBUM_COLUMNS).chunked(ALBUM_COLUMNS),
                    key = { row -> "albums-" + row.joinToString { it.uuid } },
                    contentType = { "albumRow" },
                ) { row ->
                    Row(
                        modifier =
                            homeItemModifier()
                                .fillMaxWidth()
                                .padding(horizontal = BrandSpacing.Space4),
                        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                    ) {
                        row.forEach { album ->
                            AlbumCard(
                                item = album,
                                artworkUrl = artworkUrl(album.coverPath),
                                onClick = { actions.onAlbum(album.uuid) },
                                sharedTransitionScope = actions.sharedTransitionScope,
                                animatedVisibilityScope = actions.animatedVisibilityScope,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size < ALBUM_COLUMNS) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.songsSection(
    section: Section<List<FavoriteSong>>,
    unlikeError: Boolean,
    actions: HomeActions,
    artworkUrl: (String?) -> String?,
) {
    item(key = "songs-title", contentType = "sectionTitle") {
        SectionTitle(R.string.songs, homeItemModifier())
    }
    item(key = "unlike-error", contentType = "inlineError") {
        val reducedMotion = LocalReducedMotion.current
        AnimatedVisibility(
            visible = unlikeError,
            modifier = homeItemModifier(),
            enter = fadeIn(motionSpec(reducedMotion)) + expandVertically(motionSpec(reducedMotion)),
            exit = fadeOut(motionSpec(reducedMotion)) + shrinkVertically(motionSpec(reducedMotion)),
        ) {
            UnlikeError(actions.onDismissError)
        }
    }
    when (section) {
        Section.Loading -> {
            items(
                count = SONG_SKELETON_COUNT,
                key = { index -> "songs-loading-$index" },
                contentType = { "songSkeleton" },
            ) { index ->
                SongSkeleton(
                    homeItemModifier()
                        .testTag(if (index == 0) "songsLoading" else "songsLoading-$index"),
                )
            }
        }

        Section.Error -> {
            item(key = "songs-error", contentType = "sectionError") {
                SectionError(
                    sectionName = stringResource(R.string.songs),
                    retryTag = "retrySongs",
                    onRetry = actions.onRetrySongs,
                    modifier = homeItemModifier(),
                )
            }
        }

        is Section.Content -> {
            if (section.value.isEmpty()) {
                item(key = "songs-empty", contentType = "empty") {
                    EmptySection(
                        id = R.string.no_songs,
                        modifier = homeItemModifier().testTag("songsEmpty"),
                    )
                }
            } else {
                songItems(section.value, actions, artworkUrl)
            }
        }
    }
}

private fun LazyListScope.songItems(
    songs: List<FavoriteSong>,
    actions: HomeActions,
    artworkUrl: (String?) -> String?,
) {
    itemsIndexed(
        items = songs,
        key = { _, song -> "song-${song.id}" },
        contentType = { _, _ -> "song" },
    ) { index, song ->
        SongRow(
            song = song,
            artworkUrl = artworkUrl(song.coverPath),
            showDivider = index < songs.lastIndex,
            onUnlike = actions.onUnlike,
            onSong = actions.onSong,
            modifier = homeItemModifier(),
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal fun LazyListScope.playlistsSection(
    section: Section<List<FavoritePlaylist>>,
    user: FavoritesUser?,
    actions: HomeActions,
    artworkUrl: (String?) -> String?,
    onHeader: () -> Unit,
) {
    item(key = "playlists-title", contentType = "sectionTitle") {
        CategoryHeader(R.string.liked_playlists, "playlistsHeader", onHeader)
    }
    when (section) {
        Section.Loading -> {
            item(key = "playlists-loading", contentType = "playlistSkeleton") {
                Box(homeItemModifier().testTag("playlistsLoading")) {
                    PlaylistSkeleton()
                }
            }
        }

        Section.Error -> {
            item(key = "playlists-error", contentType = "sectionError") {
                SectionError(
                    sectionName = stringResource(R.string.playlists),
                    retryTag = "retryPlaylists",
                    onRetry = actions.onRetryLibrary,
                    modifier = homeItemModifier(),
                )
            }
        }

        is Section.Content -> {
            if (section.value.isEmpty()) {
                item(key = "playlists-empty", contentType = "empty") {
                    EmptySection(
                        id = R.string.no_playlists,
                        modifier = homeItemModifier().testTag("playlistsEmpty"),
                    )
                }
            } else {
                items(
                    items = section.value.take(2),
                    key = { playlist -> "playlist-${playlist.uuid}" },
                    contentType = { "playlist" },
                ) { playlist ->
                    PlaylistCardWide(
                        item = playlist,
                        artworkUrl = artworkUrl(playlist.coverPath),
                        avatarUrl = likedPlaylistAvatarUrl(user, playlist),
                        onRetryPreview = actions.onRetryLibrary,
                        onOpen = { actions.onPlaylist(playlist.uuid) },
                        sharedTransitionScope = actions.sharedTransitionScope,
                        animatedVisibilityScope = actions.animatedVisibilityScope,
                        modifier =
                            homeItemModifier()
                                .padding(horizontal = BrandSpacing.Space4),
                    )
                }
            }
        }
    }
}

@Composable
private fun UnlikeError(onDismiss: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = HomeSizes.EmptySectionHeight)
                .padding(horizontal = BrandSpacing.Space4)
                .testTag("unlikeError"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = BrandColors.ColorError,
            modifier = Modifier.size(HomeSizes.ActionIcon),
        )
        Text(
            text = stringResource(R.string.unlike_error),
            modifier =
                Modifier
                    .weight(1f)
                    .padding(horizontal = BrandSpacing.Space2)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.bodySmall,
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(HomeSizes.TouchTarget).testTag("dismissUnlikeError"),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.dismiss_error),
                tint = BrandColors.ColorFgSecondary,
            )
        }
    }
}

internal fun likedPlaylistAvatarUrl(
    user: FavoritesUser?,
    playlist: FavoritePlaylist,
): String? = user?.pictureUrl?.takeIf { user.likedPlaylistId == playlist.uuid && !it.isBlank() }

private const val ALBUM_COLUMNS = 2
private const val SONG_SKELETON_COUNT = 3
