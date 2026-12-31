package ru.zpotify.feature.playlist

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object PlaylistSizes {
    const val COVER_EXPANDED_FRACTION = 0.32f
    const val BOTTOM_PADDING_FRACTION = 0.5f
    const val FLASH_MAX_ALPHA = 0.35f
    const val FLASH_BORDER_THRESHOLD = 0.5f
    const val PENDING_ALPHA = 0.5f
    const val SKELETON_TYPE_WIDTH = 0.2f
    const val SKELETON_TITLE_WIDTH = 0.65f
    const val SKELETON_OWNER_WIDTH = 0.4f
    const val SKELETON_META_WIDTH = 0.5f
    const val SKELETON_TAGS_WIDTH = 0.55f
    val Hairline = 1.dp
    val ContentHorizontal = 14.dp
    val HeroHorizontal = 18.dp
    val HeroTop = 28.dp
    val HeroBottom = 8.dp
    val HeroGap = 10.dp
    val BackVisual = 28.dp
    val CoverCollapsed = 86.dp
    val CoverRadius = 14.dp
    val TagHorizontal = 9.dp
    val TagVertical = 3.dp
    val ActionIcon = 20.dp
    val SmallIcon = 16.dp
    val Progress = 18.dp
    val TouchTarget = 48.dp
    val TrackRowMinHeight = 57.dp
    val TrackHeaderMinHeight = 24.dp
    val TrackDurationWidth = 52.dp
    val RowTrailingIconsWidth = 108.dp
    val LoadMoreHeight = 51.dp
    val LoadMoreBorder = 3.dp
    val EmptyHeight = 96.dp
    val ErrorMinHeight = 220.dp
    val AmbientHeight = 420.dp
    val FlashBorder = 2.dp

    @Suppress("MayBeConst")
    val DescriptionLineHeight = 1.65
}

internal object PlaylistMotion {
    const val HEART_POP_TOTAL_MS = 350
    const val HEART_POP_FIRST_MS = 140
    const val HEART_POP_SECOND_MS = 105
    const val HEART_POP_THIRD_MS = 105
    const val DEEP_LINK_FLASH_MS = 1_600
    const val COVER_TRANSITION_MS = 300
    const val DESCRIPTION_TRANSITION_MS = 200
}

internal object PlaylistTypography {
    val TypeLetterSpacing = 1.sp
    val LabelLetterSpacing = 0.7.sp
    val DescriptionLineHeight = 19.8.sp
}

internal const val TRACK_LIST_START_INDEX = 3
