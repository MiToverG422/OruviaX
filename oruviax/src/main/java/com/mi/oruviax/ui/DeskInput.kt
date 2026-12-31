package com.mi.oruviax.ui

import android.os.SystemClock
import android.view.MotionEvent
import com.mi.couiopen17.CouiOpen17PageScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import com.mi.oruviax.ui.navigation.FeatureOwner

internal fun deskHoldTimeout(timeout: Long) = (timeout * .75f).toLong()

/** The pre-drag controller consumes a path length, including backtracking.
 * A release only resolves a drag which has already started on MOVE. */
internal class DeskDragThreshold(
    private val start: Offset, private val threshold: Float, private val multiple: Boolean = false,
) {
    private var last = start
    private var distance = 0

    fun crossed(point: Offset, deepPress: Boolean): Boolean {
        // BatchDragView uses displacement from its initial touch, not the
        // shortcut pre-drag controller's accumulated distance.
        if (multiple) return (point - start).getDistance() > threshold
        // Round coordinates before measuring a step. At high refresh rates,
        // truncating each fractional delta loses a whole slow swipe.
        val dx = point.x.toInt() - last.x.toInt()
        val dy = point.y.toInt() - last.y.toInt()
        distance += kotlin.math.hypot(dx.toFloat(), dy.toFloat()).toInt()
        last = point
        return (if (deepPress) distance / 3 else distance) > threshold
    }
}

/** Keep the pointer on the page while grid cells move, a folder opens, or its last child leaves.
 * Until a hold wins, neither ordinary taps, scrolling nor the pager are consumed. */
@Composable
internal fun Modifier.deskInput(
    desk: DeskEditor, enabled: Boolean, haptic: HapticFeedback, bottomInset: Float, owner: FeatureOwner?,
): Modifier {
    // A retracting bottom bar can change its inset during a drag. Keep the
    // pointer coroutine alive and use the current edge for the eventual UP.
    val inset = rememberUpdatedState(bottomInset)
    return deskGestures(desk, enabled, haptic, inset, owner)
}

