@file:Suppress("MagicNumber")

package ru.zpotify.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

val LocalBackGestureProgress: ProvidableCompositionLocal<State<Float>> =
    staticCompositionLocalOf { mutableFloatStateOf(0f) }

val LocalInteractiveBackController = staticCompositionLocalOf<InteractiveBackController?> { null }

val LocalOpenCoverProgress: ProvidableCompositionLocal<State<Float>> =
    staticCompositionLocalOf { mutableFloatStateOf(1f) }

val LocalSearchButtonBounds: ProvidableCompositionLocal<MutableState<Rect>> =
    staticCompositionLocalOf { mutableStateOf(Rect.Zero) }

val LocalSharedCoverEnabled: ProvidableCompositionLocal<State<Boolean>> =
    staticCompositionLocalOf { mutableStateOf(true) }

val LocalIsBackPreview: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

val LocalCoverCardFlightEnabled: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { true }

object CollectionEntryRegistry {
    val entered = mutableSetOf<String>()
}

object CoverFlightRegistry {
    val heroRestRect = mutableStateOf(Rect.Zero)
    val cardRects = mutableStateMapOf<String, Rect>()
    val cardArtUrls = mutableStateMapOf<String, String?>()
    val artistAvatarUrls = mutableStateMapOf<String, String>()
}

class InteractiveBackController(
    private val scope: CoroutineScope,
) {
    private val mutableProgress = mutableFloatStateOf(0f)
    val progress: State<Float> = mutableProgress
    private val mutableOpenProgress = mutableFloatStateOf(1f)
    val openProgress: State<Float> = mutableOpenProgress
    private var openJob: Job? = null
    val searchBounds = mutableStateOf(Rect.Zero)
    val sharedCoverEnabled = mutableStateOf(true)
    var canSwipeDownProvider: (() -> Boolean)? = null
    var isDragging by mutableStateOf(false)
        private set
    var isPreviewActive by mutableStateOf(false)
        private set

    private var rawOffsetPx = 0f
    private var activeJob: Job? = null
    private var closingToEnd = false
    private var restoreCoverJob: Job? = null

    fun startOpen() {
        openJob?.cancel()
        mutableOpenProgress.floatValue = 0f
        openJob =
            scope.launch {
                val startNs = System.nanoTime()
                while (true) {
                    kotlinx.coroutines.delay(16)
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
                    val raw = (elapsedMs / OPEN_COVER_DURATION_MS).coerceIn(0f, 1f)
                    mutableOpenProgress.floatValue = FastOutSlowInEasing.transform(raw)
                    if (raw >= 1f) break
                }
                mutableOpenProgress.floatValue = 1f
            }
    }

    fun begin() {
        openJob?.cancel()
        mutableOpenProgress.floatValue = 1f
        activeJob?.cancel()
        restoreCoverJob?.cancel()
        closingToEnd = false
        rawOffsetPx = 0f
        isPreviewActive = true
        isDragging = true
        sharedCoverEnabled.value = false
        mutableProgress.floatValue = 0f
    }

    fun updateTo(
        cumulativeDxPx: Float,
        widthPx: Int,
    ) {
        if (!isDragging || widthPx <= 0) return
        rawOffsetPx = cumulativeDxPx.coerceIn(0f, widthPx.toFloat())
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
                (current >= 0.08f && velocityPxPerSec >= FLING_VELOCITY_PX)
        if (commit) {
            animateToEnd(onCommitPop)
        } else {
            animateToStart()
        }
    }

    fun cancel() {
        if (!isDragging && mutableProgress.floatValue <= 0f) return
        isDragging = false
        animateToStart()
    }

    fun closeAnimatedVisual(onComplete: () -> Unit) {
        openJob?.cancel()
        mutableOpenProgress.floatValue = 1f
        if (closingToEnd) return
        activeJob?.cancel()
        restoreCoverJob?.cancel()
        isDragging = false
        isPreviewActive = true
        sharedCoverEnabled.value = false
        animateToEnd(onComplete)
    }

    fun onDestinationChanged() {
        activeJob?.cancel()
        isDragging = false
        closingToEnd = false
        isPreviewActive = false
        restoreCoverJob?.cancel()
        mutableProgress.floatValue = 0f
        restoreCoverJob =
            scope.launch {
                delay(SHARED_COVER_RESTORE_DELAY_MS)
                if (!isDragging && mutableProgress.floatValue <= 0f) {
                    sharedCoverEnabled.value = true
                }
            }
    }

    private fun animateToStart() {
        activeJob?.cancel()
        closingToEnd = false
        val start = mutableProgress.floatValue
        activeJob =
            scope.launch {
                Animatable(start).animateTo(0f, RELEASE_SPRING) {
                    mutableProgress.floatValue = value.coerceIn(0f, 1f)
                }
                mutableProgress.floatValue = 0f
                isPreviewActive = false
                sharedCoverEnabled.value = true
            }
    }

    private fun animateToEnd(onComplete: () -> Unit) {
        activeJob?.cancel()
        closingToEnd = true
        sharedCoverEnabled.value = false
        val start = mutableProgress.floatValue
        activeJob =
            scope.launch {
                Animatable(start).animateTo(1f, RELEASE_SPRING) {
                    mutableProgress.floatValue = value.coerceIn(0f, 1f)
                }
                mutableProgress.floatValue = 1f
                onComplete()
            }
    }

    companion object {
        const val COMMIT_THRESHOLD = 0.28f
        const val FLING_VELOCITY_PX = 1100f
        const val DRAG_FULL_PROGRESS_FRACTION = 0.72f
        const val SHARED_COVER_RESTORE_DELAY_MS = 300L
        const val OPEN_COVER_DURATION_MS = 380
        val RELEASE_SPRING =
            spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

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
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
            val tracker = BackDragTracker(touchSlop, controller, size.width, size.height)
            tracker.start(down.uptimeMillis)
            var tracking = true
            while (tracking) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed || event.changes.size > 1) {
                    if (change != null) {
                        val cancelled = event.type != PointerEventType.Release || event.changes.size > 1
                        tracker.onRelease(change.uptimeMillis, onCommitPop, cancelled)
                    }
                    if (change == null) controller.cancel()
                    tracking = false
                } else {
                    tracking =
                        tracker.onHorizontalMove(
                            dx = change.position.x - change.previousPosition.x,
                            dy = change.position.y - change.previousPosition.y,
                            now = change.uptimeMillis,
                        ) { change.consume() }
                }
            }
        }
    }
}

