package com.mi.couiopen17

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sign
import kotlin.math.sqrt

internal data object CouiOpen17OverscrollFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = WindowStretch()
}

// .301 COUIRecyclerView applies calcRealOverScrollDist to each unconsumed
// integer delta. Both axes use the window height as their drag distance.
internal fun edgeDrag(input: Float, offset: Float, height: Float): Float {
    if (height <= 0f) return 0f
    val gain = 1f - (abs(offset.toInt()) / height).coerceAtMost(1f)
    return (input.toInt() * gain / 5f * 2f).toInt().toFloat()
}

internal fun edgeRemainder(travel: Float, input: Float): Float =
    if (travel * input >= 0f) input else input.sign * (abs(input) - abs(travel)).coerceAtLeast(0f)

// On reversal COUIRecyclerView uses scrollX for both axes. Cap the amount
// consumed by the stretch so the same MOVE can resume scrolling the list.
internal fun reverseTravel(offset: Float, scrollX: Float, height: Float): Float {
    if (offset == 0f || height <= 0f) return 0f
    val gain = 1f - abs(scrollX.toInt()) / height
    // RecyclerView returns whole pixels to the parent. The stretch owns no
    // fractional remainder once that integer boundary has been reached.
    return offset.sign * (abs(offset) * 2.5f / gain.coerceAtLeast(.0001f)).toInt().coerceAtLeast(1)
}

// SpringOverScroller (Origami units) after COUIRecyclerView.setLayoutManager.
internal class EdgeReturn(tension: Float) {
    val stiffness = 194f + (16f * tension - 30f) * 3.62f
    private val friction = 25f + (12.19f - 8f) * 3f
    val spring = spring<Float>(
        stiffness = stiffness, dampingRatio = friction / (2 * sqrt(stiffness)),
        visibilityThreshold = .05f,
    )
    private val fastRate = friction / 2.0 + sqrt(friction * friction / 4.0 - stiffness)
    private val peakSeconds = run {
        val slow = friction - fastRate
        val time = ln(fastRate / slow) / (fastRate - slow)
        ((exp(-slow * time) - exp(-fastRate * time)) / (fastRate - slow)).toFloat()
    }

    fun listVelocity(displacement: Float, speed: Float) = when {
        displacement == 0f -> speed
        displacement * speed >= 0f -> 0f
        else -> edgeRemainder(displacement * fastRate.toFloat(), speed)
    }

    fun launchSpeed(velocity: Float, extent: Float): Float {
        if (extent <= 0f || velocity == 0f) return 0f
        val range = .3731f * extent
        return velocity * (range / hypot(range, peakSeconds * velocity))
    }
}

internal val verticalEdge = EdgeReturn(2.15f)
internal val horizontalEdge = EdgeReturn(3.2f)

/** Both axes use one displacement, updated only by the active gesture or its return animation. */
private class WindowStretch : OverscrollEffect {
    private var window = IntSize.Zero
    private var shift by mutableStateOf(Offset.Zero)
    private var recovery: Job? = null

    // Compose uses this to consume the next DOWN before children can tap.
    // A released stretch is visual only. Let the spring keep running until a
    // real drag takes over at its current position. Content flings still use
    // ScrollableState.isScrollInProgress and retain their stop-on-touch behavior.
    override val isInProgress get() = shift != Offset.Zero && recovery?.isActive != true

    private val layer = StretchLayer()
    override val node: DelegatableNode get() = layer
    private val ready get() = layer.isAttached && window.width > 0 && window.height > 0

    private inner class StretchLayer : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            window = currentValueOf(LocalWindowInfo).containerSize
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) {
                    translationX = shift.x
                    translationY = shift.y
                    clip = true
                }
            }
        }

        override fun onDetach() {
            recovery?.cancel()
            shift = Offset.Zero
            window = IntSize.Zero
        }
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (source != NestedScrollSource.UserInput || !ready || delta == Offset.Zero) {
            return performScroll(delta)
        }
        recovery?.cancel()
        val height = window.height.toFloat()
        val x = reverseTravel(shift.x, shift.x, height)
        val y = reverseTravel(shift.y, shift.x, height)
        val offered = Offset(edgeRemainder(x, delta.x), edgeRemainder(y, delta.y))
        val consumed = performScroll(offered)
        fun next(origin: Float, travel: Float, input: Float, sent: Float, used: Float): Float {
            val held = if (origin * input < 0f) {
                if (abs(input) >= abs(travel)) 0f else {
                    val moved = edgeDrag(input, shift.x, height)
                    origin.sign * (abs(origin) - abs(moved)).coerceAtLeast(0f)
                }
            } else origin
            return (held + edgeDrag(sent - used, held, height)).coerceIn(-height, height)
        }
        shift = Offset(
            next(shift.x, x, delta.x, offered.x, consumed.x),
            next(shift.y, y, delta.y, offered.y, consumed.y),
        )
        return delta
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        if (!ready) {
            val _ = performFling(velocity)
            return
        }
        val offered = Velocity(
            horizontalEdge.listVelocity(shift.x, velocity.x),
            verticalEdge.listVelocity(shift.y, velocity.y),
        )
        recover(velocity - offered)
        val extra = offered - performFling(offered)
        if (ready && extra != Velocity.Zero) recover(extra)
    }

    private fun recover(unused: Velocity) {
        recovery?.cancel()
        val start = shift
        val speed = Offset(
            horizontalEdge.launchSpeed(unused.x, window.width.toFloat()),
            verticalEdge.launchSpeed(unused.y, window.height.toFloat()),
        )
        if (start == Offset.Zero && speed == Offset.Zero) return
        recovery = layer.coroutineScope.launch {
            fun animateAxis(origin: Float, velocity: Float, edge: EdgeReturn, update: (Float) -> Unit) {
                if (origin == 0f && velocity == 0f) return
                launch {
                    Animatable(origin).animateTo(0f, edge.spring, initialVelocity = velocity) {
                        val limit = window.height.toFloat()
                        update(if (origin * value < 0f) 0f else value.coerceIn(-limit, limit))
                    }
                    update(0f)
                }
            }
            animateAxis(start.x, speed.x, horizontalEdge) { shift = shift.copy(x = it) }
            animateAxis(start.y, speed.y, verticalEdge) { shift = shift.copy(y = it) }
        }
    }
}
