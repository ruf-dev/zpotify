package ru.zpotify.feature.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.zpotify.designsystem.tokens.BrandMotion

internal object HomeSizes {
    const val CONTENT_CARD_WIDTH_FRACTION = 0.85f
    const val SKELETON_TITLE_WIDTH_FRACTION = 0.7f
    const val SKELETON_SECONDARY_WIDTH_FRACTION = 0.45f
    const val SKELETON_TRACK_WIDTH_FRACTION = 0.85f
    val Zero = 0.dp
    val Hairline = 1.dp
    val TextTightGap = 2.dp
    val EntranceOffset = 10.dp
    val SegmentVerticalPadding = 6.dp
    val EmptySectionHeight = 64.dp
    val SongCover = 40.dp
    val SongRowMinHeight = 56.dp
    val AlbumFooterMaxHeight = 64.dp
    val AlbumFooterTop = 6.dp
    val AlbumFooterBottom = 8.dp
    val PlaylistContentVertical = 10.dp
    val PreviewNumberWidth = 14.dp
    val PreviewArtistMaxWidth = 64.dp
    val CompactPreviewContentWidth = 120.dp
    val CompactPreviewArtistMaxWidth = 40.dp
    val BottomBarHeight = 54.dp
    val BottomBrand = 32.dp
    val Avatar = 40.dp
    val MenuWidth = 130.dp
    val MenuRadius = 12.dp
    val MenuOffset = 6.dp
    val ActionIcon = 20.dp
    val Progress = 16.dp
    val TouchTarget = 48.dp
}

internal object HomeMotion {
    const val ENTRANCE_MILLIS = 500
    const val ENTRANCE_DELAY_MILLIS = 100
    const val PRESS_MILLIS = 100
    const val SHIMMER_MILLIS = 1_400
    const val SHIMMER_WIDTH_MULTIPLIER = 2f
    const val SHIMMER_TRAVEL_MULTIPLIER = 2f
    val ItemMillis = BrandMotion.EaseSlowMillis
    const val ROW_PRESSED_SCALE = 0.98f
    const val CONTROL_PRESSED_SCALE = 0.96f
    val ShimmerEasing = LinearEasing
}

internal object HomeTypography {
    val SegmentLetterSpacing = 0.13.sp
    val SectionLetterSpacing = 0.7.sp
    val LabelLetterSpacing = 0.55.sp
}

internal object HomeColors {
    val Navigation = Color.Black.copy(alpha = 0.92f)
    val AvatarLabelScrim = Color.Black.copy(alpha = 0.75f)
}
