// Reworked from ONextBox ee2d691, ui/PageSwipeGestures.kt
package com.mi.oruviax.ui

import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable

// Feed in-page swipes to the same handler as the system back gesture, including nested pages.
private class PageSwipeInput : NavigationEventInput() {
    private var active = false

    fun begin(event: NavigationEvent) {
        dispatchOnBackStarted(event)
        active = true
    }

    fun move(event: NavigationEvent) = dispatchOnBackProgressed(event)

    fun end(commit: Boolean) {
        if (!active) return
        active = false
        if (commit) dispatchOnBackCompleted() else dispatchOnBackCancelled()
    }
}

@Composable
internal fun Modifier.swipeBack(enabled: Boolean): Modifier {
    if (!enabled) return this
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return this
    val input = remember(dispatcher) { PageSwipeInput() }
    DisposableEffect(input) {
        dispatcher.addInput(input)
        onDispose {
            input.end(false)
            dispatcher.removeInput(input)
        }
    }
    return pointerInput(input) {
        val threshold = 72.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var distance = 0f
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                if (overSlop > 0f) {
                    distance = overSlop
                    change.consume()
                }
            } ?: return@awaitEachGesture
            fun event(x: Float, y: Float, progress: Float) = NavigationEvent(
                swipeEdge = NavigationEvent.EDGE_LEFT, touchX = x, touchY = y, progress = progress,
            )
            val width = size.width.coerceAtLeast(1)
            input.begin(event(drag.position.x, drag.position.y, 0f))
            try {
                // The slop-crossing sample may be the only MOVE before UP.
                input.move(event(drag.position.x, drag.position.y, (distance / width).coerceIn(0f, 1f)))
                while (true) {
                    // After claiming horizontal slop the outer swipe owns this
                    // pointer, even when the outgoing page blocks new touches.
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (change.id != drag.id || change.isConsumed) break
                    if (!change.pressed) {
                        input.end(distance >= threshold)
                        change.consume()
                        break
                    }
                    distance = (distance + change.positionChange().x).coerceAtLeast(0f)
                    input.move(event(change.position.x, change.position.y, (distance / width).coerceIn(0f, 1f)))
                    change.consume()
                }
            } finally {
                input.end(false)
            }
        }
    }
}
