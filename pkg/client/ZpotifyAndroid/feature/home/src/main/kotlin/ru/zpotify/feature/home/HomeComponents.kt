package ru.zpotify.feature.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTrackPreview
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.sharedPlaylistCover
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography

@Composable
internal fun SectionTitle(
    id: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(id),
        modifier =
            modifier.padding(
                start = BrandSpacing.Space4,
                end = BrandSpacing.Space4,
                top = BrandSpacing.Space4,
                bottom = BrandSpacing.Space2,
            ),
        color = BrandColors.ColorFgTertiary,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = HomeTypography.SectionLetterSpacing,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AlbumCard(
    item: FavoritePlaylist,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                .background(BrandColors.ColorBgCard)
                .border(
                    width = HomeSizes.Hairline,
                    color = BrandColors.ColorBorder,
                    shape = RoundedCornerShape(BrandShape.BorderRadiusMd),
                ).clickable(onClick = onClick)
                .onGloballyPositioned { coords ->
                    if (coords.size.width > 0) {
                        ru.zpotify.designsystem.CoverFlightRegistry.cardRects[item.uuid] = coords.boundsInWindow()
                    }
                }.testTag("album-${item.uuid}"),
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl,
            seed = uuidToSeed(item.uuid),
            name = item.name,
            collectionUuid = item.uuid,
            modifier =
                Modifier.fillMaxSize().sharedPlaylistCover(
                    item.uuid,
                    sharedTransitionScope,
                    animatedVisibilityScope,
                ),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .heightIn(max = HomeSizes.AlbumFooterMaxHeight)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, BrandColors.ColorShadowDeep),
                        ),
                    ).padding(
                        start = BrandSpacing.SpaceSm,
                        end = BrandSpacing.SpaceSm,
                        top = HomeSizes.AlbumFooterTop,
                        bottom = HomeSizes.AlbumFooterBottom,
                    ),
        ) {
            Text(
                text = item.name,
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(HomeSizes.TextTightGap))
            Text(
                text = item.artists.joinToString { it.name },
                color = BrandColors.ColorFgTertiary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PlaylistCardWide(
    item: FavoritePlaylist,
    artworkUrl: String?,
    avatarUrl: String?,
    onRetryPreview: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val cardInteraction = remember { MutableInteractionSource() }
    Row(
        modifier =
            modifier
                .pressScale(cardInteraction, HomeMotion.ROW_PRESSED_SCALE)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = onOpen,
                ).fillMaxWidth()
                .aspectRatio(2f)
                .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                .background(BrandColors.ColorBgCard)
                .border(
                    width = HomeSizes.Hairline,
                    color = BrandColors.ColorBorder,
                    shape = RoundedCornerShape(BrandShape.BorderRadiusMd),
                ).testTag("playlist-${item.uuid}"),
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl,
            seed = uuidToSeed(item.uuid),
            name = item.name,
            collectionUuid = item.uuid,
            modifier =
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .sharedPlaylistCover(item.uuid, sharedTransitionScope, animatedVisibilityScope),
            avatarUrl = avatarUrl,
            avatarLabel = item.name,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        horizontal = BrandSpacing.SpaceMd,
                        vertical = HomeSizes.PlaylistContentVertical,
                    ),
        ) {
            Text(
                text = item.name,
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = BrandTypography.FontSizeBase),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(HomeSizes.TextTightGap))
            val count = item.songCount?.toString() ?: stringResource(R.string.unknown_count)
            val subtitle =
                stringResource(R.string.tracks, count) +
                    item.description.orEmpty().let { description ->
                        if (description.isBlank()) "" else " · $description"
                    }
            Text(
                text = subtitle.uppercase(),
                color = BrandColors.ColorFgTertiary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = HomeTypography.SectionLetterSpacing,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(BrandSpacing.Space1))
            when {
                item.previewError -> {
                    PreviewError(item, onRetryPreview)
                }

                item.previews.isNotEmpty() -> {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val artistWidth =
                            if (maxWidth < HomeSizes.CompactPreviewContentWidth) {
                                HomeSizes.CompactPreviewArtistMaxWidth
                            } else {
                                HomeSizes.PreviewArtistMaxWidth
                            }
                        PlaylistPreviews(item.previews, artistWidth)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistPreviews(
    previews: List<FavoriteTrackPreview>,
    artistWidth: Dp,
) {
    Column(modifier = Modifier.fillMaxWidth().clipToBounds()) {
        previews.forEachIndexed { index, track ->
            Row(
                modifier =
                    Modifier.fillMaxWidth().padding(
                        horizontal = HomeSizes.TextTightGap,
                        vertical = HomeSizes.TextTightGap,
                    ),
                horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = (index + 1).toString(),
                    modifier = Modifier.width(HomeSizes.PreviewNumberWidth),
                    color = BrandColors.ColorFgDisabled,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
                Text(
                    text = track.title,
                    modifier = Modifier.weight(1f),
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    modifier = Modifier.widthIn(max = artistWidth),
                    color = BrandColors.ColorFgTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PreviewError(
    item: FavoritePlaylist,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.preview_error),
            modifier = Modifier.weight(1f),
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(
            onClick = onRetry,
            modifier = Modifier.size(HomeSizes.TouchTarget).testTag("retryPreview-${item.uuid}"),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.retry_preview, item.name),
                tint = BrandColors.ColorFgAccent,
                modifier = Modifier.size(HomeSizes.ActionIcon),
            )
        }
    }
}

@Composable
internal fun SongRow(
    song: FavoriteSong,
    artworkUrl: String?,
    showDivider: Boolean,
    onUnlike: (FavoriteSong) -> Unit,
    onSong: (FavoriteSong) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowInteraction = remember { MutableInteractionSource() }
    Row(
        modifier =
            modifier
                .pressScale(rowInteraction, HomeMotion.ROW_PRESSED_SCALE)
                .fillMaxWidth()
                .clickable(
                    interactionSource = rowInteraction,
                    indication = null,
                    onClick = { onSong(song) },
                ).drawBehind {
                    if (showDivider) {
                        drawLine(
                            color = BrandColors.ColorBorder,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = HomeSizes.Hairline.toPx(),
                        )
                    }
                }.padding(
                    start = BrandSpacing.Space4,
                    end = BrandSpacing.Space1,
                    top = BrandSpacing.Space2,
                    bottom = BrandSpacing.Space2,
                ).heightIn(min = HomeSizes.SongRowMinHeight)
                .testTag("song-${song.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl,
            seed = songCoverSeed(song),
            name = song.title,
            modifier = Modifier.size(HomeSizes.SongCover).clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = BrandSpacing.SpaceMd),
        ) {
            Text(
                text = song.title,
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = BrandTypography.FontSizeBase),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(HomeSizes.TextTightGap))
            Text(
                text = song.artists.joinToString { it.name },
                color = BrandColors.ColorFgTertiary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatDuration(song.durationSec),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
        val unlikeInteraction = remember { MutableInteractionSource() }
        IconButton(
            onClick = { onUnlike(song) },
            interactionSource = unlikeInteraction,
            modifier =
                Modifier
                    .pressScale(unlikeInteraction, HomeMotion.CONTROL_PRESSED_SCALE)
                    .size(HomeSizes.TouchTarget)
                    .testTag("unlikeSong-${song.id}"),
        ) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = stringResource(R.string.unlike_song, song.title),
                tint = BrandColors.ColorFgAccent,
                modifier = Modifier.size(HomeSizes.ActionIcon),
            )
        }
    }
}

@Composable
internal fun EmptySection(
    id: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth().height(HomeSizes.EmptySectionHeight),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(id),
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = BrandSpacing.Space4),
        )
    }
}

