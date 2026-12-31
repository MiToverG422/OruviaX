package com.mi.couiopen17

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlin.math.min
import androidx.compose.ui.graphics.RenderEffect as ComposeEffect

/** Physical-pixel presets from HWUI, independent of the density mapping in ShadowEdgeDrawable. */
internal class ChromeFrameworkEdge(
    private val floating: Boolean,
    private val density: Float,
    private val stroke: ChromeStroke,
) {
    private val shader = RuntimeShader(ChromeFrameworkEdgeShader)
    private var lastWidth = 0f
    private var lastHeight = 0f
    private var cached: ComposeEffect? = null

    fun effect(width: Float, height: Float): ComposeEffect? {
        if (width <= 0f || height <= 0f) return null
        if (lastWidth == width && lastHeight == height) return cached
        shader.configureChromeFrameworkEdge(width, height, density, floating, stroke)
        // RenderEffect snapshots uniforms. Rebuild for the visible width during collapse,
        // never for a scroll that only changes the underlying material.
        cached = RenderEffect.createRuntimeShaderEffect(shader, "material").asComposeRenderEffect()
        lastWidth = width
        lastHeight = height
        return cached
    }
}

internal fun chromeFrameworkLine(
    width: Float, height: Float, density: Float, floating: Boolean, stroke: ChromeStroke,
): FloatArray {
    val unit = stroke.widthDp * density / if (floating) 10f else 8f
    val near = if (floating) mapCouiOpen17EdgeFade(.2f, .35f, width, height, 400f, 100f)
        else mapCouiOpen17EdgeFade(.06f, .4f, width, height)
    val far = if (floating) mapCouiOpen17EdgeFade(.15f, .35f, width, height, 400f, 100f)
        else mapCouiOpen17EdgeFade(.01f, .28f, width, height)
    return floatArrayOf(
        1f, 1f, 1f,
        2f * unit, stroke.widthDp * density,
        2f * unit, (if (floating) 5f else 6f) * unit,
        .7f * stroke.alpha, stroke.alpha, near.first, near.second, far.first, far.second,
        0f, if (floating) 4f else 3f, .8f,
    )
}

internal fun chromeFrameworkInnerLight(width: Float, height: Float, floating: Boolean, stroke: ChromeStroke) =
    floatArrayOf(
        1f, 1f, 1f,
        (if (floating) .5f else .4f) * stroke.fadeIn, 0f, 0f,
        (if (floating) 120f else 140f) * stroke.fadeScale, 0f, 20f,
        1f + (if (floating) 120f else 64f) / width,
        1f + (if (floating) 15f else 56f) / height,
        4f, .9f, 20f * stroke.fadeScale, 4f, .7f,
    )

internal fun RuntimeShader.configureChromeFrameworkEdge(
    width: Float, height: Float, density: Float, floating: Boolean, stroke: ChromeStroke,
) {
    val radius = min(width, height) / 2f
    setFloatUniform("u_commonArray", floatArrayOf(
        width, height, 0f, 0f, width, height, radius, radius, radius, radius,
        if (floating) 1f else 2f, 1f,
    ))
    setFloatUniform("u_edge", 1f)
    setFloatUniform("u_shadow", 1f)
    setFloatUniform("u_edgeArray", chromeFrameworkLine(width, height, density, floating, stroke))
    setFloatUniform("u_shadowArray", chromeFrameworkInnerLight(width, height, floating, stroke))
}
