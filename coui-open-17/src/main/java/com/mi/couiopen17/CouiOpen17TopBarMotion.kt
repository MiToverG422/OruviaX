// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsTopBarMotion.kt
package com.mi.couiopen17

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

internal class CouiOpen17TopBarMotion(private val density: Float) {
    private val drag = CouiOpen17DialogButtonMotion(density, useFullBounce = true)
    private val press = TopBarSpring(1f)
    private val mask = TopBarSpring(0f)

    // TouchMotionCollector adds each unit's deviation from the resting scale.
    val scaleX get() = press.value + (drag.scaleX - 1f)
    val scaleY get() = press.value + (drag.scaleY - 1f)
    val translationX get() = drag.translationX
    val translationY get() = drag.translationY
    val maskProgress get() = mask.value.coerceIn(0f, 1f)

    fun begin(size: IntSize) {
        drag.begin()
        val target = couiOpen17PressedScale(size.width.toFloat(), size.height.toFloat(), density)
        press.to(target, stiffness = 631.655f, damping = 1f, resetVelocity = true, threshold = .001f)
        mask.to(1f, stiffness = 438.649f, damping = 1f)
    }

    fun move(delta: Offset, size: IntSize) = drag.drag(delta, size)

    fun release(size: IntSize, velocity: Offset = Offset.Zero) {
        drag.release(size, velocity)
        press.to(1f, stiffness = 157.914f, damping = 0.4f)
        // Only the geometry bounces; the highlight must fade without a brightness spike.
        mask.to(0f, stiffness = 438.649f, damping = 1f, resetVelocity = true)
    }

    fun localPosition(position: Offset, size: IntSize): Offset = couiOpen17TopBarLocalPosition(
        position, size, scaleX, scaleY, translationX, translationY,
    )

    fun dispose() {
        drag.dispose()
        press.cancel()
        mask.cancel()
    }
}

internal fun couiOpen17TopBarLocalPosition(
    position: Offset,
    size: IntSize,
    scaleX: Float,
    scaleY: Float,
    translationX: Float,
    translationY: Float,
): Offset {
    val center = Offset(size.width / 2f, size.height / 2f)
    return Offset(
        center.x + (position.x - center.x - translationX) / scaleX.coerceAtLeast(.001f),
        center.y + (position.y - center.y - translationY) / scaleY.coerceAtLeast(.001f),
    )
}

private class TopBarSpring(initial: Float) {
    var value by mutableFloatStateOf(initial)
        private set
    private val animation = SpringAnimation(FloatValueHolder(initial)).apply {
        minimumVisibleChange = .0001f
        spring = SpringForce(initial)
        addUpdateListener { _, position, _ -> value = position }
    }

    fun to(target: Float, stiffness: Float, damping: Float, resetVelocity: Boolean = false, threshold: Float = .0001f) {
        animation.minimumVisibleChange = threshold
        if (resetVelocity) {
            animation.cancel()
            animation.setStartValue(value)
            animation.setStartVelocity(0f)
        }
        animation.spring.stiffness = stiffness
        animation.spring.dampingRatio = damping
        animation.animateToFinalPosition(target)
    }

    fun cancel() = animation.cancel()
}
