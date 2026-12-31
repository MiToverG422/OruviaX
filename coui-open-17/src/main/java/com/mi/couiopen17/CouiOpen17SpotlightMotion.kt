// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsSpotlightMotion.kt
package com.mi.couiopen17

internal fun couiOpen17SpotlightRadius(
    startRadius: Float,
    endRadius: Float,
    progress: Float,
    expandOnRelease: Boolean,
): Float {
    val fraction = progress.coerceIn(0f, 1f)
    // COUISpotLightEffect.setRadiusRange / setProgress, including short presses.
    val expansion = if (expandOnRelease) 1f - fraction else 0f
    return startRadius + (endRadius - startRadius) * fraction + endRadius * 2f * expansion
}

// The factory tests the bounding box, not just the pointer or the circle centre.
// A tangent light still counts as visible. All arguments are local pixels.
internal fun popupLightOutside(
    x: Float, y: Float, radius: Float, width: Float, height: Float,
): Boolean = x - radius > width || x + radius < 0f ||
    y - radius > height || y + radius < 0f
