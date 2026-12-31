package com.mi.couiopen17

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt

/** COUISegmentButtonLayout.calculateChildrenWidths, including redistribution for long labels. */
internal fun segmentWidths(available: Int, preferred: List<Int>): List<Int> {
    val room = available.coerceAtLeast(0)
    val count = preferred.size
    val equal = room.toFloat() / count
    val widths = FloatArray(count)
    val sorted = preferred.indices.sortedBy { preferred[it] }
    if (preferred[sorted.last()] < equal) return List(count) { equal.roundToInt() }
    var left = room.toFloat()
    for ((rank, index) in sorted.withIndex()) {
        val share = left / (count - rank)
        widths[index] = min(preferred[index].toFloat(), share)
        left -= widths[index]
    }
    // Reserve the longest label's natural width. The rest share the surplus.
    if (left > 0 && count > 1) {
        for (rank in 0 until count - 1) widths[sorted[rank]] += left / (count - 1)
    }
    return widths.map { it.roundToInt() }
}

internal class SegmentGeometry(
    val size: IntSize,
    val inset: Int,
    val widths: List<Int>,
    val density: Float,
    rtl: Boolean,
) {
    val height = (size.height - 2 * inset).coerceAtLeast(0).toFloat()
    val threshold = (5f * density).toInt()
    private val starts = widths.runningFold(inset, Int::plus)
    val left = widths.indices.map { if (rtl) size.width - starts[it + 1] else starts[it] }

    fun center(i: Int) = left[i] + widths[i] / 2f

    fun indexAt(x: Float, dragging: Boolean): Int {
        val margin = if (dragging) threshold else 0
        return widths.indices.firstOrNull { x >= left[it] + margin && x <= left[it] + widths[it] - margin } ?: -1
    }
}

internal fun segmentPull(distance: Float, limit: Int): Float {
    if (limit <= 0) return 0f
    val travel = distance * .12f
    return travel * limit / (limit + abs(travel))
}

internal fun segmentWidthParam(from: Float, to: Float, base: Float, minimum: Float): Float {
    if (from <= 0f || to <= 0f) return base
    val fraction = abs(from - to) / max(from, to)
    return base - (base - minimum) * fraction * fraction
}

private val segmentPressCurve = CubicBezierEasing(0f, 0f, 0f, 1f)

// PressParams + PressCalc. The area endpoints are rounded physical lengths, not fixed px.
internal fun segmentPressScale(width: Float, height: Float, density: Float): Float {
    if (width <= 0f || height <= 0f) return 1f
    val small = round(20 * density)
    val large = round(150 * density)
    val progress = (width * height - small * small) / (large * large - small * small)
    val byArea = .85f + .12f * segmentPressCurve.transform(progress.coerceIn(0f, 1f))
    val aspect = max(width, height) / min(width, height)
    if (aspect <= 2f) return byArea
    val byAspect = .85f + .15f * segmentPressCurve.transform(((aspect - 2f) / 13f).coerceIn(0f, 1f))
    return (byArea + byAspect) * .5f
}

private class SegmentSpring(initial: Float, threshold: Float = 1f) {
    var value by mutableFloatStateOf(initial)
        private set
    private val animation = SpringAnimation(FloatValueHolder(initial)).apply {
        spring = SpringForce(initial)
        minimumVisibleChange = threshold
        addUpdateListener { _, position, _ -> value = position }
    }
    val running get() = animation.isRunning

    fun to(
        target: Float, response: Float, bounce: Float,
        velocity: Float? = null, lower: Float = -Float.MAX_VALUE, upper: Float = Float.MAX_VALUE,
    ) {
        val omega = 2 * PI / response
        animation.spring.stiffness = (omega * omega).toFloat()
        animation.spring.dampingRatio = 1f - bounce
        animation.setMinValue(lower)
        animation.setMaxValue(upper)
        if (!running) animation.setStartValue(value.coerceIn(lower, upper))
        if (velocity != null) animation.setStartVelocity(velocity)
        animation.animateToFinalPosition(target)
    }

    fun press(down: Boolean, w: Float, h: Float, density: Float) {
        val candy = max(w, h) > 2 * min(w, h)
        if (down) to(segmentPressScale(w, h, density), if (candy) .30f else .25f, 0f, 0f)
        else to(1f, .5f, if (candy) .5f else .6f)
    }

    fun cancel() = animation.cancel()
}

