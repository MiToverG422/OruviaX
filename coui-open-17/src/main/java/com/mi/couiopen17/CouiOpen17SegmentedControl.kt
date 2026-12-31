package com.mi.couiopen17

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.round

/**
 * COUI-OPEN 17 single-choice segment buttons, as used by the ONextBox MCS monitor.
 * Only a touch starting on the active capsule switches options during MOVE.
 * Accept each switch in [selectedIndex]. Cancelling retains already accepted switches.
 */
@Composable
fun CouiOpen17SegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    require(labels.size >= 2 && selectedIndex in labels.indices)
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = LocalCouiOpen17Dark.current
    val effects = LocalCouiOpen17Effects.current
    val host = LocalView.current
    val current by rememberUpdatedState(selectedIndex)
    val choose by rememberUpdatedState(onSelect)
    val measurer = rememberTextMeasurer()
    val labelStyle = CouiOpen17Typography.body2.copy(
        fontSize = with(density) { (round(14.sp.toPx() / fontScale) * minOf(fontScale, 1.35f)).toSp() },
        fontWeight = FontWeight.Medium,
        color = if (dark) Color(0xE6FFFFFF) else Color(0xE6000000),
    )
    val horizontal = with(density) { 12.dp.toPx().toInt() }
    val preferred = remember(measurer, labelStyle, labels, horizontal, density) {
        val minimum = with(density) { 52.dp.toPx().toInt() }
        labels.map {
            val text = measurer.measure(it, style = labelStyle, maxLines = 1, softWrap = false)
            maxOf(minimum, text.multiParagraph.maxIntrinsicWidth.toInt() + 2 * horizontal)
        }
    }
    // Preserve ONextBox's 48 dp tap target around the 40 dp regular visual track.
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp).selectableGroup()) {
        val inset = with(density) { 4.dp.roundToPx() }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else preferred.sum() + 2 * inset
        val height = (constraints.maxHeight - 2 * inset).coerceAtLeast(0)
        if (height <= 2 * inset || width <= 2 * inset) return@BoxWithConstraints
        val geometry = remember(width, height, inset, preferred, density, rtl) {
            SegmentGeometry(
                IntSize(width, height), inset, segmentWidths(width - 2 * inset, preferred), density.density, rtl,
            )
        }
        val motion = remember(host, geometry) { SegmentMotion(geometry, selectedIndex) }
        val light = remember(host, geometry) { SegmentLight(host, dark) }
        val indicator = remember(density, dark, effects.outline) {
            SegmentIndicator(density.density, dark, effects.outline)
        }
        DisposableEffect(motion, light) {
            onDispose {
                motion.dispose()
                light.dispose()
            }
        }
        SideEffect {
            motion.select(selectedIndex)
            light.update(dark, enabled && effects.spotlight)
        }
        val gestures = if (!enabled) Modifier else Modifier.pointerInput(motion, light) {
            val top = Offset(0f, inset.toFloat())
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown()
                val position = motion.local(down.position - top)
                down.consume()
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                motion.down(position)
                light.down(position, width, height)
                var claimed = false
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        if (!claimed) {
                            if (abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
                            if (abs(delta.x) > slop) claimed = true
                        }
                        val point = motion.local(change.position - top)
                        tracker.addPosition(change.uptimeMillis, change.position)
                        light.move(point)
                        if (!change.pressed) {
                            released = true
                            change.consume()
                            if (change.position.y in 0f..size.height.toFloat()) {
                                motion.targetOnUp(point)?.let { choose(it) }
                            }
                            break
                        }
                        if (claimed) change.consume()
                        val target = motion.move(point, delta)
                        if (target >= 0) {
                            choose(target)
                            if (!host.performHapticFeedback(GranularShortVibrate)) {
                                host.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        if (!claimed && awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                    }
                } finally {
                    val velocity = if (released) tracker.calculateVelocity() else null
                    motion.release(velocity?.let { Offset(it.x, it.y) } ?: Offset.Zero)
                    light.up()
                }
            }
        }
        Box(Modifier.width(with(density) { width.toDp() }).height(48.dp).then(gestures)) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                scaleX = motion.scaleX
                scaleY = motion.scaleY
                translationX = motion.translation.x
                translationY = motion.translation.y
            }) {
                val visual = Modifier.matchParentSize().padding(vertical = 4.dp)
                SegmentTrack(visual, dark)
                Box(visual.drawBehind {
                    val canvas = drawContext.canvas.nativeCanvas
                    indicator.draw(canvas, motion.bounds, size.height)
                    light.draw(canvas)
                })
                for (i in labels.indices) {
                    SegmentLabel(
                        labels[i], labelStyle, selectedIndex == i, enabled, motion, i,
                        Modifier.offset(x = with(density) {
                            // offset() already mirrors the child's relative position in RTL.
                            val x = if (rtl) width - geometry.left[i] - geometry.widths[i] else geometry.left[i]
                            x.toDp()
                        }).width(with(density) { geometry.widths[i].toDp() }).height(48.dp),
                        onSelect = { if (i != current) choose(i) },
                    )
                }
            }
        }
    }
}

private const val GranularShortVibrate = 302

@Composable
private fun SegmentLabel(
    title: String, style: TextStyle, active: Boolean, enabled: Boolean, motion: SegmentMotion, index: Int,
    modifier: Modifier, onSelect: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focus = if (focused && enabled) Modifier.border(2.dp, CouiOpen17Theme.primary, CircleShape) else Modifier
    Box(
        modifier.semantics(mergeDescendants = true) {
            role = Role.Tab
            selected = active
            if (!enabled) disabled() else if (!active) onClick { onSelect(); true }
        }.onKeyEvent { event ->
            if (!enabled || event.key !in listOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)) false
            else {
                if (event.type == KeyEventType.KeyUp) onSelect()
                true
            }
        }.onFocusChanged { focused = it.isFocused }
            .focusable(enabled)
            .padding(vertical = 8.dp)
            .graphicsLayer { scaleX = motion.labelScale(index); scaleY = scaleX }
            .then(focus)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(title, style = style, softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
