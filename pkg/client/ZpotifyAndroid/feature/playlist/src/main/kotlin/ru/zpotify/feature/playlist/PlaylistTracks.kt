@file:Suppress("MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography

@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
internal fun LazyListScope.playlistTracks(
    state: PlaylistUiState,
    isAlbum: Boolean,
    onPlayTrack: (FavoriteSong) -> Unit,
    onDownload: (FavoriteSong) -> Unit,
    onDismissDownloadError: () -> Unit,
    onRetrySongs: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryMembership: () -> Unit,
    onToggleLike: (FavoriteSong) -> Unit,
    onPickTrack: (FavoriteSong) -> Unit,
    onRemoveTrack: (FavoriteSong) -> Unit,
    flashTrackId: Long?,
    flashProgress: Float,
    draggingTrackId: Long? = null,
    trackDragOffset: Float = 0f,
    onTrackDragStart: (FavoriteSong) -> Unit = {},
    onTrackDragDelta: (FavoriteSong, Float) -> Unit = { _, _ -> },
    onTrackDragEnd: () -> Unit = {},
    onEditTrack: (FavoriteSong) -> Unit = {},
    onSendTelegram: (FavoriteSong) -> Unit = {},
) {
    if (state.downloadError || state.membershipStatus == LikedMembershipStatus.Error) {
        item(key = "membership-state", contentType = "membershipState") {
            if (state.downloadError) {
                TextButton(onClick = onDismissDownloadError) {
                    Text(stringResource(R.string.download_error), color = BrandColors.ColorError)
                }
            }
            Box(Modifier.padding(horizontal = PlaylistSizes.ContentHorizontal)) {
                MembershipStatusRow(state, onRetryMembership)
            }
        }
    }
    when (state.songsStatus) {
        PlaylistSongsStatus.Loading -> {
            item(key = "tracks-header-loading") {
                TrackHeaderSkeleton()
            }
            items(count = INITIAL_TRACK_SKELETONS, key = { "track-skeleton-$it" }) {
                TrackRowSkeleton()
            }
        }

        PlaylistSongsStatus.Error -> {
            item(key = "tracks-error") {
                PlaylistInlineError(
                    titleRes = R.string.tracks_load_error,
                    onRetry = onRetrySongs,
                    testTag = "playlistTracksError",
                )
            }
        }

        PlaylistSongsStatus.Content -> {
            item(key = "tracks-header", contentType = "tracksHeader") {
                TrackHeader()
            }
            if (state.songs.isEmpty()) {
                item(key = "tracks-empty", contentType = "empty") {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(PlaylistSizes.EmptyHeight)
                                .padding(horizontal = PlaylistSizes.ContentHorizontal)
                                .testTag("playlistEmpty"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.no_tracks),
                            color = BrandColors.ColorFgSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                items(
                    items = state.songs,
                    key = { song -> "track-${song.id}" },
                    contentType = { "track" },
                ) { song ->
                    val isDragRow = song.id == draggingTrackId
                    TrackRow(
                        song = song,
                        state = state,
                        isAlbum = isAlbum,
                        onPlayTrack = onPlayTrack,
                        onDownload = onDownload,
                        onToggleLike = onToggleLike,
                        onPickTrack = onPickTrack,
                        onRemoveTrack = onRemoveTrack,
                        flashProgress = if (song.id == flashTrackId) flashProgress else 0f,
                        onEditTrack = onEditTrack,
                        onSendTelegram = onSendTelegram,
                        onTrackDragStart = onTrackDragStart,
                        onTrackDragDelta = onTrackDragDelta,
                        onTrackDragEnd = onTrackDragEnd,
                        isDraggingRow = isDragRow,
                        trackDragOffset = trackDragOffset,
                        modifier =
                            (if (isDragRow) Modifier else playlistItemModifier())
                                .zIndex(if (isDragRow) 3f else 0f)
                                .padding(horizontal = PlaylistSizes.ContentHorizontal),
                    )
                }
            }
            if (state.appendLoading) {
                items(count = APPEND_TRACK_SKELETONS, key = { "append-skeleton-$it" }) { index ->
                    TrackRowSkeleton(Modifier.testTag("append-skeleton-$index"))
                }
            }
            if (state.appendError) {
                item(key = "append-error") {
                    PlaylistInlineError(
                        titleRes = R.string.append_load_error,
                        onRetry = onRetrySongs,
                        testTag = "playlistAppendError",
                    )
                }
            }
            if (state.hasMorePages && !state.appendLoading && !state.appendError) {
                item(key = "load-more") {
                    TextButton(
                        onClick = onLoadMore,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PlaylistSizes.ContentHorizontal, vertical = BrandSpacing.Space2)
                                .heightIn(min = PlaylistSizes.LoadMoreHeight)
                                .border(
                                    width = PlaylistSizes.LoadMoreBorder,
                                    color = BrandColors.ColorBgAccent,
                                    shape = RoundedCornerShape(BrandShape.BorderRadiusPill),
                                ).testTag("playlistLoadMore"),
                    ) {
                        Text(stringResource(R.string.load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun MembershipStatusRow(
    state: PlaylistUiState,
    onRetry: () -> Unit,
) {
    when (state.membershipStatus) {
        LikedMembershipStatus.Loading -> {
            // Track skeletons indicate loading; no membership status row is shown.
        }

        LikedMembershipStatus.Error -> {
            PlaylistInlineError(
                titleRes = R.string.liked_status_error,
                onRetry = onRetry,
                testTag = "playlistMembershipError",
            )
        }

        LikedMembershipStatus.Known -> {
            // Like mutation failures surface in the bottom ActionFeedback pill.
        }
    }
}

@Composable
private fun TrackHeader() {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PlaylistSizes.TrackHeaderMinHeight)
                .padding(horizontal = PlaylistSizes.ContentHorizontal)
                .padding(
                    start = BrandSpacing.Space2,
                    end = BrandSpacing.Space2,
                    bottom = BrandSpacing.Space2,
                ).drawBehind {
                    drawLine(
                        color = BrandColors.ColorBorder,
                        start =
                            androidx.compose.ui.geometry
                                .Offset(0f, size.height),
                        end =
                            androidx.compose.ui.geometry
                                .Offset(size.width, size.height),
                        strokeWidth = PlaylistSizes.Hairline.toPx(),
                    )
                }.testTag("playlistTrackHeader"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.track_title),
            modifier = Modifier.weight(1f),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = PlaylistTypography.LabelLetterSpacing,
        )
        Text(
            text = stringResource(R.string.track_time),
            modifier = Modifier.width(PlaylistSizes.TrackDurationWidth),
            textAlign = TextAlign.End,
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = PlaylistTypography.LabelLetterSpacing,
        )
        Spacer(Modifier.width(PlaylistSizes.RowTrailingIconsWidth))
    }
}

@Composable
@Suppress("CyclomaticComplexMethod", "MagicNumber")
private fun TrackRow(
    song: FavoriteSong,
    state: PlaylistUiState,
    isAlbum: Boolean,
    onPlayTrack: (FavoriteSong) -> Unit,
    onDownload: (FavoriteSong) -> Unit,
    onToggleLike: (FavoriteSong) -> Unit,
    flashProgress: Float,
    onPickTrack: (FavoriteSong) -> Unit,
    onRemoveTrack: (FavoriteSong) -> Unit,
    onEditTrack: (FavoriteSong) -> Unit = {},
    onSendTelegram: (FavoriteSong) -> Unit = {},
    onTrackDragStart: (FavoriteSong) -> Unit = {},
    onTrackDragDelta: (FavoriteSong, Float) -> Unit = { _, _ -> },
    onTrackDragEnd: () -> Unit = {},
    isDraggingRow: Boolean = false,
    trackDragOffset: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val liked = song.id in state.likedSongIds
    val pending = song.id in state.pendingLikeIds
    val membershipKnown = state.membershipStatus == LikedMembershipStatus.Known
    val scale = remember { Animatable(1f) }
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(pending, reducedMotion) {
        if (pending && !reducedMotion) {
            scale.snapTo(1f)
            scale.animateTo(1.4f, tween(PlaylistMotion.HEART_POP_FIRST_MS))
            scale.animateTo(0.88f, tween(PlaylistMotion.HEART_POP_SECOND_MS))
            scale.animateTo(1f, tween(PlaylistMotion.HEART_POP_THIRD_MS))
        } else {
            scale.snapTo(1f)
        }
    }
    val flashColor = BrandColors.ColorAccentGlow.copy(alpha = flashProgress * PlaylistSizes.FLASH_MAX_ALPHA)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = PlaylistSizes.TrackRowMinHeight)
                .background(flashColor, RoundedCornerShape(BrandShape.BorderRadiusSm))
                .clickable(enabled = song.filePath.isNotBlank()) { onPlayTrack(song) }
                .drawBehind {
                    if (flashProgress > 0.5f) {
                        drawRect(
                            color = BrandColors.ColorFgAccent,
                            topLeft = androidx.compose.ui.geometry.Offset.Zero,
                            size =
                                androidx.compose.ui.geometry
                                    .Size(PlaylistSizes.FlashBorder.toPx(), size.height),
                        )
                    }
                }.padding(horizontal = BrandSpacing.Space2, vertical = BrandSpacing.Space1)
                .graphicsLayer {
                    translationY = if (isDraggingRow) trackDragOffset else 0f
                }.testTag("track-${song.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val artistLine =
            if (isAlbum) {
                val albumArtists = state.metadata?.artists.orEmpty()
                if (albumArtists.size == 1) {
                    val featured = song.artists.filterNot { it.uuid == albumArtists.first().uuid }
                    if (featured.isEmpty()) {
                        ""
                    } else {
                        stringResource(
                            R.string.featured_artists,
                            featured.joinToString { it.name },
                        )
                    }
                } else {
                    ""
                }
            } else {
                song.artists.joinToString { it.name }.ifBlank { stringResource(R.string.unknown) }
            }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color =
                    if (state.currentPlayingSongId ==
                        song.id
                    ) {
                        BrandColors.ColorFgAccent
                    } else {
                        BrandColors.ColorFgPrimary
                    },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artistLine.isNotBlank()) {
                Text(
                    text = artistLine,
                    color = BrandColors.ColorFgTertiary,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.currentPlayingSongId == song.id && state.isPlaybackActive) {
            Icon(
                Icons.Filled.GraphicEq,
                contentDescription = stringResource(R.string.now_playing),
                tint = BrandColors.ColorFgAccent,
                modifier = Modifier.size(PlaylistSizes.SmallIcon),
            )
        }
        Text(
            text = formatTrackDuration(song.durationSec),
            modifier = Modifier.width(PlaylistSizes.TrackDurationWidth),
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
        Spacer(Modifier.width(BrandSpacing.Space1))
        IconButton(
            onClick = { onToggleLike(song) },
            enabled = membershipKnown && !pending,
            modifier =
                Modifier
                    .size(36.dp)
                    .minimumInteractiveComponentSize()
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        alpha = if (pending) 0.5f else 1f
                    }.testTag("likeTrack-${song.id}"),
        ) {
            Icon(
                imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription =
                    stringResource(
                        if (membershipKnown) {
                            if (liked) R.string.unlike_track else R.string.like_track
                        } else {
                            R.string.liked_status_unavailable_track
                        },
                        song.title,
                    ),
                tint =
                    when {
                        !membershipKnown -> BrandColors.ColorFgDisabled
                        liked -> BrandColors.ColorFgAccent
                        else -> BrandColors.ColorFgSecondary
                    },
                modifier = Modifier.size(PlaylistSizes.ActionIcon),
            )
        }
        if (state.canManagePlaylist && state.reorderEnabled) {
            IconButton(
                onClick = {},
                modifier =
                    Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("trackDrag-${song.id}")
                        .pointerInput(song.id) {
                            detectVerticalDragGestures(
                                onDragStart = { onTrackDragStart(song) },
                                onDragCancel = { onTrackDragEnd() },
                                onDragEnd = { onTrackDragEnd() },
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    onTrackDragDelta(song, amount)
                                },
                            )
                        },
            ) {
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = stringResource(R.string.drag_to_reorder),
                    tint = BrandColors.ColorFgTertiary,
                    modifier = Modifier.size(PlaylistSizes.ActionIcon),
                )
            }
        }
        Box {
            var menuOpen by remember { mutableStateOf(false) }
            IconButton(
                onClick = { menuOpen = true },
                modifier =
                    Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("trackMenu-${song.id}"),
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.track_options),
                    tint = BrandColors.ColorFgSecondary,
                    modifier = Modifier.size(PlaylistSizes.ActionIcon),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = RoundedCornerShape(BrandShape.BorderRadiusMd),
                containerColor = BrandColors.ColorBgSecondary,
                modifier = Modifier.semantics { testTagsAsResourceId = true },
            ) {
                androidx.activity.compose.BackHandler(onBack = { menuOpen = false })
                if (song.filePath.isNotBlank()) {
                    val activeDownload = song.id in state.activeDownloadIds
                    val downloaded = song.id in state.downloadedIds
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (downloaded) R.string.menu_remove_download else R.string.menu_download,
                                ),
                            )
                        },
                        leadingIcon = {
                            if (activeDownload) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(PlaylistSizes.Progress),
                                    strokeWidth = 2.dp,
                                    color = BrandColors.ColorFgAccent,
                                )
                            } else {
                                Icon(
                                    if (downloaded) Icons.Filled.Check else Icons.Filled.Download,
                                    contentDescription = null,
                                    tint = BrandColors.ColorFgSecondary,
                                )
                            }
                        },
                        enabled = !activeDownload,
                        onClick = {
                            menuOpen = false
                            onDownload(song)
                        },
                        modifier = Modifier.testTag("trackMenuDownload-${song.id}"),
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_to_playlist)) },
                    onClick = {
                        menuOpen = false
                        onPickTrack(song)
                    },
                    modifier = Modifier.testTag("trackMenuAdd-${song.id}"),
                )
                if (state.canManagePlaylist) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.edit_track)) },
                        onClick = {
                            menuOpen = false
                            onEditTrack(song)
                        },
                        modifier = Modifier.testTag("trackMenuEditTrack-${song.id}"),
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.send_to_telegram)) },
                    enabled = song.id !in state.sendingTelegramIds,
                    onClick = {
                        menuOpen = false
                        onSendTelegram(song)
                    },
                    modifier = Modifier.testTag("trackMenuTelegram-${song.id}"),
                )
                if (state.canManagePlaylist) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.remove_from_playlist)) },
                        onClick = {
                            menuOpen = false
                            onRemoveTrack(song)
                        },
                        modifier = Modifier.testTag("trackMenuRemove-${song.id}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackHeaderSkeleton() {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(PlaylistSizes.TrackHeaderMinHeight)
                .padding(horizontal = PlaylistSizes.ContentHorizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerBlock(Modifier.fillMaxWidth(0.2f).height(BrandTypography.FontSizeXs.value.dp))
    }
}

