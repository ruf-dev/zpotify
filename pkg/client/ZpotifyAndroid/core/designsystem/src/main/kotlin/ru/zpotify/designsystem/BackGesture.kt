@file:Suppress("MagicNumber")

package ru.zpotify.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

val LocalBackGestureProgress: ProvidableCompositionLocal<State<Float>> =
    staticCompositionLocalOf { mutableFloatStateOf(0f) }

val LocalSearchButtonBounds: ProvidableCompositionLocal<MutableState<Rect>> =
    staticCompositionLocalOf { mutableStateOf(Rect.Zero) }

val LocalSharedCoverEnabled: ProvidableCompositionLocal<State<Boolean>> =
    staticCompositionLocalOf { mutableStateOf(true) }

object CoverFlightRegistry {
    val heroRestRect = mutableStateOf(Rect.Zero)
    val cardRects = mutableStateMapOf<String, Rect>()
}

class InteractiveBackController(
    private val scope: CoroutineScope,
) {
    private val mutableProgress = mutableFloatStateOf(0f)
    val progress: State<Float> = mutableProgress
    val searchBounds = mutableStateOf(Rect.Zero)
    val sharedCoverEnabled = mutableStateOf(true)
    var isDragging by mutableStateOf(false)
        private set
    var isPreviewActive by mutableStateOf(false)
        private set

    private var rawOffsetPx = 0f
    private var activeJob: Job? = null

    fun begin() {
        activeJob?.cancel()
        rawOffsetPx = 0f
        sharedCoverEnabled.value = true
        isPreviewActive = true
        isDragging = true
        mutableProgress.floatValue = 0f
    }

    fun updateBy(
        dragDxPx: Float,
        widthPx: Int,
    ) {
        if (!isDragging) return
        rawOffsetPx = (rawOffsetPx + dragDxPx).coerceIn(0f, widthPx.toFloat())
        mutableProgress.floatValue = computeProgress(rawOffsetPx, widthPx)
    }

    fun finish(
        velocityPxPerSec: Float,
        onCommitPop: () -> Unit,
    ) {
        if (!isDragging) return
        isDragging = false
        val current = mutableProgress.floatValue
        val commit =
            current >= COMMIT_THRESHOLD ||
                (current >= 0.1f && velocityPxPerSec >= FLING_VELOCITY_PX)
        if (commit) {
            sharedCoverEnabled.value = false
            animateProgress(1f, 180) {
                onCommitPop()
            }
        } else {
            animateProgress(0f, 180) {
                isPreviewActive = false
            }
        }
    }

    fun cancel() {
        if (!isDragging && mutableProgress.floatValue <= 0f) return
        isDragging = false
        animateProgress(0f, 180) {
            isPreviewActive = false
        }
    }

    fun closeAnimatedVisual(onComplete: () -> Unit) {
        activeJob?.cancel()
        val start = mutableProgress.floatValue
        isDragging = false
        isPreviewActive = true
        sharedCoverEnabled.value = false
        activeJob =
            scope.launch {
                Animatable(start).animateTo(1f, tween(260)) {
                    mutableProgress.floatValue = value
                }
                onComplete()
            }
    }

    fun onDestinationChanged() {
        if (!isDragging) {
            activeJob?.cancel()
            mutableProgress.floatValue = 0f
            isPreviewActive = false
            sharedCoverEnabled.value = true
        }
    }

    private fun animateProgress(
        target: Float,
        durationMs: Int,
        onDone: () -> Unit,
    ) {
        activeJob?.cancel()
        val start = mutableProgress.floatValue
        activeJob =
            scope.launch {
                Animatable(start).animateTo(target, tween(durationMs)) {
                    mutableProgress.floatValue = value
                }
                mutableProgress.floatValue = target
                onDone()
            }
    }

    companion object {
        const val COMMIT_THRESHOLD = 0.28f
        const val FLING_VELOCITY_PX = 1200f
        const val DRAG_FULL_PROGRESS_FRACTION = 0.72f

        fun computeProgress(
            rawOffsetPx: Float,
            widthPx: Int,
        ): Float {
            if (widthPx <= 0) return 0f
            return (rawOffsetPx / (widthPx * DRAG_FULL_PROGRESS_FRACTION)).coerceIn(0f, 1f)
        }
    }
}

