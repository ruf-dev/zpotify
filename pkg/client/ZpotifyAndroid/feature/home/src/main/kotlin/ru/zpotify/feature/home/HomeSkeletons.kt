package ru.zpotify.feature.home

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography

@Composable
internal fun AlbumSkeletonRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = BrandSpacing.Space4),
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
    ) {
        repeat(ALBUM_SKELETON_COUNT) {
            Box(Modifier.weight(1f).aspectRatio(SQUARE_ASPECT_RATIO)) {
                HomeShimmer(Modifier.fillMaxSize(), RoundedCornerShape(BrandShape.BorderRadiusMd))
            }
        }
    }
}

@Composable
internal fun SongSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HomeSizes.SongRowMinHeight)
                .padding(horizontal = BrandSpacing.Space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeShimmer(Modifier.size(HomeSizes.SongCover), RoundedCornerShape(BrandShape.BorderRadiusSm))
        Column(Modifier.weight(1f).padding(horizontal = BrandSpacing.SpaceMd)) {
            HomeShimmer(
                Modifier
                    .fillMaxWidth(HomeSizes.SKELETON_TITLE_WIDTH_FRACTION)
                    .height(BrandTypography.FontSizeBase.value.dp),
            )
            Spacer(Modifier.height(BrandSpacing.Space1))
            HomeShimmer(
                Modifier
                    .fillMaxWidth(HomeSizes.SKELETON_SECONDARY_WIDTH_FRACTION)
                    .height(BrandTypography.FontSizeXs.value.dp),
            )
        }
        HomeShimmer(Modifier.width(BrandSpacing.Space6).height(BrandTypography.FontSizeXs.value.dp))
    }
}

@Composable
internal fun PlaylistSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = BrandSpacing.Space4)
                .aspectRatio(PLAYLIST_ASPECT_RATIO),
    ) {
        HomeShimmer(Modifier.fillMaxHeight().aspectRatio(SQUARE_ASPECT_RATIO))
        Column(
            Modifier
                .weight(1f)
                .padding(
                    horizontal = BrandSpacing.SpaceMd,
                    vertical = HomeSizes.PlaylistContentVertical,
                ),
        ) {
            HomeShimmer(
                Modifier
                    .fillMaxWidth(HomeSizes.SKELETON_TITLE_WIDTH_FRACTION)
                    .height(BrandTypography.FontSizeBase.value.dp),
            )
            Spacer(Modifier.height(BrandSpacing.Space2))
            HomeShimmer(
                Modifier
                    .fillMaxWidth(HomeSizes.SKELETON_SECONDARY_WIDTH_FRACTION)
                    .height(BrandTypography.FontSizeXs.value.dp),
            )
            Spacer(Modifier.height(BrandSpacing.Space3))
            repeat(PLAYLIST_SKELETON_LINES) {
                HomeShimmer(
                    Modifier
                        .fillMaxWidth(HomeSizes.SKELETON_TRACK_WIDTH_FRACTION)
                        .height(BrandTypography.FontSizeXs.value.dp),
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
            }
        }
    }
}

@Composable
internal fun HomeShimmer(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(BrandShape.BorderRadiusSm),
) {
    ru.zpotify.designsystem.ShimmerBlock(modifier, shape)
}

private const val ALBUM_SKELETON_COUNT = 2
private const val PLAYLIST_SKELETON_LINES = 3
private const val SQUARE_ASPECT_RATIO = 1f
private const val PLAYLIST_ASPECT_RATIO = 2f
