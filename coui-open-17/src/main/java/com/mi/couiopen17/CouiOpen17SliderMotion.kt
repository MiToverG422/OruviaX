package com.mi.couiopen17

import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs

// The public callback reports discrete values, while the stock seek bar paints
// a continuous scale. In continuous mode one physical pixel is the smallest step.
internal fun needsSliderCatchUp(from: Float, to: Float, steps: Int, widthPx: Float): Boolean {
    val interval = if (steps > 0) 1f / (steps + 1) else 1f / widthPx.coerceAtLeast(1f)
    // Adjacent values such as .55f and .5f can round just past a .05f interval.
    return abs(to - from) > interval + 1e-7f
}

/** .301 PhysicsAnimationHandler and World.solve. The physics clock advances
 * one display period per frame. Linear damping acts before displacement. */
internal class SliderFling private constructor(
    start: Float,
    private var velocity: Float,
    private val widthPx: Float,
    private val period: Float,
) {
    var fraction = start
        private set

    fun advance(): Boolean {
        velocity *= 1f / (1f + 15f * period)
        fraction = (fraction + velocity * period / widthPx).coerceIn(0f, 1f)
        // COUISeekBarAdvanced clamps the ordinary slider at both ends. Once
        // the edge is reached no more user progress changes are possible.
        return fraction == 0f || fraction == 1f || abs(velocity) < .1f
    }

    companion object {
        fun start(start: Float, velocityPx: Float, widthPx: Float, rtl: Boolean, refreshHz: Float): SliderFling? {
            if (start !in 0f..1f || !widthPx.isFinite() || widthPx <= 0f ||
                !velocityPx.isFinite() || abs(velocityPx) < 100f) return null
            val velocity = (if (rtl) -velocityPx else velocityPx).coerceIn(-8000f, 8000f)
            if ((start == 0f && velocity < 0f) || (start == 1f && velocity > 0f)) return null
            val rate = if (refreshHz.isFinite() && refreshHz > 0f) refreshHz else 120f
            return SliderFling(start, velocity, widthPx, 1f / rate)
        }
    }
}

/** One short follow-hand spring on a distant grab. Once it catches up, further
 * MOVE events write the drawing position directly until this gesture ends. */
internal class CouiOpen17SliderMotion(initialFraction: Float) {
    var fraction by mutableFloatStateOf(initialFraction)
        private set
    private var dragging = false
    private var catchingUp = false
    private var destination = initialFraction
    private var fling: FlingFrame? = null
    private val animation = SpringAnimation(FloatValueHolder(initialFraction)).apply {
        spring = SpringForce(initialFraction)
        addUpdateListener { _, value, _ -> fraction = value.coerceIn(0f, 1f) }
        addEndListener { _, canceled, _, _ -> if (!canceled) catchingUp = false }
    }

    fun updateModel(value: Float) {
        if (dragging || destination == value) return
        // A reset or a replacement value wins over any pending gesture.
        stopFling(commit = false)
        destination = value
        if (!animation.isRunning) {
            animation.minimumVisibleChange = .001f
            animation.setStartValue(fraction)
        }
        animation.spring.stiffness = 322f
        animation.spring.dampingRatio = .96f
        animation.animateToFinalPosition(value)
    }

    fun move(target: Float, steps: Int, widthPx: Float) {
        if (!dragging) {
            animation.cancel()
            dragging = true
            catchingUp = needsSliderCatchUp(fraction, target, steps, widthPx)
            if (catchingUp) {
                animation.minimumVisibleChange = 1f / widthPx.coerceAtLeast(1f)
                animation.spring.stiffness = 1754.5963f // response .15 s
                animation.spring.dampingRatio = 1f
                animation.setStartValue(fraction)
                animation.setStartVelocity(0f)
            }
        }
        destination = target
        if (catchingUp) animation.animateToFinalPosition(target) else fraction = target
    }

    fun release(finalFraction: Float?) {
        if (!dragging) return
        animation.cancel()
        dragging = false
        catchingUp = false
        // UP can precede the first spring tick. On cancellation the model
        // remains authoritative and no value is inferred from the last event.
        if (finalFraction != null) fraction = finalFraction
        destination = fraction
    }

    fun startFling(path: SliderFling, domain: SliderDomain, change: (Float) -> Unit, finish: () -> Unit) {
        release(path.fraction)
        val frame = FlingFrame(path, domain, change, finish)
        fling = frame
        frame.clock.postFrameCallback(frame)
    }

    fun stopFling(commit: Boolean = true) {
        val frame = fling ?: return
        fling = null
        frame.clock.removeFrameCallback(frame)
        fraction = destination
        if (commit) frame.finish()
    }

    private inner class FlingFrame(
        val path: SliderFling,
        val domain: SliderDomain,
        val change: (Float) -> Unit,
        val finish: () -> Unit,
    ) : Choreographer.FrameCallback {
        val clock: Choreographer = Choreographer.getInstance()
        private var delivered = domain.sample(path.fraction)

        override fun doFrame(frameTimeNanos: Long) {
            if (fling !== this) return
            val done = path.advance()
            fraction = path.fraction
            val next = domain.sample(fraction)
            if (next != delivered) {
                destination = domain.fraction(next)
                delivered = next
                change(next)
            }
            if (fling !== this) return
            if (done) stopFling() else clock.postFrameCallback(this)
        }
    }

    fun dispose() {
        stopFling(commit = false)
        animation.cancel()
    }
}
