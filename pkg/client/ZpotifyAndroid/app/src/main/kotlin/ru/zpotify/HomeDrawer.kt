@file:Suppress("MagicNumber")

package ru.zpotify

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val VELOCITY_WINDOW_MS = 100L

internal enum class DrawerSlopDecision {
    Wait,
    Yield,
    StartDragging,
}

internal fun decideDrawerSlop(
    totalDx: Float,
    totalDy: Float,
    touchSlop: Float,
    currentOffsetPx: Float,
    isPointerUp: Boolean,
): DrawerSlopDecision =
    when {
        isPointerUp -> DrawerSlopDecision.Yield
        hypot(totalDx, totalDy) < touchSlop -> DrawerSlopDecision.Wait
        abs(totalDy) >= abs(totalDx) -> DrawerSlopDecision.Yield
        currentOffsetPx <= 0f && totalDx < 0f -> DrawerSlopDecision.Yield
        else -> DrawerSlopDecision.StartDragging
    }

class HomeDrawerController(
    private val scope: CoroutineScope,
) {
    private val mutableOffsetPx = mutableFloatStateOf(0f)
    val offsetPx: Float get() = mutableOffsetPx.floatValue

    var isDragging by mutableStateOf(false)
        private set

    var isOpen by mutableStateOf(false)
        private set

    private var widthPx: Float = 1f
    private var settleJob: Job? = null

    fun beginDrag(drawerWidthPx: Float) {
        settleJob?.cancel()
        widthPx = drawerWidthPx.coerceAtLeast(1f)
        isDragging = true
    }

    fun dragBy(amountPx: Float) {
        mutableOffsetPx.floatValue = (mutableOffsetPx.floatValue + amountPx).coerceIn(0f, widthPx)
    }

    fun release(
        velocityPxPerSec: Float = 0f,
        reducedMotion: Boolean = false,
    ) {
        val current = mutableOffsetPx.floatValue
        val open =
            when {
                velocityPxPerSec > FLING_VELOCITY_PX -> true
                velocityPxPerSec < -FLING_VELOCITY_PX -> false
                else -> current > widthPx * OPEN_THRESHOLD_FRACTION
            }
        settleTo(if (open) widthPx else 0f, open, reducedMotion)
    }

    fun open(
        drawerWidthPx: Float,
        reducedMotion: Boolean = false,
    ) {
        widthPx = drawerWidthPx.coerceAtLeast(1f)
        isDragging = false
        settleTo(widthPx, true, reducedMotion)
    }

    fun close(reducedMotion: Boolean = false) {
        isDragging = false
        settleTo(0f, false, reducedMotion)
    }

    fun resetClosed() {
        settleJob?.cancel()
        isDragging = false
        isOpen = false
        mutableOffsetPx.floatValue = 0f
    }

    private fun settleTo(
        target: Float,
        open: Boolean,
        reducedMotion: Boolean,
    ) {
        settleJob?.cancel()
        isOpen = open
        val start = mutableOffsetPx.floatValue
        if (reducedMotion || abs(target - start) < 0.5f) {
            mutableOffsetPx.floatValue = target
            return
        }
        settleJob =
            scope.launch {
                val anim = Animatable(start)
                anim.animateTo(
                    targetValue = target,
                    animationSpec =
                        spring(
                            dampingRatio = 0.92f,
                            stiffness = 420f,
                            visibilityThreshold = 0.5f,
                        ),
                ) {
                    mutableOffsetPx.floatValue = value
                }
            }
    }

    companion object {
        const val FLING_VELOCITY_PX = 650f
        const val OPEN_THRESHOLD_FRACTION = 0.42f
    }
}

@Composable
fun rememberHomeDrawerController(scope: CoroutineScope = rememberCoroutineScope()): HomeDrawerController =
    remember(scope) { HomeDrawerController(scope) }