/** Separate springs let a drag retarget the indicator while the surface is still returning. */
internal class SegmentMotion(private val geometry: SegmentGeometry, initial: Int) {
    private val density = geometry.density
    private val track = CouiOpen17DialogButtonMotion(density, useFullBounce = true)
    private val press = SegmentSpring(1f, .0001f)
    private val label = geometry.widths.map { SegmentSpring(1f, .0001f) }
    private val indicator = SegmentSpring(1f, .0001f)
    private val width = SegmentSpring(geometry.widths[initial].toFloat())
    private val height = SegmentSpring(geometry.height)
    private val x = SegmentSpring(geometry.center(initial))
    private val pull = SegmentSpring(0f)
    private var current = initial
    private var lastCrossing = initial
    private var held = -1
    private var anchor = 0f
    private var reanchor = false
    private var dragging = false

    val scaleX get() = press.value + track.scaleX - 1f
    val scaleY get() = press.value + track.scaleY - 1f
    val translation get() = Offset(track.translationX, track.translationY)
    fun labelScale(i: Int) = label[i].value
    fun local(point: Offset) = buttonSpotlightPosition(point, geometry.size, translation, scaleX, scaleY)

    val bounds: Rect get() {
        val cx = x.value + pull.value
        val cy = geometry.size.height / 2f
        val halfWidth = width.value * indicator.value / 2
        val halfHeight = height.value * indicator.value / 2
        return Rect(
            max(geometry.inset.toFloat(), cx - halfWidth), cy - halfHeight,
            min(geometry.size.width - geometry.inset.toFloat(), cx + halfWidth), cy + halfHeight,
        )
    }

    fun select(index: Int) {
        if (index == current) return
        current = index
        val first = geometry.center(0)
        val last = geometry.center(geometry.widths.lastIndex)
        val target = geometry.widths[index].toFloat()
        val growing = target > width.value
        x.to(geometry.center(index), .4f, .1f, lower = min(first, last), upper = max(first, last))
        pull.to(0f, .6f, 0f)
        width.to(
            target, segmentWidthParam(width.value, target, .6f, .4f),
            if (growing) .5f else segmentWidthParam(width.value, target, .5f, .1f),
            velocity = 1000f, upper = if (growing) target + (7f * density).toInt() else Float.MAX_VALUE,
        )
        height.to(geometry.height, .6f, .5f, velocity = -500f, lower = .9f * geometry.height)
        reanchor = true
    }

    private fun hold(index: Int) {
        if (held == index) return
        if (held >= 0) label[held].press(false, geometry.widths[held].toFloat(), geometry.height, density)
        held = index
        if (held >= 0) label[held].press(true, geometry.widths[held].toFloat(), geometry.height, density)
    }

    fun down(point: Offset) {
        track.begin()
        press.press(true, geometry.size.width.toFloat(), geometry.size.height.toFloat(), density)
        val index = geometry.indexAt(point.x, false)
        lastCrossing = current
        hold(index)
        dragging = index == current || bounds.inflate(10f).contains(point)
        anchor = point.x
        reanchor = false
        if (dragging) indicator.press(true, width.value, height.value, density)
    }

    /** A gesture begun off the indicator remains a tap until UP. */
    fun move(point: Offset, delta: Offset): Int {
        track.drag(delta, geometry.size)
        val index = geometry.indexAt(point.x, dragging)
        if (!dragging) {
            if (index != held) hold(-1)
        } else if (index >= 0 && index != lastCrossing) {
            // Several MOVE events can arrive before the host applies its next
            // selection. Do not change the indicator until the model accepts it.
            lastCrossing = index
            hold(index)
            return index
        } else if (!x.running) {
            if (reanchor) {
                anchor = point.x
                reanchor = false
            }
            val outer = current == 0 || current == geometry.widths.lastIndex
            val limit = ((1f - indicator.value) * width.value / 2).toInt() + if (outer) 0 else geometry.threshold
            pull.to(segmentPull(point.x - anchor, limit), .6f, 0f)
        }
        return -1
    }

    fun targetOnUp(point: Offset) = geometry.indexAt(point.x, dragging).takeIf { it >= 0 && it != lastCrossing }

    fun release(velocity: Offset) {
        hold(-1)
        if (dragging) indicator.press(false, width.value, height.value, density)
        dragging = false
        press.press(false, geometry.size.width.toFloat(), geometry.size.height.toFloat(), density)
        pull.to(0f, .6f, 0f)
        track.release(geometry.size, velocity)
    }

    fun dispose() {
        track.dispose()
        label.forEach { it.cancel() }
        listOf(x, width, height, indicator, press, pull).forEach { it.cancel() }
    }
}