@Composable
internal fun SectionError(
    sectionName: String,
    retryTag: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HomeSizes.EmptySectionHeight)
                .padding(horizontal = BrandSpacing.Space4)
                .testTag(retryTag + "Section"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = BrandColors.ColorError,
            modifier = Modifier.size(HomeSizes.ActionIcon),
        )
        Text(
            text = stringResource(R.string.load_error, sectionName.lowercase()),
            modifier =
                Modifier
                    .weight(1f)
                    .padding(horizontal = BrandSpacing.Space2)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        val interaction = remember { MutableInteractionSource() }
        TextButton(
            onClick = onRetry,
            interactionSource = interaction,
            contentPadding = PaddingValues(horizontal = BrandSpacing.Space2),
            modifier =
                Modifier
                    .pressScale(interaction, HomeMotion.CONTROL_PRESSED_SCALE)
                    .heightIn(min = HomeSizes.TouchTarget)
                    .testTag(retryTag),
        ) {
            Text(stringResource(R.string.retry))
        }
    }
}

private fun formatDuration(durationSec: Int): String {
    val safeDuration = durationSec.coerceAtLeast(0)
    return "${safeDuration / SECONDS_PER_MINUTE}:" +
        (safeDuration % SECONDS_PER_MINUTE).toString().padStart(DURATION_SECOND_DIGITS, '0')
}

private const val SECONDS_PER_MINUTE = 60
private const val DURATION_SECOND_DIGITS = 2
