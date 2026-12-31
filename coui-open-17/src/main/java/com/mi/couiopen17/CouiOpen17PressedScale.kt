package com.mi.couiopen17

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/** Normal (non-enlarging) COUIPressAnimatorUnit, shared by the toolbar, search and floating menu. */
internal fun couiOpen17PressedScale(widthPx: Float, heightPx: Float, density: Float = 1f): Float {
    if (min(widthPx, heightPx) <= 0f || density <= 0f) return 1f

    // TouchAnimatorParamProvider.dp2px rounds the side to the nearest even pixel on ties.
    // Do this before squaring. The separate hand-up response uses unrounded dimensions.
    val minArea = round(20f * density).let { it * it }
    val maxArea = round(150f * density).let { it * it }
    if (maxArea <= minArea) return 1f
    fun ease(fraction: Float): Float {
        // PressCalc's cubic (0,0,0,1) has x(t) = t³.
        val t = fraction.coerceIn(0f, 1f).pow(1f / 3f)
        return t * t * (3f - 2f * t)
    }
    val scale = .85f + .12f * ease((widthPx * heightPx - minArea) / (maxArea - minArea))
    val ratio = max(widthPx, heightPx) / min(widthPx, heightPx)
    if (ratio <= 2f) return scale
    // Only the area channel ends at .97. PressPhysicsEngine blends before its final clamp.
    val elongation = .85f + .15f * ease((ratio - 2f) / 13f)
    return (scale + elongation) * .5f
}
