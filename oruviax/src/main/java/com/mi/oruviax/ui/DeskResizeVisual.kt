package com.mi.oruviax.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.roundToInt

// SmoothRoundedManager V2 maps radii when switching between ordinary arcs
// and the weight-3 contour. The radius spring then runs in the new profile.
private val roundDp = intArrayOf(4, 8, 12, 16, 20, 24, 28, 32)
private val smoothDp = intArrayOf(5, 11, 17, 23, 28, 34, 39, 45)

internal fun deskSwitchRadius(radius: Float, density: Float, toSmooth: Boolean): Float {
    val from = if (toSmooth) roundDp else smoothDp
    val to = if (toSmooth) smoothDp else roundDp
    fun px(dp: Int) = (dp * density).roundToInt().toFloat()
    val i = (1..from.lastIndex).firstOrNull { radius <= px(from[it]) } ?: from.lastIndex
    val lower = px(from[i - 1])
    val t = ((radius - lower) / (px(from[i]) - lower)).coerceIn(0f, 1f)
    return px(to[i - 1]) + (px(to[i]) - px(to[i - 1])) * t
}

internal val DeskContour.gripSweep get() = when (this) {
    DeskContour.Round -> 50f
    DeskContour.Oval -> 70f
    DeskContour.Smooth -> 90f
}

internal fun DeskStyle.gripRadius(item: DeskItem, plate: Float, density: Float): Float {
    if (corner == 2) return plate
    if (corner == 1 && item.smallFolder) return plate + density.roundToInt()
    val dp = if (item.w == 2 && item.h == 2) 18 else 16
    return (dp * density).roundToInt() * iconDp / 56f
}

internal data class DeskPlateFrame(
    val extent: Offset, val radius: Float, val sweep: Float,
    val from: Offset, val to: Offset, val blend: Float, val changing: Boolean,
)

internal class DeskResizeVisual(
    private val grid: DeskMetrics, private val style: DeskStyle, private val density: Float, initial: DeskItem,
) {
    private fun radius(item: DeskItem) = when {
        style.corner == 1 && item.smallFolder -> grid.side * .31f
        style.corner == 2 && item.smallFolder -> maxOf(grid.side, 56f * density) * .5f
        else -> style.radiusFor(item.w, item.h) * density
    }
    private var profile = style.contourFor(initial.w, initial.h)
    private var from = grid.extent(initial)
    private var to = from
    private var startLength = from.getDistance()
    private var startSweep = profile.gripSweep
    private val radius = DeskSpring(Offset(radius(initial), 0f))
    private val blend = DeskSpring(Offset(255f, 0f))
    var frame by mutableStateOf(DeskPlateFrame(to, radius.value.x, startSweep, from, to, 1f, false))
        private set

    fun step(item: DeskItem, extent: Offset, dt: Float) {
        val target = grid.extent(item)
        if (target != to) {
            val next = style.contourFor(item.w, item.h)
            if (style.corner == 2 && profile != next) {
                radius.snap(Offset(deskSwitchRadius(radius.value.x, density, next == DeskContour.Smooth), 0f))
            }
            startLength = frame.extent.getDistance()
            startSweep = frame.sweep
            profile = next
            from = to
            to = target
            blend.snap(Offset.Zero)
        }
        val goal = Offset(radius(item), 0f)
        if (dt <= 0f) {
            radius.snap(goal)
            blend.snap(Offset(255f, 0f))
        } else {
            radius.advance(goal, dt, .35f, .2f, resize = true)
            // BubbleTextView switches the two drawable alphas independently
            // of the width and height. Use its 0..255 visibility threshold.
            blend.advance(Offset(255f, 0f), dt, .45f, 0f, resize = true)
        }
        val difference = to.getDistance() - startLength
        val progress = if (extent == to) 1f else if (abs(difference) < .1f) 0f
            else ((extent.getDistance() - startLength) / difference).coerceIn(0f, 1f)
        val sweep = startSweep + (profile.gripSweep - startSweep) * progress
        val alpha = blend.value.x / 255f
        frame = DeskPlateFrame(extent, radius.value.x, sweep, from, to, alpha,
            extent != to || radius.value != goal || alpha < 1f)
    }
}