private fun Modifier.deskGestures(
    desk: DeskEditor, enabled: Boolean, haptic: HapticFeedback, bottomInset: State<Float>, owner: FeatureOwner?,
) = pointerInput(desk, enabled, owner) {
    if (!enabled) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // A name edit owns the whole pointer stream, including a long press or drag.
        if (down.isConsumed || desk.depth?.folderMotion?.renaming == true) return@awaitEachGesture
        val grid = desk.metrics ?: return@awaitEachGesture
        val first = down.position + desk.origin
        // The bar is still drawn during dismissal, after multi-select has cleared.
        // A second down on that surface must never start a hold on the grid.
        if (desk.toolbar?.takeIf { it.isAttached }?.boundsInRoot()?.contains(first) == true) return@awaitEachGesture
        if (desk.drag?.destination != null || desk.replacing != null) desk.cancel()
        val folder = desk.activeFolder
        fun headerBottom() = owner?.header?.takeIf { it.isAttached }?.boundsInRoot()?.bottom ?: desk.origin.y
        if (folder == null && (first.y < headerBottom() || down.position.y > size.height - bottomInset.value)) {
            return@awaitEachGesture
        }
        val hit = if (folder == null) grid.hit(first, desk.layout,
            if (desk.multiple) 19.dp.toPx() else 0f) else null
        val target = if (folder != null) {
            folder.members.firstOrNull { desk.childTarget(it)?.contains(first) == true }
        } else hit?.id
        val holdBounds = (hit?.let(grid::cellBounds) ?: target?.let(desk::childTarget))
            ?.inflate(viewConfiguration.touchSlop)
        val focused = desk.item(desk.focus)
        val handle = focused?.let {
            val plate = grid.plate(it)
            val hot = deskResizeHandleBounds(plate, it.w, it.h, grid.rtl, density)
            val lift = desk.depth?.takeIf { depth -> depth.id == it.id }?.lift ?: 0f
            val scale = deskFocusScale(it, plate.width, density, lift)
            Rect(plate.center + (hot.topLeft - plate.center) * scale,
                plate.center + (hot.bottomRight - plate.center) * scale)
        }
        val resizing = folder == null && handle?.contains(first) == true
        if (target == null && !resizing && !desk.editing && first.y < grid.origin.y)
            return@awaitEachGesture
        if (desk.focus != null && !resizing && target != desk.focus) {
            down.consume()
            desk.done()
            return@awaitEachGesture
        }
        if (folder != null && target == null) return@awaitEachGesture
        var claimed = false
        var finished = false
        var enteredMultiple = false
        var generation = desk.gestureId
        val selection = desk.selected
        val wasMultiple = desk.multiple
        var replayMove = false
        val holdMillis = viewConfiguration.longPressTimeoutMillis
        val timeout = if (target == null) holdMillis else deskHoldTimeout(holdMillis)
        val settleMillis = minOf(holdMillis - timeout, 100L)
        val shortcutAt = down.uptimeMillis + timeout + settleMillis
        try {
            if (resizing) {
                down.consume()
                claimed = true
                desk.resize = DeskResize(checkNotNull(focused), first)
                desk.focus = null
            } else {
                val expired = withTimeoutOrNull(timeout) {
                    var held = false
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val elapsed = change.uptimeMillis - down.uptimeMillis
                        val delta = change.position - down.position
                        if (holdBounds == null) {
                            if (delta.getDistance() > viewConfiguration.touchSlop) break
                        } else if (elapsed < timeout) {
                            // Workspace cancels long-press before deciding the scroll axis.
                            val scrolling = folder == null &&
                                maxOf(kotlin.math.abs(delta.x), kotlin.math.abs(delta.y)) > viewConfiguration.touchSlop
                            if (scrolling || !holdBounds.contains(change.position + desk.origin)) break
                        }
                        if (elapsed >= timeout) {
                            held = true
                            // A coalesced MOVE may be both the first event after
                            // timeout and the one crossing the drag threshold.
                            replayMove = target != null && change.pressed
                            if (!replayMove) change.consume()
                            break
                        }
                        if (!change.pressed) {
                            if (target == null && desk.editing && generation == desk.gestureId) {
                                change.consume()
                                desk.done()
                            }
                            break
                        }
                        if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                    }
                    held
                }
                if (expired == false) return@awaitEachGesture
                if (generation != desk.gestureId || desk.activeFolder?.id != folder?.id) return@awaitEachGesture
                claimed = true
                if (target == null) {
                    if (!desk.multiple) {
                        desk.multi()
                        enteredMultiple = true
                    }
                } else {
                    // Claim and vibrate at the launcher's 75% timeout. While the finger
                    // is down, reserve the last part of the system hold (at most 100 ms)
                    // for a direct drag before mounting a separate Compose popup window.
                    desk.hold(target, deferShortcut = desk.focus == null && !desk.multiple &&
                        currentEvent.changes.any { it.pressed && it.uptimeMillis < shortcutAt })
                }
                generation = desk.gestureId
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (currentEvent.changes.none { it.pressed }) {
                    finished = true
                    return@awaitEachGesture
                }
            }
            val threshold = DeskDragThreshold(first, if (desk.multiple)
                .4f * viewConfiguration.touchSlop else 16.dp.roundToPx().toFloat(), desk.multiple)
            val velocity = VelocityTracker()
            velocity.addPointerInputChange(down)
            var pointer = down.id
            while (true) {
                val event = when {
                    replayMove -> {
                        replayMove = false
                        currentEvent
                    }
                    desk.preDrag != null -> {
                        // Keep a single deadline across jitter. A stationary hold has
                        // no more MOVE events, so the pointer timeout also commits it.
                        val remaining = (shortcutAt - currentEvent.changes.first().uptimeMillis).coerceAtMost(settleMillis)
                        val next = withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                        if (next == null) {
                            if (generation == desk.gestureId) desk.showHeldShortcut()
                            continue
                        }
                        next
                    }
                    else -> awaitPointerEvent(PointerEventPass.Initial)
                }
                var move = event.changes.firstOrNull { it.id == pointer } ?: break
                if (move.isConsumed) break
                val alternate = event.changes.firstOrNull { it.id != pointer && it.pressed && !it.isConsumed }
                event.changes.forEach { it.consume() }
                // A blank hold has no drag to hand off. A second pointer cancels
                // this provisional selection regardless of which finger lifts first.
                if (enteredMultiple && alternate != null) break
                // Back or a geometry change invalidates this entire touch, including UP.
                if (generation != desk.gestureId) {
                    if (!move.pressed) break
                    continue
                }
                if (!move.pressed && alternate != null) {
                    // Hand off an active drag only, never create a new one from
                    // the distance between fingers or resize on an unrelated UP.
                    val dragging = desk.drag ?: break
                    move = alternate
                    pointer = move.id
                    velocity.resetTracking()
                    dragging.resetMotion()
                }
                velocity.addPointerInputChange(move)
                val p = move.position + desk.origin
                if (resizing) {
                    val before = desk.resize?.span
                    if (move.pressed) desk.moveResize(p, velocity.calculateVelocity())
                    else desk.updateResize(p, velocity.calculateVelocity())
                    if (desk.resize?.span != before) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                } else if (target != null) {
                    if (move.pressed && desk.drag == null && threshold.crossed(p,
                            event.classification == MotionEvent.CLASSIFICATION_DEEP_PRESS)) {
                        desk.startDrag(target, first)
                    }
                    if (desk.preDrag != null && (!move.pressed || move.uptimeMillis >= shortcutAt)) {
                        desk.showHeldShortcut()
                    }
                    desk.drag?.let { drag ->
                        drag.pointer = p
                        drag.sampleMotion(move.uptimeMillis)
                        desk.updateDrag(drag, SystemClock.uptimeMillis(), release = !move.pressed)
                    }
                }
                if (!move.pressed) {
                    val local = move.position
                    val top = if (desk.folder != null) desk.origin.y else maxOf(headerBottom(), grid.origin.y)
                    val accepted = local.x in 0f..size.width.toFloat() && local.y in 0f..(size.height - bottomInset.value) &&
                        p.y >= top
                    if (resizing && accepted) desk.finishResize()
                    else if (resizing) desk.cancel()
                    desk.drag?.let { drag ->
                        if (accepted && drag.ids.size > 1) {
                            val speed = velocity.calculateVelocity()
                            drag.releaseVelocity = Offset(speed.x, speed.y)
                        }
                        desk.finishDrag(drag, accepted)
                        if (drag.returning && wasMultiple && desk.multiple) desk.selected = selection
                    }
                    finished = true
                    break
                }
            }
        } finally {
            if (claimed && !finished) {
                if (generation == desk.gestureId) {
                    if (enteredMultiple) desk.done()
                    else {
                        desk.focus = null
                        desk.drag?.let { desk.finishDrag(it, false) } ?: desk.cancel()
                    }
                }
                if (wasMultiple && desk.multiple) desk.selected = selection
            }
        }
    }
}

