// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsPopupMaterialView.kt
package com.mi.couiopen17

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline as AndroidOutline
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.max
import kotlin.math.roundToInt

/** Reuse the exact path between content, material, edge clipping and the one elevation caster. */
internal class PopupContour(
    val radius: Float,
    private val session: CouiOpen17RenderSession?,
    val profile: MaterialContour = MaterialContour.Menu,
) : Shape {
    private var bounds = Size.Zero
    private var cached = AndroidPath()
    private var fromNative = false

    fun path(width: Float, height: Float): AndroidPath {
        val native = profile != MaterialContour.ReducedMenu && session?.native == true
        if (bounds == Size(width, height) && fromNative == native) return cached
        bounds = Size(width, height)
        fromNative = false
        if (width <= 0f || height <= 0f) {
            cached = AndroidPath()
            return cached
        }
        val r = radius.coerceAtMost(minOf(width, height) * .5f)
        if (session != null && native) {
            val path = AndroidPath()
            if (addOplusSmoothRoundRect(path, RectF(0f, 0f, width, height), r, profile.weight)) {
                cached = path
                fromNative = true
                return path
            }
            session.fail(RenderCapability.PATH, "popup contour unavailable")
        }
        cached = AndroidPath().also { profile.addTo(it, RectF(0f, 0f, width, height), r) }
        return cached
    }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(path(size.width, size.height).asComposePath())
}

/** Captured before the first mutation, including when installation is only partially accepted. */
private class PopupNativeShadow(private val view: View, private val parent: ViewGroup? = null) {
    private val oldElevation = view.elevation
    private val oldAmbient = view.outlineAmbientShadowColor
    private val oldSpot = view.outlineSpotShadowColor
    private val oldClip = view.clipToOutline
    private val oldChildren = parent?.clipChildren ?: false
    private val oldPadding = parent?.clipToPadding ?: false
    private val api = Class.forName("com.oplus.view.OplusView")
    private val target = api.getConstructor(View::class.java).newInstance(view)
    private val light = api.getMethod("setOverrideLightSourceGeometry",
        Float::class.javaPrimitiveType, Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType, Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType)

    fun install(darkTheme: Boolean, density: Float): Boolean {
        val y = if (darkTheme) -1500f else -200f
        val radius = if (darkTheme) 12000f else 2000f
        fun px(value: Float) = (value * density).roundToInt().toFloat()
        light.invokeOplus(target, -1f, px(y), px(10000f), px(radius), 0f)
        val color = if (darkTheme) 0x96000000.toInt() else 0x30000000
        val elevation = px(if (darkTheme) 36f else 180f)
        view.clipToOutline = true
        view.outlineAmbientShadowColor = color
        view.outlineSpotShadowColor = color
        parent?.clipChildren = false
        parent?.clipToPadding = false
        view.elevation = elevation
        return view.clipToOutline && view.elevation == elevation &&
            view.outlineAmbientShadowColor == color && view.outlineSpotShadowColor == color
    }

    fun clear() {
        try {
            view.elevation = oldElevation
            view.clipToOutline = oldClip
            view.outlineAmbientShadowColor = oldAmbient
            view.outlineSpotShadowColor = oldSpot
            parent?.clipChildren = oldChildren
            parent?.clipToPadding = oldPadding
        } finally {
            light.invokeOplus(target, -1f, 0f, 0f, 0f, 0f)
        }
    }
}

/** A non-interactive elevation caster in the page window. It never draws a second material. */
internal class PopupAnchorShadowView(
    context: Context,
    private val session: CouiOpen17RenderSession,
    private val contour: PopupContour,
    private val dark: Boolean,
    private val density: Float,
) : View(context) {
    private var caster: PopupNativeShadow? = null
    var opacity = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidateOutline()
            }
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: AndroidOutline) {
                if (width <= 0 || height <= 0) return
                outline.setPath(contour.path(width.toFloat(), height.toFloat()))
                outline.alpha = opacity
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        session.bind(this, RenderCapability.POPUP, clear = {
            val previous = caster
            caster = null
            previous?.clear()
        }) {
            val shadow = PopupNativeShadow(this, parent as? ViewGroup)
            caster = shadow
            shadow.install(dark, density)
        }
    }

    override fun onDetachedFromWindow() {
        session.release(this)
        super.onDetachedFromWindow()
    }
}

/** Exercise both menu presets on the hidden probe without changing its parent's clipping. */
internal fun verifyCouiOpen17PopupShadow(view: View): Boolean {
    val shadow = PopupNativeShadow(view)
    val density = view.resources.displayMetrics.density
    return try {
        shadow.install(false, density) && shadow.install(true, density)
    } finally {
        shadow.clear()
    }
}

// RoundFrameLayout keeps its edge Drawable private and only attaches a View callback
// to the spotlight. The edge mapper therefore keeps ShadowEdgeShader's default 3.0.
// dp2px for the 2/4 dp line and the real window radius are independent of this value.
internal const val MenuEdgeMappingScale = 3f * .34f

