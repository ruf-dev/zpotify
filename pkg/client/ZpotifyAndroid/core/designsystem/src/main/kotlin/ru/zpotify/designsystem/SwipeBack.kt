package ru.zpotify.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch

@Composable
fun Modifier.swipeBack(
    enabled: Boolean = true,
    onBack: () -> Unit,
): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val currentOnBack = rememberUpdatedState(onBack)
    var lastDragTime by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) offset.snapTo(0f)
    }
    if (!enabled) return this
    return this
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = {
                    scope.launch { offset.stop() }
                    lastDragTime = 0f
                    velocity = 0f
                },
                onDragCancel = {
                    scope.launch { offset.animateTo(0f, motionSpec(reducedMotion)) }
                },
                onDragEnd = {
                    val passed = offset.value >= size.width * SWIPE_BACK_THRESHOLD || velocity > SWIPE_BACK_VELOCITY_PX
                    if (passed) {
                        scope.launch {
                            offset.animateTo(size.width.toFloat(), tween(SWIPE_EXIT_MS))
                            currentOnBack.value()
                        }
                    } else {
                        scope.launch { offset.animateTo(0f, motionSpec(reducedMotion)) }
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (dragAmount > 0f || offset.value > 0f) {
                        change.consume()
                        val now = change.uptimeMillis.toFloat()
                        val dt = now - lastDragTime
                        if (lastDragTime > 0f && dt > 0f) {
                            velocity = dragAmount * 1000f / dt
                        }
                        lastDragTime = now
                        scope.launch {
                            offset.snapTo((offset.value + dragAmount).coerceIn(0f, size.width.toFloat()))
                        }
                    }
                },
            )
        }.graphicsLayer { translationX = offset.value }
}

private const val SWIPE_BACK_THRESHOLD = 0.28f
private const val SWIPE_BACK_VELOCITY_PX = 900f
private const val SWIPE_EXIT_MS = 180
