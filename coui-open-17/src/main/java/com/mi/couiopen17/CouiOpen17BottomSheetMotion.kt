package com.mi.couiopen17

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** COUIBottomSheetDialog.getTranslationResponse, expanded panel, no intermediate stop. */
internal fun sheetResponse(enter: Boolean, panel: Float, parent: Float, peek: Float): Float {
    val range = parent - peek
    val t = if (range > 0f) ((panel - peek) / range).coerceIn(0f, 1f) else 1f
    return if (enter) .25f + .20f * t else .18f + .19f * t
}

/** .301 defaults to skipCollapsed. The nested child yields only at its top.
 * A direct release also checks direction, vertical velocity and midpoint. */
internal fun sheetShouldHide(offset: Float, velocity: Velocity, nested: Boolean, lastDelta: Float): Boolean {
    if (offset <= 0f) return false
    if (nested) return lastDelta > 0f
    return velocity.y >= 0f && (offset > .5f || velocity.y > 500f && velocity.y > abs(velocity.x))
}

internal class BottomSheetMotion(
    private val scope: CoroutineScope,
    private val request: () -> Unit,
) : NestedScrollConnection {
    var fraction by mutableFloatStateOf(1f)
        private set
    var dim by mutableFloatStateOf(0f)
        private set
    var centerDrag by mutableFloatStateOf(0f)
        private set
    var centered = false
    var travel = 0f
    var parent = 0f
    var peek = 0f
    var dragging = false
        private set
    private var nested = false
    private var released = false
    private var lastDelta = 0f
    private var transition: Job? = null

    fun beginPointer() {
        released = false
    }

    fun settle(show: Boolean, rebound: Boolean = false, finished: () -> Unit = {}) {
        transition?.cancel()
        dragging = false
        nested = false
        val start = fraction
        val startDrag = centerDrag
        val startDim = dim
        val target = if (show) 0f else 1f
        val response = when {
            rebound -> .4f
            centered -> .25f
            else -> sheetResponse(show, travel, parent, peek)
        }
        val fadeOut = centered && !show
        transition = scope.launch {
            if (fadeOut) launch {
                animate(startDim, 0f, animationSpec = spring(1f, springStiffness(.18f), .001f)) { v, _ ->
                    dim = v
                }
            }
            animate(0f, 1f, animationSpec = spring(1f, springStiffness(response), .001f)) { t, _ ->
                fraction = start + (target - start) * t
                centerDrag = startDrag * (1f - t)
                if (!fadeOut) dim = startDim + (1f - target - startDim) * t
            }
            finished()
        }
    }

    private fun move(delta: Float, fromChild: Boolean): Float {
        if (released || travel <= 0f || delta == 0f) return 0f
        val old = fraction
        val next = (old + delta / travel).coerceIn(0f, 1f)
        if (old == next) return 0f
        transition?.cancel()
        dragging = true
        nested = fromChild
        lastDelta = delta
        fraction = next
        centerDrag = (centerDrag + (next - old)).coerceIn(0f, 1f)
        dim = (dim - (next - old) * travel / parent.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (next - old) * travel
    }

    fun drag(delta: Float) = move(delta, fromChild = false)

    fun release(velocity: Velocity, cancel: Boolean = false) {
        if (!dragging || released) return
        // Nested scrolling may flush queued deltas and dispatch pre-fling
        // after the pointer's UP. They belong to the already settled gesture.
        released = true
        val hide = !cancel && sheetShouldHide(fraction, velocity, nested, lastDelta)
        // The caller can veto dismissal. Rebound unless show=false interrupts it.
        settle(show = true, rebound = true)
        if (hide) request()
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y < 0f && dragging) {
            Offset(0f, move(available.y, fromChild = true))
        } else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y > 0f) {
            Offset(0f, move(available.y, fromChild = true))
        } else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!nested) return Velocity.Zero
        release(available)
        return Velocity(0f, available.y)
    }
}

/** Observe after child controls. A horizontal control or a scrolling child
 * keeps its gesture. The nested connection handles any unused vertical drag. */
internal fun Modifier.bottomSheetDrag(motion: BottomSheetMotion): Modifier = pointerInput(motion) {
    awaitEachGesture {
        val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        motion.beginPointer()
        val tracker = VelocityTracker()
        tracker.addPosition(start.uptimeMillis, start.position)
        var last = start.position
        var direct = false
        var child = false
        try {
            while (true) {
                val move = awaitPointerEvent().changes.singleOrNull() ?: break
                if (move.id != start.id) break
                if (!move.previousPressed) continue // Main pass of the observed DOWN.
                if (!move.pressed) {
                    // Compose may deliver CANCEL as an already-consumed UP
                    // synthesized at the last MOVE's timestamp.
                    if (move.isConsumed && move.uptimeMillis == move.previousUptimeMillis) break
                    if (direct) move.consume()
                    motion.release(tracker.calculateVelocity())
                    break
                }
                tracker.addPosition(move.uptimeMillis, move.position)
                if (!direct && move.isConsumed) child = true
                if (child) continue
                val delta = move.position - start.position
                if (!direct && delta.getDistance() > viewConfiguration.touchSlop) {
                    if (abs(delta.x) >= abs(delta.y)) {
                        child = true
                        continue
                    }
                    direct = true
                }
                if (direct) {
                    motion.drag(move.position.y - last.y)
                    move.consume()
                }
                last = move.position
            }
        } finally {
            motion.release(Velocity.Zero, cancel = true)
        }
    }
}
