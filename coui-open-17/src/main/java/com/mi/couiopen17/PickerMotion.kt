package com.mi.couiopen17

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

internal class PickerRange(val bounds: IntRange, circular: Boolean, rows: Int) {
    private val count = bounds.last.toLong() - bounds.first + 1
    private val wrap = circular && count > rows

    init { require(!bounds.isEmpty()) { "The picker needs at least one value" } }

    fun offset(value: Int, steps: Int): Int? {
        val next = value.toLong() + steps
        if (next in bounds.first.toLong()..bounds.last.toLong()) return next.toInt()
        if (!wrap) return null
        return (bounds.first + Math.floorMod(next - bounds.first, count)).toInt()
    }
}

private val StepEasing = CubicBezierEasing(0f, .23f, .1f, 1f)
private val SettleEasing = CubicBezierEasing(0f, 0f, .4f, 1f)
private val DecelerationRate = ln(.78) / ln(.9)

internal data class PickerFling(val distance: Int, val millis: Int)

/** Settings .301 COUINumberPicker quantizes the spline before its final 300 ms correction. */
internal fun pickerFling(
    velocityY: Float, density: Float, friction: Float, step: Int, residual: Int, lastMove: Int,
): PickerFling? {
    val raw = velocityY.toInt().coerceIn(-5000, 5000)
    if (abs(raw) <= 750 || step <= 0) return null
    val velocity = (raw * 1.6f).toInt()
    val coefficient = density * 160f * 386.0878f * .84f * friction
    val logVelocity = ln((abs(velocity) * .35f / coefficient).toDouble())
    val distance = coefficient * exp(DecelerationRate * logVelocity / (DecelerationRate - 1))
    val duration = (exp(logVelocity / (DecelerationRate - 1)) * 1000).toInt()
    val whole = if (distance > step) distance - distance % step else distance % step
    val adjusted = whole + lastMove
    val shift = if (velocity < 0) -(adjusted + (residual - lastMove) % step)
        else adjusted - (residual + lastMove) % step
    return PickerFling(shift.toInt(), (duration * 1.5f).toInt())
}

internal fun pickerCorrection(residual: Int, step: Int): Int = when {
    residual > step / 2f -> step - residual
    residual < -step / 2f -> -step - residual
    else -> -residual
}

/** One moving column, also used for each independent part of a date. */
internal class PickerWheel(
    initial: Int,
    val range: PickerRange,
    val step: Int,
    private val scope: CoroutineScope,
    private val change: (Int) -> Unit,
) {
    var value by mutableIntStateOf(initial)
        private set
    var residual by mutableIntStateOf(0)
        private set
    private var motion: Job? = null
    private var stepTarget: Int? = null
    private var disposed = false

    fun dispose() {
        disposed = true
        interrupt()
    }

    fun interrupt(): Boolean {
        val running = motion?.isActive == true
        motion?.cancel()
        stepTarget = null
        return running
    }

    fun sync(newValue: Int) {
        if (newValue != value) {
            interrupt()
            value = newValue
            residual = 0
        }
    }

    fun select(target: Int): Boolean {
        val next = target.coerceIn(range.bounds)
        if (value == next) return false
        sync(next)
        change(next)
        return true
    }

    fun move(delta: Int) {
        var offset = residual + delta
        while (offset != 0) {
            val direction = if (offset < 0) 1 else -1
            val next = range.offset(value, direction)
            if (next == null) {
                offset = 0
                break
            }
            if (abs(offset) <= step * .95f) break
            value = next
            offset += direction * step
            change(next)
        }
        residual = offset
    }

    private suspend fun slide(distance: Int, duration: Int, settling: Boolean = false) {
        if (distance == 0) return
        var previous = 0
        animate(0f, distance.toFloat(), animationSpec = tween(duration,
            easing = if (settling) SettleEasing else StepEasing)) { position, _ ->
            val y = position.roundToInt()
            move(y - previous)
            previous = y
        }
    }

    fun nudge(direction: Int): Boolean {
        if (disposed) return false
        // A date wheel may repeat every 100 ms. Finish its previous 300 ms
        // step before starting the next one, as changeValueByOne does.
        val previous = stepTarget
        interrupt()
        if (previous != null) {
            residual = 0
            if (value != previous) {
                value = previous
                change(previous)
            }
        }
        stepTarget = range.offset(value, direction) ?: return false
        motion = scope.launch { slide(-direction * step - residual, 300) }
        return true
    }

    fun settle(fling: PickerFling? = null, cancelled: Boolean = false) {
        if (disposed) return
        interrupt()
        motion = scope.launch {
            if (fling != null) slide(fling.distance, fling.millis)
            slide(if (cancelled) -residual else pickerCorrection(residual, step), 300, settling = true)
        }
    }
}
