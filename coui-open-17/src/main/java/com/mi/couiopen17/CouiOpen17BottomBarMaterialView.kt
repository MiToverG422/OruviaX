// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsBottomBarMaterialView.kt
package com.mi.couiopen17

import android.annotation.SuppressLint
import android.graphics.RuntimeShader
import kotlin.math.max
import kotlin.math.min

@SuppressLint("NewApi")
internal fun RuntimeShader.configureFloatingBarEdge(
    width: Float,
    height: Float,
    density: Float,
    stroke: ChromeStroke,
) {
    val radius = min(width, height) / 2f
    setFloatUniform(
        "u_commonArray",
        floatArrayOf(
            width,
            height,
            0f,
            0f,
            width,
            height,
            radius,
            radius,
            radius,
            radius,
            1f,
            1f,
        ),
    )

    // BaseBottomFloatingMenuView's drawable ShadowEdge fallback uses CAPSULE_12.
    val densityScale = max(1f, density) * 0.34f
    val normalizedWidth = max(1f, width) / densityScale
    val normalizedHeight = max(1f, height) / densityScale
    val lineScale = (stroke.widthDp * density) / 8f
    fun segment(length: Float) = length * lineScale
    val nearStart = segment(2f)
    val nearEnd = nearStart + segment(6f)
    val farStart = segment(2f)
    val farEnd = farStart + segment(3f)
    val nearFade = mapCouiOpen17EdgeFade(
        start = 0.2f,
        extent = 0.4f,
        normalizedWidth = normalizedWidth,
        normalizedHeight = normalizedHeight,
        styleWidth = 400f,
        styleHeight = 100f,
    )
    val farFade = mapCouiOpen17EdgeFade(
        start = 0.15f,
        extent = 0.35f,
        normalizedWidth = normalizedWidth,
        normalizedHeight = normalizedHeight,
        styleWidth = 400f,
        styleHeight = 100f,
    )
    setFloatUniform(
        "u_edgeArray",
        floatArrayOf(
            1f,
            1f,
            1f,
            nearStart,
            nearEnd,
            farStart,
            farEnd,
            0.7f * stroke.alpha,
            stroke.alpha,
            nearFade.first,
            nearFade.second,
            farFade.first,
            farFade.second,
            0f,
            4f,
            0.8f,
        ),
    )
    // InnerShadowStyleMapper SHADOW_STYLE_0, reference size 400 x 100.
    setFloatUniform("u_shadow", 1f)
    setFloatUniform("u_shadowArray", floatArrayOf(
        1f, 1f, 1f,
        stroke.fadeIn, 0f, 0f,
        120f * stroke.fadeScale * densityScale, 0f, 20f * densityScale,
        1f + 120f / normalizedWidth, 1f + 15f / normalizedHeight,
        4f, .9f, 20f * stroke.fadeScale * densityScale, 4f, .7f,
    ))
    setFloatUniform("u_edge", 1f)
}
