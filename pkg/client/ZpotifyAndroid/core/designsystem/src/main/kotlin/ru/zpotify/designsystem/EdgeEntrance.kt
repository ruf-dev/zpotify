package ru.zpotify.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

enum class EntranceEdge {
    Top,
    Bottom,
    Left,
    Right,
}

@Composable
fun EdgeEntrance(
    edge: EntranceEdge,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    fade: Boolean = true,
    content: @Composable () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec =
            tween(
                durationMillis = motionDuration(reducedMotion, ZpotifyMotion.SLOW),
                delayMillis = if (reducedMotion) 0 else delayMillis,
                easing = ZpotifyMotion.EmphasizedEasing,
            ),
        label = "edgeEntrance",
    )
    val distance =
        with(density) {
            when (edge) {
                EntranceEdge.Top,
                EntranceEdge.Bottom,
                -> configuration.screenHeightDp.dp.toPx()

                EntranceEdge.Left,
                EntranceEdge.Right,
                -> configuration.screenWidthDp.dp.toPx()
            }
        }
    Box(
        modifier =
            modifier.graphicsLayer {
                alpha = if (fade) progress else 1f
                val remaining = distance * (1f - progress)
                when (edge) {
                    EntranceEdge.Top -> translationY = -remaining
                    EntranceEdge.Bottom -> translationY = remaining
                    EntranceEdge.Left -> translationX = -remaining
                    EntranceEdge.Right -> translationX = remaining
                }
            },
    ) {
        content()
    }
}
