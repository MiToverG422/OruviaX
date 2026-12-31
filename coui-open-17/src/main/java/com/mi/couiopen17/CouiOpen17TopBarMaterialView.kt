// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsTopBarMaterialView.kt
package com.mi.couiopen17

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RuntimeShader
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.max
import kotlin.math.min

@SuppressLint("NewApi")
internal fun RuntimeShader.configureToolbarEdge(
    width: Float,
    height: Float,
    density: Float,
    stroke: ChromeStroke,
) {
    setFloatUniform("u_edge", 1f)
    setFloatUniform("u_shadow", 1f)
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
            2f,
            1f,
        ),
    )

    val densityScale = max(1f, density) * 0.34f
    val normalizedWidth = max(1f, width) / densityScale
    val normalizedHeight = max(1f, height) / densityScale
    val lineScale = stroke.widthDp * density / 8f
    fun segment(length: Float) = length * lineScale
    val nearStart = segment(2f)
    val nearEnd = nearStart + segment(6f)
    val farStart = segment(2f)
    val farEnd = farStart + segment(3f)
    val nearFade = mapCouiOpen17EdgeFade(
        start = .06f,
        extent = 0.4f,
        normalizedWidth = normalizedWidth,
        normalizedHeight = normalizedHeight,
        styleWidth = 160f,
        styleHeight = 160f,
    )
    val farFade = mapCouiOpen17EdgeFade(
        start = .01f,
        extent = .28f,
        normalizedWidth = normalizedWidth,
        normalizedHeight = normalizedHeight,
        styleWidth = 160f,
        styleHeight = 160f,
    )
    val edgeAlpha = stroke.alpha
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
            0.7f * edgeAlpha,
            edgeAlpha,
            nearFade.first,
            nearFade.second,
            farFade.first,
            farFade.second,
            0f,
            4f,
            0.8f,
        ),
    )
    setFloatUniform(
        "u_shadowArray",
        floatArrayOf(
            1f, 1f, 1f,
            .4f * stroke.fadeIn,
            0f, 0f,
            140f * stroke.fadeScale * densityScale,
            0f,
            20f * densityScale,
            1f + 64f / normalizedWidth,
            1f + 56f / normalizedHeight,
            4f, .9f,
            20f * stroke.fadeScale * densityScale,
            4f, .7f,
        ),
    )
}

/** This layer sits between the floating menu's material and its icons. */
internal class CouiOpen17TopBarSpotlightView(
    context: Context,
    darkTheme: Boolean,
    style: CouiOpen17SpotlightRenderer.Style = CouiOpen17SpotlightRenderer.Style.TopBarButton,
) : View(context) {
    val spotlight = CouiOpen17SpotlightRenderer(
        host = this,
        style = style,
        darkTheme = darkTheme,
    )

    init {
        setWillNotDraw(false)
        background = null
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(
                    0,
                    0,
                    view.width,
                    view.height,
                    min(view.width, view.height) / 2f,
                )
            }
        }
    }

    fun updateAppearance(darkTheme: Boolean) {
        spotlight.updateAppearance(darkTheme = darkTheme)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        spotlight.onSizeChanged(width, height)
        invalidateOutline()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        spotlight.draw(canvas)
    }

    override fun onDetachedFromWindow() {
        spotlight.cancel()
        super.onDetachedFromWindow()
    }
}

internal fun mapCouiOpen17EdgeFade(
    start: Float,
    extent: Float,
    normalizedWidth: Float,
    normalizedHeight: Float,
    styleWidth: Float = 160f,
    styleHeight: Float = 160f,
): Pair<Float, Float> {
    val stylePerimeter = (styleWidth + styleHeight) * 2f
    val actualPerimeter = (normalizedWidth + normalizedHeight) * 2f
    val total = start + extent
    val stylePosition = total * stylePerimeter
    val mappedStart: Float
    val mappedExtent: Float
    if (stylePosition > styleWidth) {
        val styleExtent = extent * stylePerimeter
        mappedStart = ((stylePosition - styleWidth) + normalizedWidth - styleExtent) /
            actualPerimeter
        mappedExtent = styleExtent / actualPerimeter
    } else if (total <= 0f) {
        mappedStart = start
        mappedExtent = extent
    } else {
        val remaining = styleWidth - stylePosition
        val mappedTotal = (normalizedWidth - remaining) / actualPerimeter
        mappedStart = start * mappedTotal / total
        mappedExtent = extent * mappedTotal / total
    }
    return mappedStart to (mappedStart + mappedExtent)
}