@Composable
internal fun DeskEdgeScroll(desk: DeskEditor, drag: DeskDrag, scroll: CouiOpen17PageScroll) {
    val maxEdge = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
    val start = remember(drag, scroll) { scroll.capturePosition() }
    val dropping = drag.destination != null
    LaunchedEffect(drag, scroll, dropping, maxEdge) {
        if (dropping) {
            if (drag.returning && drag.edgeScrolled) scroll.restorePosition(start)
            return@LaunchedEffect
        }
        var enteredEdge = 0L
        var previous = withFrameNanos { it }
        while (desk.drag === drag && drag.destination == null) {
            val now = withFrameNanos { it }
            if (desk.drag !== drag || drag.destination != null) break
            val dt = ((now - previous) / 1e9f).coerceAtMost(.04f)
            previous = now
            if (desk.folder == null) {
                val local = drag.pointer - desk.origin
                val y = local.y
                val top = desk.viewportTop
                val bottom = desk.viewportBottom
                val edge = minOf((desk.metrics?.cell?.height ?: 0f) * .42f, maxEdge)
                val speed = when {
                    y !in top..bottom || local.x !in 0f..(desk.root?.size?.width ?: 0).toFloat() -> 0f
                    y < top + edge -> y - top - edge
                    y > bottom - edge -> y - bottom + edge
                    else -> 0f
                }
                // A tiny incidental scroll pins the entire search header and shifts
                // every row. Require a sustained hover at the actual viewport edge.
                if (speed == 0f) enteredEdge = 0L
                else if (enteredEdge == 0L) enteredEdge = now
                else if (now - enteredEdge >= 200_000_000L) {
                    val moved = scroll.content.scrollBy(speed.coerceIn(-edge, edge) * 6f * dt)
                    if (moved != 0f) drag.edgeScrolled = true
                }
            } else enteredEdge = 0L
            // A stationary hover can still open a folder or move its children.
            desk.updateDrag(drag, SystemClock.uptimeMillis())
        }
    }
}
