package com.mi.oruviax.ui.navigation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Attach below the real verticalScroll, so the list and pinned header both
// receive pre/post scroll and fling callbacks during a return.
private object ReturnScrollChild : NestedScrollConnection

@Composable
internal fun Modifier.featureReturnScroll(): Modifier {
    val owner = LocalFeatureOwner.current ?: return this
    val dispatcher = remember(owner) { NestedScrollDispatcher() }
    DisposableEffect(owner, dispatcher) {
        owner.scroll = dispatcher
        onDispose { if (owner.scroll === dispatcher) owner.scroll = null }
    }
    return nestedScroll(ReturnScrollChild, dispatcher)
}

private fun NestedScrollDispatcher.dragBy(y: Float) {
    val delta = Offset(0f, y)
    val source = NestedScrollSource.UserInput
    val remaining = delta - dispatchPreScroll(delta, source)
    dispatchPostScroll(Offset.Zero, remaining, source)
}

private fun NestedScrollDispatcher.release(y: Float) {
    coroutineScope.launch {
        val velocity = Velocity(0f, y)
        val remaining = velocity - dispatchPreFling(velocity)
        dispatchPostFling(Velocity.Zero, remaining)
    }
}

/**
 * Keep the recognizer on the stable root so a DOWN on the last frame of a
 * close still owns its UP after the task is disposed.
 */
internal fun Modifier.featureReturnInput(host: FeatureLaunchHost, bar: FeatureBarBounds) =
    onGloballyPositioned { host.layout = it }.pointerInput(host, bar) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val owner = host.returnOwner ?: return@awaitEachGesture
            val root = host.layout?.takeIf { it.isAttached } ?: return@awaitEachGesture
            // Consume before hit testing: a just-popped page can still have its
            // original input nodes until the next composition.
            down.consume()
            if (bar.contains(root.localToRoot(down.position)) || owner.covered(down.position)) return@awaitEachGesture
            // Empty cells and the space below the grid share the same scroll
            // surface. Only a tap that started on a tile may launch it.
            val anchor = owner.hit(down.position)
            val source = anchor?.interactions
            val scroll = owner.scroll
            if (source == null && scroll == null) return@awaitEachGesture
            val press = PressInteraction.Press(down.position)
            source?.tryEmit(press)
            var accepted = false
            var dragging = false
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(down)
            var velocity = 0f
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    tracker.addPointerInputChange(change)
                    change.consume()
                    if (!host.isTop(owner.key)) break
                    val delta = change.position - down.position
                    if (dragging) {
                        if (scroll !== owner.scroll) break
                        scroll?.dragBy(change.position.y - change.previousPosition.y)
                    } else if (delta.getDistance() > viewConfiguration.touchSlop) {
                        if (abs(delta.y) <= abs(delta.x) || scroll == null || scroll !== owner.scroll) break
                        dragging = true
                        source?.tryEmit(PressInteraction.Cancel(press))
                        scroll.dragBy(delta.y - viewConfiguration.touchSlop * sign(delta.y))
                    }
                    if (!change.pressed) {
                        if (dragging) {
                            velocity = tracker.calculateVelocity().y
                            break
                        }
                        if (anchor == null || source == null) break
                        accepted = root.isAttached && anchor.interactions === source &&
                            (host.returnOwner === owner || host.enabled && host.flight == null) &&
                            !owner.covered(change.position) && !bar.contains(root.localToRoot(change.position))
                        if (accepted) anchor.launch?.invoke()
                        break
                    }
                }
            } finally {
                if (dragging) {
                    if (scroll === owner.scroll) scroll?.release(velocity)
                } else {
                    source?.tryEmit(if (accepted) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                }
            }
        }
    }
