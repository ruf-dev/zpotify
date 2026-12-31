package ru.zpotify.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.zpotify.designsystem.tokens.BrandShape

@Composable
fun Entrance(
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    content: @Composable BoxScope.() -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        entered = true
    }
    val delay = if (reducedMotion) 0 else delayMillis
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec =
            tween(
                durationMillis = motionDuration(reducedMotion, ZpotifyMotion.SLOW),
                delayMillis = delay,
            ),
        label = "entranceAlpha",
    )
    val translation by animateFloatAsState(
        targetValue = if (entered) 0f else 20f,
        animationSpec =
            tween(
                durationMillis = motionDuration(reducedMotion, ZpotifyMotion.SLOW),
                delayMillis = delay,
                easing = ZpotifyMotion.EmphasizedEasing,
            ),
        label = "entranceTranslation",
    )
    Box(
        modifier =
            modifier.graphicsLayer {
                this.alpha = alpha
                translationY = translation
            },
        content = content,
    )
}

@Composable
fun LoadingSkeleton(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = BrandShape.BorderRadiusMd,
) {
    val reducedMotion = LocalReducedMotion.current
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) visible = false
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 0.65f else 0.35f,
        animationSpec = motionSpec(reducedMotion, ZpotifyMotion.SLOW),
        label = "skeletonAlpha",
    )
    Box(
        modifier =
            modifier.background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha),
                shape = RoundedCornerShape(cornerRadius),
            ),
    )
}
