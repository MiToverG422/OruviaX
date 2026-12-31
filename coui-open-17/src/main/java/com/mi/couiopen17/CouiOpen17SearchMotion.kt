// Search capsule behavior adapted from ONextBox FeatureSearch and ColorOsSearchSurface.
package com.mi.couiopen17

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** COUISearchBar.remapShadowProgress applies to the first offset above half
 * and to the width spring when editing starts from an expanded header. */
internal fun searchShadowProgress(scroll: Float, edit: Float, firstLift: Boolean = false): Float {
    if (scroll > .5f && !firstLift) return scroll.coerceAtMost(1f)
    val progress = if (scroll > .5f) scroll else edit
    return ((progress.coerceIn(0f, 1f) - .8f) / (1f - .8f)).coerceAtLeast(0f)
}

/** Smoothstep in the displayed header position. Zero slope at both ends avoids
 * a kick when the header pins or the short list springs back to rest. */
internal fun searchBlurRadiusPx(offsetPx: Float, travelPx: Int): Float {
    val t = if (travelPx > 0) (-offsetPx / travelPx).coerceIn(0f, 1f) else 0f
    return BottomBarBlurPx * (1f - t) * (1f - t) * (1f + 2f * t)
}

/** COUIResponsiveUtils uses the measured width and the window's height. */
internal fun searchInsetDp(widthDp: Float, heightDp: Float): Int = when {
    widthDp < 600f -> 16
    widthDp < 840f || heightDp < 480f -> 24
    heightDp >= 900f && heightDp > widthDp && widthDp < 960f -> 24
    else -> 40
}

internal fun springStiffness(response: Float) = (2 * PI / response).pow(2).toFloat()

/** StateChangedTo{Edit,Normal}Params. The button can finish before the field. */
internal fun searchStateSpring(low: Boolean, closingButton: Boolean = false): SpringSpec<Float> {
    val response = when {
        !low -> .5f
        closingButton -> .2f
        else -> .45f
    }
    val bounce = when {
        !low -> .25f
        closingButton -> 0f
        else -> .2f
    }
    // COUISearchBar animates 0..1000 with a 0.001 minimum visible change.
    return spring(1f - bounce, springStiffness(response), visibilityThreshold = .000001f)
}

internal class SearchMotion(private val density: Float) {
    private val drag = CouiOpen17DialogButtonMotion(density, useFullBounce = true)
    private var press by mutableFloatStateOf(1f)
    private var elongated = false
    private val animation = SpringAnimation(FloatValueHolder(1f)).apply {
        minimumVisibleChange = .0001f
        spring = SpringForce(1f)
        addUpdateListener { _, value, _ -> press = value }
    }
    // COUITouchMotionAnimator.Collector adds scale deviations about unity.
    val scaleX get() = drag.scaleX + press - 1f
    val scaleY get() = drag.scaleY + press - 1f
    val x get() = drag.translationX
    val y get() = drag.translationY

    fun local(position: Offset, size: IntSize) =
        couiOpen17TopBarLocalPosition(position, size, scaleX, scaleY, x, y)

    fun down(size: IntSize) {
        drag.begin()
        elongated = max(size.width, size.height) > 2 * min(size.width, size.height)
        animation.minimumVisibleChange = .001f
        animation.spring.stiffness = springStiffness(if (elongated) .3f else .25f)
        animation.spring.dampingRatio = 1f
        animation.setStartVelocity(0f)
        animation.animateToFinalPosition(couiOpen17PressedScale(size.width.toFloat(), size.height.toFloat(), density))
    }

    fun move(delta: Offset, size: IntSize) = drag.drag(delta, size)

    fun up(size: IntSize, velocity: Offset) {
        drag.release(size, velocity)
        animation.minimumVisibleChange = .0001f
        animation.spring.stiffness = springStiffness(.5f)
        animation.spring.dampingRatio = if (elongated) .5f else .4f
        animation.animateToFinalPosition(1f)
    }

    fun dispose() {
        drag.dispose()
        animation.cancel()
    }
}