fun Modifier.homeDrawerGestures(
    controller: HomeDrawerController,
    drawerWidthPx: Float,
    enabled: Boolean,
    reducedMotion: Boolean,
): Modifier =
    pointerInput(controller, drawerWidthPx, enabled) {
        if (enabled) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
                runDrawerSession(down.id, touchSlop, drawerWidthPx, controller, reducedMotion)
            }
        }
    }

private data class SlopAccumulator(
    var totalDx: Float = 0f,
    var totalDy: Float = 0f,
)

private suspend fun AwaitPointerEventScope.runDrawerSession(
    pointerId: PointerId,
    touchSlop: Float,
    drawerWidthPx: Float,
    controller: HomeDrawerController,
    reducedMotion: Boolean,
) {
    val samples = ArrayDeque<Pair<Long, Float>>()
    if (trackDrawerSlopPhase(pointerId, touchSlop, drawerWidthPx, controller, samples)) {
        trackDrawerActiveDrag(pointerId, controller, reducedMotion, samples)
    }
}

private suspend fun AwaitPointerEventScope.trackDrawerSlopPhase(
    pointerId: PointerId,
    touchSlop: Float,
    drawerWidthPx: Float,
    controller: HomeDrawerController,
    samples: ArrayDeque<Pair<Long, Float>>,
): Boolean {
    var tracking = true
    var startedDrag = false
    val accum = SlopAccumulator()
    while (tracking && !startedDrag) {
        val change = eventChangeFor(pointerId)
        if (change == null || (!change.pressed && !change.changedToUpIgnoreConsumed())) {
            tracking = false
        } else {
            val step = change.positionChangeIgnoreConsumed()
            accum.totalDx += step.x
            accum.totalDy += step.y
            when (
                decideDrawerSlop(
                    totalDx = accum.totalDx,
                    totalDy = accum.totalDy,
                    touchSlop = touchSlop,
                    currentOffsetPx = controller.offsetPx,
                    isPointerUp = change.changedToUpIgnoreConsumed(),
                )
            ) {
                DrawerSlopDecision.Wait -> {
                    Unit
                }

                DrawerSlopDecision.Yield -> {
                    tracking = false
                }

                DrawerSlopDecision.StartDragging -> {
                    startedDrag = true
                    controller.beginDrag(drawerWidthPx)
                    controller.dragBy(accum.totalDx)
                    samples.clear()
                    samples.addLast(System.currentTimeMillis() to controller.offsetPx)
                    change.consume()
                }
            }
        }
    }
    return startedDrag
}

private suspend fun AwaitPointerEventScope.trackDrawerActiveDrag(
    pointerId: PointerId,
    controller: HomeDrawerController,
    reducedMotion: Boolean,
    samples: ArrayDeque<Pair<Long, Float>>,
) {
    var dragging = true
    while (dragging) {
        val change = eventChangeFor(pointerId)
        if (change == null || (!change.pressed && !change.changedToUpIgnoreConsumed())) {
            controller.release(velocityPxPerSec = 0f, reducedMotion = reducedMotion)
            dragging = false
        } else {
            val step = change.positionChangeIgnoreConsumed()
            controller.dragBy(step.x)
            val now = System.currentTimeMillis()
            samples.addLast(now to controller.offsetPx)
            while (samples.size > 2 && now - (samples.firstOrNull()?.first ?: now) > VELOCITY_WINDOW_MS) {
                samples.removeFirst()
            }
            if (step.x != 0f) change.consume()
            if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                controller.release(velocityFrom(samples), reducedMotion = reducedMotion)
                dragging = false
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.eventChangeFor(pointerId: PointerId): PointerInputChange? =
    awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointerId }

private fun velocityFrom(samples: List<Pair<Long, Float>>): Float {
    if (samples.size < 2) return 0f
    val first = samples.first()
    val last = samples.last()
    val dtSec = (last.first - first.first) / 1000f
    if (dtSec <= 0.001f) return 0f
    return (last.second - first.second) / dtSec
}