@Composable
fun rememberInteractiveBackController(scope: CoroutineScope): InteractiveBackController =
    remember(scope) { InteractiveBackController(scope) }

fun Modifier.scrubbableSwipeBack(
    controller: InteractiveBackController,
    enabled: Boolean,
    onCommitPop: () -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(enabled) {
        var lastTime = 0L
        var velocity = 0f
        detectHorizontalDragGestures(
            onDragStart = {
                lastTime = 0L
                velocity = 0f
                controller.begin()
            },
            onDragCancel = {
                controller.cancel()
            },
            onDragEnd = {
                controller.finish(velocity, onCommitPop)
            },
            onHorizontalDrag = { change, dragAmount ->
                if (dragAmount > 0f || controller.progress.value > 0f) {
                    change.consume()
                    val now = change.uptimeMillis
                    val dt = now - lastTime
                    if (lastTime > 0L && dt >= 16L) {
                        val sampleV = (dragAmount * 1000f / dt).coerceIn(-2000f, 3000f)
                        velocity = velocity * 0.5f + sampleV * 0.5f
                        lastTime = now
                    } else if (lastTime == 0L) {
                        lastTime = now
                    }
                    controller.updateBy(dragAmount, size.width)
                }
            },
        )
    }
}

@Composable
fun Modifier.genieCloseEffect(controller: InteractiveBackController): Modifier =
    genieFold(
        progressProvider = { controller.progress.value },
        targetBoundsProvider = { controller.searchBounds.value },
    )

@Composable
fun Modifier.genieFold(
    progressProvider: () -> Float,
    targetBoundsProvider: () -> Rect,
): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { coords ->
            origin = coords.positionInWindow()
        }.graphicsLayer {
            val t = progressProvider().coerceIn(0f, 1f)
            if (t <= 0.0005f) {
                scaleX = 1f
                scaleY = 1f
                translationX = 0f
                translationY = 0f
                alpha = 1f
            } else {
                val ease = t * t * (3f - 2f * t)
                val w = size.width
                val h = size.height
                val bounds = targetBoundsProvider()
                val targetX = if (bounds.width > 0f) bounds.center.x - origin.x else w * 0.82f
                val targetY = if (bounds.height > 0f) bounds.center.y - origin.y else h * 0.92f
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = 1f - 0.80f * ease
                scaleY = 1f - 0.84f * ease
                translationX = (targetX - w * 0.5f) * ease
                translationY = (targetY - h) * ease
                alpha = if (t > 0.8f) (1f - t) * 5f else 1f
            }
        }.drawWithContent {
            val t = progressProvider().coerceIn(0f, 1f)
            if (t <= 0.001f) {
                drawContent()
            } else {
                val path = buildGeniePath(size.width, size.height, t)
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    val save = native.save()
                    native.clipPath(path.asAndroidPath())
                    this@drawWithContent.drawContent()
                    native.restoreToCount(save)
                }
            }
        }
}

private fun buildGeniePath(
    w: Float,
    h: Float,
    t: Float,
): androidx.compose.ui.graphics.Path {
    val ease = t * t * (3f - 2f * t)
    val pinch = t
    val topHalf = w * (0.5f - 0.36f * pinch)
    val bottomHalf = w * (0.5f - 0.465f * pinch)
    val leftTopX = w * 0.5f - topHalf
    val rightTopX = w * 0.5f + topHalf
    val leftBottomX = w * 0.5f - bottomHalf
    val rightBottomX = w * 0.5f + bottomHalf
    val path =
        androidx.compose.ui.graphics
            .Path()
    path.moveTo(leftTopX, 0f)
    path.lineTo(rightTopX, 0f)
    path.cubicTo(
        w * 0.5f + topHalf * 1.02f,
        h * 0.36f,
        w * 0.5f + bottomHalf * 2.4f,
        h * 0.76f,
        rightBottomX,
        h,
    )
    path.lineTo(leftBottomX, h)
    path.cubicTo(
        w * 0.5f - bottomHalf * 2.4f,
        h * 0.76f,
        w * 0.5f - topHalf * 1.02f,
        h * 0.36f,
        leftTopX,
        0f,
    )
    path.close()
    return path
}
