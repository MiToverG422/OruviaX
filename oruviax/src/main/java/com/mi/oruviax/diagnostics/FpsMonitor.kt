package com.mi.oruviax.diagnostics

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt

@Composable
internal fun FpsMonitor() {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { context.getSharedPreferences(CONTROL_GROUP, Context.MODE_PRIVATE) }
    var enabled by remember(preferences) { mutableStateOf(preferences.getBoolean(FPS, false)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { file, key ->
            if (key == null || key == FPS) enabled = file.getBoolean(FPS, false)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        enabled = preferences.getBoolean(FPS, false)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (!enabled) return

    var stats by remember { mutableStateOf(FrameStats()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val samples = FrameWindow()
            stats = FrameStats()
            // Let the host pause this continuous sampler when advancing a finite animation clock.
            while (true) withInfiniteAnimationFrameNanos { time -> samples.frame(time)?.let { stats = it } }
        }
    }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var pill by remember { mutableStateOf(IntSize.Zero) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    fun clamp(raw: Offset): Offset {
        val limit = (area.width - pill.width).coerceAtLeast(0) / 2f
        return Offset(raw.x.coerceIn(-limit, limit), raw.y.coerceIn(0f, (area.height - pill.height).coerceAtLeast(0).toFloat()))
    }
    val avg by animateColorAsState(health(stats.average, stats.peak), label = "fpsAverage")
    val low by animateColorAsState(health(stats.low, stats.peak), label = "fpsLow")
    val label = buildAnnotatedString {
        append("AVG ")
        withStyle(SpanStyle(color = avg)) { append(number(stats.average)) }
        append(" | 1% LOW ")
        withStyle(SpanStyle(color = low)) { append(number(stats.low)) }
    }
    BasicText(
        text = label,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 6.dp, vertical = 4.dp).onSizeChanged { area = it }
            .wrapContentSize(Alignment.TopCenter)
            .absoluteOffset { clamp(offset).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .onSizeChanged { pill = it }
            .then(DragPill(LocalViewConfiguration.current.touchSlop) { delta -> offset = clamp(clamp(offset) + delta) })
            .background(Color(0xDC16191F), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = TextStyle(color = Color(0xFFE6E9EE), fontSize = 12.sp, fontFamily = FontFamily.Monospace),
        maxLines = 1,
    )
}

private fun number(value: Int) = (if (value > 0) value.toString() else "--").padStart(3)

private fun health(value: Int, peak: Int): Color {
    if (peak <= 0 || value <= 0) return Color.LightGray
    val fraction = (value.toFloat() / peak).coerceIn(.5f, 1f)
    val yellow = Color(0xFFFFB21D)
    return if (fraction >= .75f) lerp(yellow, Color(0xFF36D167), (fraction - .75f) * 4)
        else lerp(Color(0xFFFF5B29), yellow, (fraction - .5f) * 4)
}

/** Share taps with the page. Only movement beyond touch slop belongs to the monitor. */
private data class DragPill(val slop: Float, val move: (Offset) -> Unit) : ModifierNodeElement<DragNode>() {
    override fun create() = DragNode(this)
    override fun update(node: DragNode) { node.drag = this }
    override fun InspectorInfo.inspectableProperties() { name = "fpsDrag" }
}

private class DragNode(var drag: DragPill) : Modifier.Node(), PointerInputModifierNode {
    private var pointer: PointerId? = null
    private var distance = Offset.Zero
    private var dragging = false
    override fun sharePointerInputWithSiblings() = true
    override fun onCancelPointerInput() {
        pointer = null
        distance = Offset.Zero
        dragging = false
    }
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        if (pointer == null) {
            pointer = pointerEvent.changes.firstOrNull { it.pressed && !it.previousPressed && !it.isConsumed }?.id
            return
        }
        val change = pointerEvent.changes.firstOrNull { it.id == pointer } ?: return
        if (!change.pressed) {
            if (dragging) change.consume()
            onCancelPointerInput()
            return
        }
        val delta = change.positionChange()
        if (!dragging) {
            distance += delta
            if (distance.getDistance() <= drag.slop) return
            dragging = true
            drag.move(distance)
        } else drag.move(delta)
        change.consume()
    }
}

internal data class FrameStats(val average: Int = 0, val low: Int = 0, val peak: Int = 0)

/** Maintain the last five seconds without allocating a frame object on every display tick. */
internal class FrameWindow {
    private val times = LongArray(1200)
    private val sorted = LongArray(times.size)
    private val history = ArrayDeque<Pair<Long, Int>>()
    private var first = 0
    private var count = 0
    private var total = 0L
    private var last = -1L
    private var next = 0L

    fun frame(time: Long): FrameStats? {
        val previous = last
        last = time
        val delta = time - previous
        if (previous < 0 || delta !in 1L..500_000_000L) return null
        if (count == times.size) removeFirst()
        times[(first + count) % times.size] = delta
        total += delta
        count++
        while (count > 30 && total > 5_000_000_000L) removeFirst()
        if (count < 30 || time < next) return null
        next = time + 500_000_000L
        for (index in 0 until count) sorted[index] = times[(first + index) % times.size]
        sorted.sort(0, count)
        val slowest = maxOf(1, count / 100)
        var slowNs = 0L
        for (index in count - slowest until count) slowNs += sorted[index]
        val avg = (1_000_000_000L * count / total).toInt()
        val low = (1_000_000_000L * slowest / slowNs).toInt()
        history.addLast(time to avg)
        while (time - history.first().first > 30_000_000_000L) history.removeFirst()
        return FrameStats(avg, low, history.maxOf { it.second })
    }

    private fun removeFirst() {
        total -= times[first]
        first = (first + 1) % times.size
        count--
    }
}