/** Native blur and shadow switch together. Both backends use this same edge and moving light. */
internal class CouiOpen17PopupMaterialView(
    context: Context,
    private var darkTheme: Boolean,
    private var outlineEnabled: Boolean,
    private var spotlightEnabled: Boolean,
    private val session: CouiOpen17RenderSession,
    private var contour: PopupContour,
    private val density: Float,
    private val shadowInHost: Boolean = false,
) : View(context) {
    private var hdr = false
    private var heldAt: Offset? = null
    private var transitionAlpha = 1f
    private val materialAlpha get() = (transitionAlpha * 255f).roundToInt()
    private var transitionScale = 1f
    private val blur = OplusWindowBlur(this)
    private var usingNative = false
    private var blurEnabled = false
    private var requestedGeneration: Int? = null
    private var shadow: PopupNativeShadow? = null
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgeShader by lazy(LazyThreadSafetyMode.NONE) {
        try {
            RuntimeShader(CouiOpen17ShadowEdgeShader)
        } catch (error: IllegalArgumentException) {
            Log.w("CouiOpen17Popup", "Menu edge shader unavailable", error)
            null
        }
    }
    private val spotlight = CouiOpen17SpotlightRenderer(
        host = this,
        style = CouiOpen17SpotlightRenderer.Style.Popup,
        darkTheme = darkTheme,
    )

    init {
        isForceDarkAllowed = false
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: AndroidOutline) {
                if (width <= 0 || height <= 0) return
                if (contour.profile == MaterialContour.ReducedMenu) {
                    outline.setRoundRect(0, 0, width, height, contour.radius)
                    outline.alpha = transitionAlpha
                    return
                }
                val nativeOutline = usingNative && session.native && runCatching {
                    applyNativeOutline(outline, width, height, contour.radius)
                }.getOrDefault(false)
                if (!nativeOutline) {
                    if (usingNative) session.fail(RenderCapability.OUTLINE, "popup outline unavailable")
                    outline.setPath(contour.path(width.toFloat(), height.toFloat()))
                }
                outline.alpha = transitionAlpha
            }
        }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateShaderUniforms(width.toFloat(), height.toFloat())
        spotlight.onSizeChanged(width, height)
        syncMaterial()
        invalidateOutline()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncMaterial()
    }

    private fun syncMaterial() {
        if (requestedGeneration != session.generation || !session.native ||
            !isAttachedToWindow || width <= 0 || height <= 0
        ) {
            if (usingNative) session.release(this)
            return
        }
        val radius = contour.radius * transitionScale
        if (usingNative) {
            if (!blurEnabled) return
            runCatching {
                check(blur.isInstalled)
                checkNotNull(background).alpha = materialAlpha
                blur.updateRadius(radius)
            }.onFailure { session.fail(RenderCapability.POPUP, "popup animation rejected") }
            return
        }
        usingNative = session.bind(this, RenderCapability.POPUP, clear = ::clearMaterial) {
            if (blurEnabled) {
                if (!blur.install(darkTheme, radius, menu = true, hdr = hdr) || !blur.isInstalled) return@bind false
                // The first animation update can precede layout or reattachment.
                checkNotNull(background).alpha = materialAlpha
            }
            if (shadowInHost) {
                clipToOutline = true
                return@bind true
            }
            val caster = PopupNativeShadow(this, parent as? ViewGroup)
            shadow = caster
            caster.install(darkTheme, density)
        }
        invalidateOutline()
    }

    private fun clearMaterial() {
        usingNative = false
        val caster = shadow
        shadow = null
        try {
            if (shadowInHost) clipToOutline = false
            caster?.clear()
        } finally {
            try {
                blur.clear()
            } finally {
                invalidateOutline()
                invalidate()
            }
        }
    }

    fun release() {
        requestedGeneration = null
        cancelSpotlight()
        session.release(this)
    }

    override fun onDetachedFromWindow() {
        cancelSpotlight()
        session.release(this)
        super.onDetachedFromWindow()
    }

    fun updateTransition(
        progress: Float,
        scaleX: Float,
        scaleY: Float,
        shape: PopupContour,
        hdr: Boolean,
        nativeGeneration: Int?,
        darkTheme: Boolean,
        effects: CouiOpen17Effects,
    ) {
        val themeChanged = this.darkTheme != darkTheme
        if (usingNative && (themeChanged || blurEnabled != effects.backgroundBlur ||
                (blurEnabled && this.hdr != hdr) || requestedGeneration != nativeGeneration)) {
            session.release(this)
        }
        blurEnabled = effects.backgroundBlur
        this.hdr = hdr
        val updateEdge = themeChanged || outlineEnabled != effects.outline ||
            contour.radius != shape.radius || contour.profile != shape.profile
        contour = shape
        requestedGeneration = nativeGeneration
        this.darkTheme = darkTheme
        outlineEnabled = effects.outline
        if (updateEdge) updateShaderUniforms(width.toFloat(), height.toFloat())
        spotlight.updateAppearance(darkTheme = darkTheme)
        if (spotlightEnabled != effects.spotlight) {
            spotlightEnabled = effects.spotlight
            if (spotlightEnabled) heldAt?.let { spotlight.onDown(it.x, it.y) }
            else spotlight.cancel()
        }
        transitionScale = max(scaleX, scaleY)
        transitionAlpha = progress.coerceIn(0f, 1f)
        syncMaterial()
        invalidateOutline()
        invalidate()
    }

    fun spotlightDown(x: Float, y: Float) {
        heldAt = Offset(x, y)
        if (spotlightEnabled) spotlight.onDown(x, y)
    }

    fun spotlightMove(x: Float, y: Float) {
        if (heldAt != null) heldAt = Offset(x, y)
        if (spotlightEnabled) spotlight.onMove(x, y)
    }

    fun spotlightUp(x: Float, y: Float) {
        if (heldAt == null) return
        heldAt = null
        if (spotlightEnabled) spotlight.onUp(x, y)
    }

    // A scroll or second pointer ends the press like ACTION_CANCEL. Only teardown
    // or disabling the effect should clear a live light without its exit spring.
    fun releaseSpotlight() {
        heldAt?.let { spotlightUp(it.x, it.y) }
    }

    fun cancelSpotlight() {
        heldAt = null
        spotlight.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (usingNative && blurEnabled && !blur.isInstalled) session.fail(RenderCapability.POPUP, "popup drawable lost")
        val opacity = materialAlpha
        if (opacity == 0) return
        val save = canvas.save()
        canvas.clipPath(contour.path(width.toFloat(), height.toFloat()))
        // Solid native menus still own a shadow. Also cover the single rollback frame
        // before Compose draws its sampled backdrop.
        if (requestedGeneration != null && (!usingNative || !blurEnabled)) {
            canvas.drawColor(popupFallbackColor(darkTheme).copy(alpha = transitionAlpha).toArgb())
        }
        // RoundFrameLayout fades the entire transparent foreground. Isolate OVERLAY
        // from the sampled backdrop, then apply opacity once to both rim and light.
        val lit = spotlightEnabled && spotlight.isVisible
        // Keep the rim in the same compositing space before, during and after a press.
        val isolate = if (usingNative) lit && opacity < 255 else spotlightEnabled && (lit || outlineEnabled)
        if (isolate) {
            canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), opacity)
        }
        if (canvas.isHardwareAccelerated && outlineEnabled) edgeShader?.let { shader ->
            edgePaint.alpha = if (isolate) 255 else opacity
            edgePaint.shader = shader
            canvas.drawPaint(edgePaint)
        }
        // RoundFrameLayout draws its moving light after ShadowEdge and before child content.
        if (lit) spotlight.draw(canvas)
        canvas.restoreToCount(save)
    }

    private fun updateShaderUniforms(width: Float, height: Float) {
        if (!outlineEnabled || width <= 0f || height <= 0f) return
        val shader = edgeShader ?: return
        val radius = contour.radius
        shader.setFloatUniform(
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
                contour.profile.edgeWeight,
                1f,
            ),
        )

        val densityScale = MenuEdgeMappingScale
        val normalizedWidth = width / densityScale
        val normalizedHeight = height / densityScale
        val normalizedPerimeter = 2f * (normalizedWidth + normalizedHeight)
        val lineWidth = (if (darkTheme) 2f else 4f) * density
        val lineScale = lineWidth / 10f
        val nearStart = 2f * lineScale
        val nearEnd = nearStart + 8f * lineScale
        val farStart = 2f * lineScale
        val farEnd = farStart + 2f * lineScale
        val lineAlpha = if (darkTheme) .4f else .9f
        shader.setFloatUniform(
            "u_edgeArray",
            floatArrayOf(
                1f,
                1f,
                1f,
                nearStart,
                nearEnd,
                farStart,
                farEnd,
                0.7f * lineAlpha,
                0.6f * lineAlpha,
                (normalizedWidth - 312f) / normalizedPerimeter,
                (normalizedWidth + 248f) / normalizedPerimeter,
                (normalizedWidth - 200f) / normalizedPerimeter,
                (normalizedWidth + 200f) / normalizedPerimeter,
                0f,
                4f,
                0.8f,
            ),
        )

        val fadeAlphaIn = if (darkTheme) 0.1f else 0.9f
        shader.setFloatUniform(
            "u_shadowArray",
            floatArrayOf(
                1f,
                1f,
                1f,
                0.6f * fadeAlphaIn,
                0f,
                0f,
                86f * densityScale,
                0f,
                10f * densityScale,
                1f + 60f * densityScale / width,
                1f + 42f * densityScale / height,
                4f,
                0.7f,
                densityScale,
                1f,
                0f,
            ),
        )
        shader.setFloatUniform("u_shadow", 1f)
        shader.setFloatUniform("u_edge", 1f)
        invalidate()
    }
}
