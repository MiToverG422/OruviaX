package com.mi.couiopen17

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Controlled integer wheel. The supplied range is inclusive. Short ranges never repeat. */
@Composable
fun CouiOpen17NumberPicker(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    wrap: Boolean = true,
    visibleRows: Int = 3,
    formatter: ((Int) -> String)? = null,
    showDividers: Boolean = false,
) {
    require(visibleRows in 1..99 && visibleRows % 2 == 1) { "Use an odd number of visible rows" }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false } }
    PickerColumn(
        value, range, onValueChange, modifier.size(120.dp, 207.dp), enabled, wrap,
        visibleRows, formatter ?: { numbers.format(it) }, 300L, showDividers,
    )
}

internal fun DrawScope.pickerDividers(color: Color, truncate: Boolean) {
    val left = 16.dp.toPx().toInt().toFloat().coerceAtMost(size.width / 2f)
    val radius = 24.dp.toPx().toInt()
    val stroke = .33.dp.toPx().let { if (truncate) it.toInt() else it.roundToInt() }.coerceAtLeast(1)
    for (side in -1..1 step 2) {
        val y = (size.height * .5f + side * radius).toInt().toFloat()
        drawRect(color, Offset(left, y), Size(size.width - 2f * left, stroke.toFloat()))
    }
}

@Composable
internal fun PickerColumn(
    value: Int, range: IntRange, onValueChange: (Int) -> Unit,
    modifier: Modifier, enabled: Boolean, wrap: Boolean, rows: Int, format: (Int) -> String,
    repeatMs: Long, showDividers: Boolean, textShift: Float = 0f,
) {
    val model = value.coerceIn(range)
    val density = LocalDensity.current
    val colors = CouiOpen17Theme.colorScheme
    val pickerRange = remember(range, wrap, rows) { PickerRange(range, wrap, rows) }
    var height by remember { mutableIntStateOf(0) }
    val normalSize = with(density) { 16.dp.roundToPx() }
    val step = maxOf(normalSize, height / rows)
    val tick = rememberCouiOpen17HapticTick()
    val change by rememberUpdatedState(onValueChange)
    val scope = rememberCoroutineScope()
    val wheel = remember(pickerRange, enabled, step, tick) {
        var lastTick = 0L
        PickerWheel(model, pickerRange, step, scope) {
            change(it)
            val now = SystemClock.uptimeMillis()
            if (now - lastTick >= 50L) {
                tick()
                lastTick = now
            }
        }
    }
    DisposableEffect(wheel) { onDispose { wheel.dispose() } }
    val visible = wheel.value
    SideEffect { if (visible != model) wheel.sync(model) }
    val half = rows / 2
    val labels = remember(pickerRange, visible, format) {
        // One off-screen label on each side. Both clipping passes reuse the same strings.
        Array(rows + 2) { pickerRange.offset(visible, it - half - 1)?.let(format) }
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    } }
    val baseline = remember(normalSize) {
        val metrics = Paint().apply { textSize = normalSize.toFloat() }.fontMetrics
        -(metrics.top + metrics.bottom) / 2f
    }
    val touch = if (!enabled) Modifier else Modifier.pointerInput(wheel, density, repeatMs) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val interrupted = wheel.interrupt()
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val dy = down.position.y - size.height / 2f
            val direction = when {
                dy > step / 2f -> 1
                dy < -step / 2f -> -1
                else -> 0
            }
            var repeated = false
            val repeat = if (direction != 0 && !interrupted) scope.launch {
                delay(viewConfiguration.longPressTimeoutMillis)
                repeated = true
                while (wheel.nudge(direction)) delay(repeatMs)
            } else null
            var dragged = false
            var lastMove = 0
            var released = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val changeEvent = event.changes.singleOrNull() ?: break
                    if (changeEvent.id != down.id || changeEvent.isConsumed) break
                    changeEvent.consume()
                    tracker.addPosition(changeEvent.uptimeMillis, changeEvent.position)
                    if (!changeEvent.pressed) {
                        released = true
                        if (dragged) {
                            wheel.settle(pickerFling(tracker.calculateVelocity().y, density.density,
                                ViewConfiguration.getScrollFriction(), step, wheel.residual, lastMove))
                        } else if (!repeated) {
                            if (interrupted || direction == 0) wheel.settle() else wheel.nudge(direction)
                        }
                        break
                    }
                    if (!dragged && abs(changeEvent.position.y - down.position.y) > viewConfiguration.touchSlop) {
                        repeat?.cancel()
                        wheel.interrupt()
                        dragged = true
                    } else if (dragged) {
                        lastMove = (changeEvent.position.y - changeEvent.previousPosition.y).toInt()
                        wheel.move(lastMove)
                    }
                }
            } finally {
                repeat?.cancel()
                if (!released) wheel.settle(cancelled = true)
            }
        }
    }
    Canvas(modifier.onSizeChanged { height = it.height }.semantics {
        stateDescription = format(model)
        progressBarRangeInfo = ProgressBarRangeInfo(model.toFloat(), range.first.toFloat()..range.last.toFloat(),
            (range.last.toLong() - range.first - 1).coerceIn(0, Int.MAX_VALUE.toLong() - 1).toInt())
        if (!enabled) disabled() else {
            setProgress { it.isFinite() && wheel.select(it.roundToInt()) }
            scrollBy { _, y -> y != 0f && wheel.nudge(if (y > 0f) 1 else -1) }
            customActions = listOf(-1, 1).mapNotNull { by ->
                pickerRange.offset(model, by)?.let { next ->
                    CustomAccessibilityAction(format(next)) { wheel.nudge(by) }
                }
            }
        }
    }.onKeyEvent { event ->
        if (!enabled || event.type != KeyEventType.KeyDown) false else when (event.key) {
            Key.DirectionUp -> wheel.nudge(-1)
            Key.DirectionDown -> wheel.nudge(1)
            else -> false
        }
    }.focusable(enabled).then(touch)) {
        if (showDividers) pickerDividers(colors.dividerLine, truncate = false)
        val canvas = drawContext.canvas.nativeCanvas
        val midX = center.x + textShift
        val edge = 24.dp.toPx().toInt()
        val normal = colors.onSurfaceVariantActions // couiColorHintNeutral
        val focus = colors.onSurface
        val save = canvas.save()
        canvas.clipRect(0f, 0f, size.width, size.height)
        // The moving labels pass through a fixed 48dp window. Draw the masked
        // regions separately so a label can cross the edge at two text sizes.
        for (pass in 0..1) {
            val selected = pass == 1
            val clip = canvas.save()
            if (selected) canvas.clipRect(0f, center.y - edge, size.width, center.y + edge)
            else canvas.clipOutRect(0f, center.y - edge, size.width, center.y + edge)
            paint.textSize = if (selected) 20.dp.roundToPx().toFloat() else normalSize.toFloat()
            val tint = if (selected) focus else normal
            paint.color = (if (enabled) tint else tint.copy(alpha = tint.alpha * .38f)).toArgb()
            for (index in labels.indices) {
                val label = labels[index] ?: continue
                val y = (index - .5f) * step + wheel.residual + baseline
                canvas.drawText(label, midX, y.toInt().toFloat(), paint)
            }
            canvas.restoreToCount(clip)
        }
        canvas.restoreToCount(save)
    }
}
