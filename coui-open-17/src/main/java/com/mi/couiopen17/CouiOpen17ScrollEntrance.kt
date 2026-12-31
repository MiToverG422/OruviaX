// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsScrollEntrance.kt
package com.mi.couiopen17

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.UnplacedAwareModifierNode
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val LocalCouiOpen17ScrollEntrance = compositionLocalOf<CouiOpen17ScrollEntranceState?> { null }

@Composable
internal fun rememberCouiOpen17ScrollEntrance(scrollState: ScrollState): CouiOpen17ScrollEntranceState =
    remember(scrollState) { CouiOpen17ScrollEntranceState { scrollState.isScrollInProgress } }

@Composable
internal fun rememberCouiOpen17ScrollEntrance(scrollState: LazyListState): CouiOpen17ScrollEntranceState =
    remember(scrollState) { CouiOpen17ScrollEntranceState { scrollState.isScrollInProgress } }

/** Cards entering a scroll viewport. */
@Composable
internal fun CouiOpen17ScrollEntranceHost(
    state: CouiOpen17ScrollEntranceState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!CouiOpen17ScrollEntranceMotion.Enabled || !enabled) {
        CompositionLocalProvider(LocalCouiOpen17ScrollEntrance provides null) {
            Box(modifier, content = content)
        }
        return
    }
    DisposableEffect(state) { onDispose { state.clear() } }
    CompositionLocalProvider(LocalCouiOpen17ScrollEntrance provides state) {
        Box(
            modifier.nestedScroll(state.connection).onGloballyPositioned { coordinates ->
                // Use the visible viewport, including the area behind floating bars.
                val bounds = coordinates.boundsInWindow()
                state.viewport(bounds.top, bounds.bottom)
            },
            content = content,
        )
    }
}

@Composable
internal fun Modifier.couiOpen17ScrollEntrance(key: Any? = null): Modifier {
    val state = LocalCouiOpen17ScrollEntrance.current
    if (state == null) return this
    val itemKey = remember(key) { key ?: Any() }
    return then(CouiOpen17ScrollEntranceElement(state, itemKey))
}

@Stable
internal class CouiOpen17ScrollEntranceState(private val scrolling: () -> Boolean) {
    private val items = mutableMapOf<Any, CouiOpen17ScrollEntranceNode>()
    private var viewportTop = Float.NaN
    private var viewportBottom = Float.NaN
    private var direction = 0f

    internal val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f && consumed.y.isFinite()) direction = consumed.y
            return Offset.Zero
        }
    }

    internal fun viewport(top: Float, bottom: Float) {
        if (top == viewportTop && bottom == viewportBottom) return
        viewportTop = top
        viewportBottom = bottom
        items.values.toList().forEach { check(it, baseline = true) }
    }

    private fun ready() = viewportTop.isFinite() && viewportBottom > viewportTop

    internal fun register(item: CouiOpen17ScrollEntranceNode) { items[item.key] = item }

    internal fun remove(item: CouiOpen17ScrollEntranceNode) {
        if (items[item.key] === item) items.remove(item.key)
    }

    internal fun check(item: CouiOpen17ScrollEntranceNode, baseline: Boolean = false) {
        val coordinates = item.coordinates ?: return
        if (!ready() || !coordinates.isAttached) return
        val y = coordinates.positionInWindow().y
        val start = item.entry.update(
            y, y + coordinates.size.height,
            viewportTop, viewportBottom, direction, scrolling(), baseline,
        )
        if (start != null) item.transition(start)
    }

    internal fun offsetFor(key: Any): Float = items[key]?.offset ?: 0f

    internal fun clear() {
        items.values.toList().forEach { it.reset() }
        items.clear()
        viewportTop = Float.NaN
        viewportBottom = Float.NaN
        direction = 0f
    }
}

private data class CouiOpen17ScrollEntranceElement(
    val state: CouiOpen17ScrollEntranceState,
    val key: Any,
) : ModifierNodeElement<CouiOpen17ScrollEntranceNode>() {
    override fun create() = CouiOpen17ScrollEntranceNode(state, key)
    override fun update(node: CouiOpen17ScrollEntranceNode) = node.update(state, key)
    override fun InspectorInfo.inspectableProperties() {
        name = "couiOpen17ScrollEntrance"
        properties["key"] = key
    }
}

internal class CouiOpen17ScrollEntranceNode(
    private var state: CouiOpen17ScrollEntranceState,
    internal var key: Any,
) : Modifier.Node(), LayoutModifierNode, LayoutAwareModifierNode,
    GlobalPositionAwareModifierNode, UnplacedAwareModifierNode {
    internal var coordinates: LayoutCoordinates? = null
        private set
    internal var entry = CouiOpen17ScrollEntranceEntry()
        private set
    internal var offset = 0f
        private set
    private var animation: Job? = null
    private var generation = 0

    override fun onAttach() { state.register(this) }

    override fun onDetach() {
        state.remove(this)
        reset()
        coordinates = null
    }

    internal fun update(nextState: CouiOpen17ScrollEntranceState, nextKey: Any) {
        if (state === nextState && key == nextKey) return
        state.remove(this)
        reset()
        state = nextState
        key = nextKey
        entry = CouiOpen17ScrollEntranceEntry()
        if (isAttached) state.register(this)
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        // Outer layout coordinates exclude the child's animated layer.
        this.coordinates = coordinates
        state.check(this)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) { state.check(this) }

    override fun onUnplaced() {
        coordinates = null
        reset()
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val child = measurable.measure(constraints)
        return layout(child.width, child.height) {
            child.placeWithLayer(0, 0) { translationY = offset }
        }
    }

    internal fun transition(start: Float) {
        if (start == 0f) {
            stopAnimation()
            return
        }
        generation++
        val current = generation
        animation?.cancel()
        setOffset(start)
        animation = coroutineScope.launch {
            try {
                animate(
                    start, 0f,
                    animationSpec = tween(CouiOpen17ScrollEntranceMotion.DurationMillis,
                        easing = CouiOpen17ScrollEntranceMotion.Easing),
                ) { value, _ -> if (generation == current) setOffset(value) }
            } finally {
                if (generation == current) setOffset(0f)
            }
        }
    }

    internal fun reset() {
        stopAnimation()
        entry.leave()
    }

    private fun stopAnimation() {
        generation++
        animation?.cancel()
        animation = null
        setOffset(0f)
    }

    private fun setOffset(value: Float) {
        if (offset == value) return
        offset = value
        if (isAttached) invalidatePlacement()
    }
}