private class BackDragTracker(
    private val touchSlop: Float,
    private val controller: InteractiveBackController,
    private val widthPx: Int,
    private val heightPx: Int,
) {
    private var vertical = false
    private var totalDx = 0f
    private var totalDy = 0f
    private var lastTime = 0L
    private var lastMoveTime = 0L
    private var velocity = 0f
    private var started = false

    fun start(atTime: Long) {
        lastTime = atTime
        lastMoveTime = atTime
    }

    fun onRelease(
        now: Long,
        commitPop: () -> Unit,
        cancelled: Boolean,
    ) {
        if (!started) return
        if (cancelled) {
            controller.cancel()
        } else {
            val idleTooLong = now - lastMoveTime > STILL_HOLD_MS
            controller.finish(if (idleTooLong) 0f else velocity, commitPop)
        }
    }

    fun onHorizontalMove(
        dx: Float,
        dy: Float,
        now: Long,
        consume: () -> Unit,
    ): Boolean {
        totalDx += dx
        totalDy += dy
        if (!started) return tryStart(now, consume)
        val dt = (now - lastTime).coerceAtLeast(1L)
        val delta = if (vertical) dy else dx
        if (abs(delta) > 0.1f) {
            lastMoveTime = now
            val sampleV = (delta * 1000f / dt).coerceIn(-4000f, 6000f)
            velocity = velocity * 0.55f + sampleV * 0.45f
        }
        lastTime = now
        val distance = if (vertical) totalDy else totalDx
        if (vertical || controller.progress.value > 0f || distance > 0f) {
            consume()
            controller.updateTo(distance, if (vertical) heightPx else widthPx)
        }
        return true
    }

    private fun tryStart(
        now: Long,
        consume: () -> Unit,
    ): Boolean =
        when {
            totalDx > touchSlop && abs(totalDx) > abs(totalDy) * HORIZONTAL_BIAS -> {
                started = true
                controller.begin()
                controller.updateTo(totalDx, widthPx)
                lastTime = now
                lastMoveTime = now
                consume()
                true
            }

            totalDy > touchSlop && totalDy > abs(totalDx) * HORIZONTAL_BIAS &&
                controller.canSwipeDownProvider?.invoke() == true -> {
                vertical = true
                started = true
                controller.begin()
                controller.updateTo(totalDy, heightPx)
                lastTime = now
                lastMoveTime = now
                consume()
                true
            }

            abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) -> {
                false
            }

            else -> {
                true
            }
        }
}

private const val STILL_HOLD_MS = 100L
private const val HORIZONTAL_BIAS = 1.15f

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
