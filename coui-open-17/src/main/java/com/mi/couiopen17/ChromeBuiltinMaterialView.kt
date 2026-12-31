// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsTopBarMaterialView.kt
package com.mi.couiopen17

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.SweepGradient
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.min
import kotlin.math.roundToInt

/** The page texture is drawn underneath. Unsampled surfaces use the panel color. */
@SuppressLint("NewApi")
internal class ChromeBuiltinMaterialView(
    context: Context,
    private val surface: ChromeSurface,
    darkTheme: Boolean,
    fallbackColor: Int,
    private val outlineEnabled: Boolean,
    private val materialProvided: Boolean,
    private val immersive: Boolean,
    private val density: Float,
    caustic: Boolean,
) : View(context) {
    private val floating = surface == ChromeSurface.FloatingBar
    private var darkTheme = darkTheme
    private var fallbackColor = fallbackColor
    private fun stroke(dark: Boolean): ChromeStroke = surface.stroke(dark, drawable = true, immersive = immersive)
    private var stroke = stroke(darkTheme)
    private val materialEdgeWidth get() = stroke.widthDp
    private val materialEdgeAlpha get() = stroke.alpha
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = materialEdgeWidth * density
    }
    private val edgeShader = if (outlineEnabled && Build.VERSION.SDK_INT >= 33) {
        runCatching { RuntimeShader(CouiOpen17ShadowEdgeShader) }.getOrNull()
    } else null

    init {
        setWillNotDraw(false)
        isForceDarkAllowed = false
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
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        background = ColorDrawable(Color.TRANSPARENT)
        if (caustic) {
            val shadow = chromeShadow(floating, darkTheme, density, search = surface == ChromeSurface.SearchCapsule)
            elevation = shadow.elevationPx
            val color = Color.argb(shadow.blackAlpha, 0, 0, 0)
            outlineAmbientShadowColor = color
            outlineSpotShadowColor = color
        } else {
            // The vendor 3a/3b heights require their light source. Android's fallback
            // changes only the spot color, keeping the platform ambient defaults.
            val fallback = chromeFallbackShadow(floating, density)
            elevation = fallback.elevationPx
            outlineSpotShadowColor = fallback.spotColor
        }
    }

    private val fullElevation = elevation
    private val ambient = outlineAmbientShadowColor
    private val spot = outlineSpotShadowColor
    private var visibilityFraction = 1f

    fun updateAppearance(darkTheme: Boolean, fallbackColor: Int, shadowProgress: Float = 1f, visibility: Float = 1f) {
        if (visibilityFraction != visibility) {
            fun fade(color: Int) = (color and 0x00ffffff) or ((Color.alpha(color) * visibility).toInt() shl 24)
            outlineAmbientShadowColor = fade(ambient)
            outlineSpotShadowColor = fade(spot)
            visibilityFraction = visibility
        }
        val target = fullElevation * shadowProgress
        if (elevation != target) elevation = target
        if (this.darkTheme == darkTheme && this.fallbackColor == fallbackColor) return
        this.darkTheme = darkTheme
        stroke = stroke(darkTheme)
        this.fallbackColor = fallbackColor
        updateShader()
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateShader()
        invalidateOutline()
    }

    private fun updateShader() {
        val shader = edgeShader ?: return
        if (width <= 0 || height <= 0) return
        if (surface.capsule) {
            shader.configureFloatingBarEdge(width.toFloat(), height.toFloat(), density, stroke)
        } else {
            shader.configureToolbarEdge(
                width.toFloat(), height.toFloat(), density, stroke,
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (!materialProvided) drawFallbackMaterial(canvas)
        if (!outlineEnabled) return
        if (canvas.isHardwareAccelerated && edgeShader != null) {
            edgePaint.shader = edgeShader
            canvas.drawPaint(edgePaint)
        } else {
            drawFallbackEdge(canvas)
        }
    }

    private fun drawFallbackMaterial(canvas: Canvas) {
        val radius = min(width, height) / 2f
        fallbackPaint.color = fallbackColor
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, fallbackPaint)
    }

    private fun drawFallbackEdge(canvas: Canvas) {
        fallbackEdgePaint.strokeWidth = materialEdgeWidth * density
        val radius = min(width, height) / 2f - fallbackEdgePaint.strokeWidth / 2f
        val strong = Color.argb((255 * materialEdgeAlpha).roundToInt(), 255, 255, 255)
        val soft = when {
            !floating -> Color.argb((255 * materialEdgeAlpha * .15f).roundToInt(), 255, 255, 255)
            darkTheme -> 0x0AFFFFFF
            else -> 0x24000000
        }
        fallbackEdgePaint.shader = SweepGradient(
            width / 2f,
            height / 2f,
            intArrayOf(soft, strong, Color.TRANSPARENT, soft, strong, soft),
            floatArrayOf(0f, 0.13f, 0.38f, 0.62f, 0.83f, 1f),
        )
        val inset = fallbackEdgePaint.strokeWidth / 2f
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, fallbackEdgePaint)
        fallbackEdgePaint.shader = null
    }
}
