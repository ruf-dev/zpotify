package ru.zpotify.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPlaylistCover(
    uuid: String,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
): Modifier {
    if (!LocalSharedCoverEnabled.current.value) return this
    if (sharedTransitionScope == null || animatedVisibilityScope == null) return this
    val reducedMotion = LocalReducedMotion.current
    return with(sharedTransitionScope) {
        this@sharedPlaylistCover.sharedElement(
            sharedContentState = rememberSharedContentState(key = "playlist-cover-$uuid"),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ -> motionSpec(reducedMotion, SHARED_COVER_DURATION_MS) },
        )
    }
}

private const val SHARED_COVER_DURATION_MS = 300
