package com.mi.couiopen17

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** All integers in [valueRange] are stops, including the two endpoints.
 * Use [CouiOpen17SettingsSlider] for continuous travel or a dense numeric range. */
@Composable
fun CouiOpen17SectionSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: IntRange = 0..2,
    onValueChangeFinished: (() -> Unit)? = null,
    haptics: Boolean = true,
) {
    val intervals = valueRange.last.toLong() - valueRange.first
    require(intervals in 1L..Int.MAX_VALUE.toLong()) { "The slider needs at least two distinct stops" }
    val host = LocalView.current
    CouiOpen17SliderControl(
        value = value.coerceIn(valueRange).toFloat(),
        onValueChange = {
            val next = it.roundToInt().coerceIn(valueRange)
            if (haptics) host.sectionTick(next == valueRange.first || next == valueRange.last)
            onValueChange(next)
        },
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
        steps = intervals.toInt() - 1,
        onValueChangeFinished = onValueChangeFinished,
        sectioned = true,
    )
}

private fun View.sectionTick(endpoint: Boolean) {
    val handled = if (endpoint) performHapticFeedback(306)
        else performHapticFeedback(308) || performHapticFeedback(302)
    if (!handled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

internal fun DrawScope.drawSectionMarks(
    axis: SliderAxis, intervals: Int, fraction: Float, thumbRadius: Float, enabled: Boolean, dark: Boolean,
) {
    val radius = 3.dp.roundToPx().toFloat()
    if (axis.length / intervals < 2 * radius) return
    val active = when {
        enabled -> Color.White
        dark -> Color(0x29FFFFFF)
        else -> Color(0x8AFFFFFF)
    }
    val inactive = when {
        !dark -> Color(0x42000000)
        enabled -> Color(0x4DFFFFFF)
        else -> Color(0x29FFFFFF)
    }
    val thumb = axis.x(fraction)
    for (index in 0..intervals) {
        val stop = index.toFloat() / intervals
        val x = axis.x(stop)
        // A fully covered dot must not show through the translucent pressed thumb.
        if (abs(x - thumb) + radius <= thumbRadius) continue
        drawCircle(if (stop <= fraction) active else inactive, radius, Offset(x, center.y))
    }
}

/** Touch coordinates are logical fractions on the capped track. The section
 * starts at the nearest marked point, then moves only after a whole interval.
 * A reversal establishes the last selected stop as the new origin. */
internal class SectionSliderDrag(down: Float, private val intervals: Int, val widthPx: Float) {
    private val pitch = widthPx / intervals
    private var origin = (down * intervals).roundToInt()
    private var direction = 0
    var pointer = down
        private set
    var index = origin
        private set
    val target get() = index.toFloat() / intervals

    fun move(position: Float) {
        val travel = (position - pointer) * widthPx
        if (abs(travel) > .5f) {
            val next = travel.sign.toInt()
            if (direction == -next) origin = index
            direction = next
        }
        pointer = position
        val delta = pointer * widthPx - origin * pitch
        val crossed = ((delta + delta.sign * .1f) / pitch).toInt()
        index = (origin + crossed).coerceIn(0, intervals)
    }

    fun visual(anchor: Float) = .6f * pointer + .4f * anchor

    fun finish(position: Float, crossing: Boolean): Float {
        val steps = position * intervals
        val selected = if (crossing) steps.roundToInt() else index + (steps - index).toInt()
        return selected.coerceIn(0, intervals).toFloat() / intervals
    }
}

/** The finger supplies 60% of the displayed progress, while the anchor travels
 * between discrete stops. Only the anchor animates on crossing a section. */
internal class SectionSliderMotion(initial: Float, private val intervals: Int) {
    var fraction by mutableFloatStateOf(initial)
        private set
    private var model = initial
    private var gesture: SectionSliderDrag? = null
    private var anchor = initial
    private var animator: ValueAnimator? = null
    private val curve = PathInterpolator(0f, 0f, .25f, 1f)

    fun updateModel(value: Float) {
        if (model == value) return
        model = value
        if (gesture == null) travel(value, 200L)
    }

    fun drag(down: Float, position: Float, widthPx: Float): Float {
        val current = gesture ?: SectionSliderDrag(down, intervals, widthPx).also {
            stopAnimation()
            gesture = it
            anchor = it.target
        }
        val before = current.index
        current.move(position)
        if (before != current.index) travel(current.target, 100L)
        fraction = current.visual(anchor)
        return current.target
    }

    fun finish(position: Float) = gesture?.finish(position, animator?.isRunning == true) ?: position

    fun release(settled: Float?) {
        val current = gesture ?: return
        gesture = null
        val target = settled ?: model
        if (settled != null) model = settled
        val crossing = animator
        if (settled != null && crossing != null && crossing.isRunning) {
            // Let the current crossing finish before settling. A new press cancels both.
            crossing.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) settle(target, current.widthPx)
                }
            })
        } else settle(target, current.widthPx)
    }

    private fun settle(target: Float, widthPx: Float) {
        if (abs(target - fraction) * widthPx < .5f) {
            stopAnimation()
            fraction = target
        } else travel(target, 150L)
    }

    private fun travel(target: Float, durationMs: Long) {
        stopAnimation()
        val moving = gesture
        animator = ValueAnimator.ofFloat(if (moving == null) fraction else anchor, target).apply {
            duration = durationMs
            if (moving != null) interpolator = curve
            addUpdateListener {
                anchor = it.animatedValue as Float
                fraction = moving?.visual(anchor) ?: anchor
            }
            start()
        }
    }

    private fun stopAnimation() {
        val previous = animator
        animator = null
        previous?.cancel()
    }

    fun dispose() {
        gesture = null
        stopAnimation()
    }
}