@Composable
private fun TrackRowSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(PlaylistSizes.TrackRowMinHeight)
                .padding(horizontal = PlaylistSizes.ContentHorizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            ShimmerBlock(Modifier.fillMaxWidth(0.65f).height(BrandTypography.FontSizeMd.value.dp))
            ShimmerBlock(Modifier.fillMaxWidth(0.4f).height(BrandTypography.FontSizeSm.value.dp))
        }
        ShimmerBlock(Modifier.size(PlaylistSizes.ActionIcon).clip(RoundedCornerShape(BrandShape.BorderRadiusSm)))
        ShimmerBlock(Modifier.size(PlaylistSizes.TrackDurationWidth, BrandTypography.FontSizeSm.value.dp))
    }
}

@Composable
private fun LazyItemScope.playlistItemModifier(): Modifier {
    val reducedMotion = LocalReducedMotion.current
    return Modifier.animateItem(
        fadeInSpec = motionSpec(reducedMotion),
        placementSpec = null,
        fadeOutSpec = motionSpec(reducedMotion),
    )
}

private fun formatTrackDuration(durationSec: Int): String {
    val safeDuration = durationSec.coerceAtLeast(0)
    return "${safeDuration / SECONDS_PER_MINUTE}:${(safeDuration % SECONDS_PER_MINUTE).toString().padStart(2, '0')}"
}

private const val INITIAL_TRACK_SKELETONS = 6
private const val APPEND_TRACK_SKELETONS = 3
private const val SECONDS_PER_MINUTE = 60
