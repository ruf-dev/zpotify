package ru.zpotify.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.motionSpec

@Composable
internal fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = motionSpec(LocalReducedMotion.current, HomeMotion.PRESS_MILLIS),
        label = "homePressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
internal fun LazyItemScope.homeItemModifier(): Modifier {
    val reducedMotion = LocalReducedMotion.current
    return Modifier.animateItem(
        fadeInSpec = motionSpec(reducedMotion, HomeMotion.ItemMillis),
        placementSpec = motionSpec(reducedMotion, HomeMotion.ItemMillis),
        fadeOutSpec = motionSpec(reducedMotion, HomeMotion.ItemMillis),
    )
}
