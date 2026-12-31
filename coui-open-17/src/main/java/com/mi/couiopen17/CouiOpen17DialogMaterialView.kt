// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsDialogMaterialView.kt
package com.mi.couiopen17

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.core.graphics.withClip
import kotlin.math.max
import kotlin.math.min

internal const val PanelCornerDp = 45f

/** Allows a host UI test to track material identity without exposing the renderer. */
@VisibleForTesting
fun View.isCouiOpen17DialogMaterialView(): Boolean = this is CouiOpen17DialogMaterialView

internal class CouiOpen17DialogMaterialView(
    context: Context,
    private val darkTheme: Boolean,
    private val kind: Kind,
    private val accent: Int = Color.BLUE,
    effects: CouiOpen17Effects,
    private val session: CouiOpen17RenderSession,
    private val density: Float,
    private val buttonEnabled: Boolean = true,
    private val inPanel: Boolean = false,
    private val deferButtonForeground: Boolean = false,
) : FrameLayout(context) {
    enum class Kind { Panel, Primary, Secondary }

    private val stroke = if (kind == Kind.Panel) dialogPanelStroke(darkTheme)
        else dialogButtonStroke(kind == Kind.Primary, darkTheme, buttonEnabled, native = false)
    // DialogRootLayout and its button bar force off the stroke with the window material.
    private val drawEdge = effects.outline && (effects.backgroundBlur || (!inPanel && kind != Kind.Panel))
    private val blurEnabled = effects.backgroundBlur
    // Draw-only Compose observer. A light tick needs neither remeasurement nor
    // a new background RenderNode, even while a download changes its label.
    private val foregroundFrame = mutableIntStateOf(0)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val edgePath = Path()
    private val cleanup = DialogMaterialCleanup()
    private val capability = if (kind == Kind.Panel) RenderCapability.DIALOG else RenderCapability.BUTTON
    private var requestedGeneration: Int? = null
    private var boundGeneration: Int? = null
    private var boundRadius = 0f
    private var panelBlur: OplusWindowBlur? = null
    private var cleanLayer = true

    // Only this child owns OPlus effects. Its parent keeps the same progress,
    // pointer coordinates and spotlight springs across a session fallback.
    private val nativeLayer = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // Keep the track in the native RenderNode so it cannot overpaint the
            // composited material edge from a later parent draw pass.
            if (boundGeneration != null) {
                // Stroke-only COUIButton still draws its solid fill inside the same node.
                if (!blurEnabled) buttonBackground?.let { canvas.drawColor(it.color) }
                drawTrack(canvas)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            syncMaterial()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            syncMaterial()
        }

        override fun onDetachedFromWindow() {
            session.release(this@CouiOpen17DialogMaterialView)
            super.onDetachedFromWindow()
        }
    }
    private val materialPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var buttonProgress = 1f
    private var trackColor = Color.TRANSPARENT
    private val edgeShader = if (drawEdge) {
        runCatching { RuntimeShader(CouiOpen17ShadowEdgeShader) }.getOrNull()
    } else null
    private var spotlight: CouiOpen17SpotlightRenderer? = null
    private var pressTint = Color.TRANSPARENT
    // The panel's built-in backdrop belongs to Compose. Do not cover it with another base.
    private val buttonBackground = when (kind) {
        Kind.Panel -> null
        Kind.Primary, Kind.Secondary -> ColorDrawable(dialogButtonFill(
            kind == Kind.Primary, darkTheme, buttonEnabled, accent, inPanel, effects.backgroundBlur,
        ))
    }

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        background = buttonBackground
        nativeLayer.visibility = INVISIBLE
        addView(nativeLayer, MATCH_PARENT, MATCH_PARENT)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateEdgeShader(w.toFloat(), h.toFloat())
        if (deferButtonForeground && spotlight == null) invalidateForeground()
        spotlight?.onSizeChanged(w, h)
        if (drawEdge && w > 0 && h > 0) {
            // Software Canvas and unsupported shaders keep a clipped edge. Use the
            // panel path, not a circular corner which would expose a second radius.
            edgePaint.strokeWidth = density
            val inset = density / 2f
            val rect = RectF(inset, inset, w - inset, h - inset)
            val radius = min(rect.width(), rect.height()) / 2f
            edgePath.rewind()
            if (kind == Kind.Panel) MaterialContour.Panel.addTo(edgePath, rect, min(PanelCornerDp * density - inset, radius))
            else edgePath.addRoundRect(rect, radius, radius, Path.Direction.CW)
            edgePaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.WHITE, Color.TRANSPARENT, Color.WHITE),
                floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP,
            )
            edgePaint.alpha = (stroke.alpha * 255f).toInt()
        }
    }

    override fun onDetachedFromWindow() {
        spotlight?.cancel()
        super.onDetachedFromWindow()
    }

    fun syncMaterial(generation: Int? = requestedGeneration) {
        // Compose must remove its sampled backdrop in the same update that requests
        // this native generation. Ignore a stale request after a failed installation.
        if (requestedGeneration != generation) {
            requestedGeneration = generation
            invalidate() // Drop the one-frame fallback when Compose restores the sampled backdrop.
        }
        if (generation == null || !session.native || generation != session.generation ||
            !nativeLayer.isAttachedToWindow ||
            nativeLayer.width <= 0 || nativeLayer.height <= 0
        ) {
            if (boundGeneration != null) session.release(this)
            return
        }
        val shortSide = min(nativeLayer.width, nativeLayer.height)
        val radius = if (kind == Kind.Panel) min(PanelCornerDp * density, shortSide / 2f) else shortSide / 2f
        if (boundGeneration == generation) {
            // Text reflow can resize a panel or button during an animation. Only the
            // radius changes. Keep its live drawable and the rest of the effect chain.
            runCatching {
                val panel = panelBlur
                if (panel != null) check(panel.isInstalled) { "Panel drawable lost" }
                if (boundRadius != radius) {
                    if (panel != null) panel.updateRadius(radius)
                    else if (drawEdge) updateDialogButtonCorner(nativeLayer, radius)
                    boundRadius = radius
                }
            }.onFailure { session.fail(capability, it.message ?: "Dialog material unavailable") }
            return
        }
        session.bind(this, capability, clear = ::clearNative) {
            if (!cleanLayer || !validRenderWindow(nativeLayer)) return@bind false
            nativeLayer.visibility = VISIBLE
            if (kind == Kind.Panel) {
                val blur = OplusWindowBlur(nativeLayer)
                panelBlur = blur
                cleanup.register { blur.clear() }
                if (!blur.install(darkTheme, radius, menu = false) || !blur.isInstalled) return@bind false
            } else {
                installDialogButtonMaterial(
                    nativeLayer, kind == Kind.Primary, darkTheme, accent, density, drawEdge, cleanup, buttonEnabled,
                    backgroundBlur = blurEnabled,
                )
                background = null
            }
            boundGeneration = generation
            boundRadius = radius
            nativeLayer.invalidate()
            if (deferButtonForeground) invalidateForeground()
            invalidate()
            true
        }
    }

    private fun clearNative() {
        // Keep failed vendor resets off screen, even if the RenderNode still has an effect.
        nativeLayer.visibility = INVISIBLE
        cleanLayer = cleanup.clear() && cleanLayer
        panelBlur = null
        boundGeneration = null
        background = buttonBackground
        if (deferButtonForeground) invalidateForeground()
        invalidate()
        if (!cleanLayer) session.fail(capability, "Could not release dialog material")
    }

    private fun updateEdgeShader(w: Float, h: Float) {
        val shader = edgeShader ?: return
        if (w <= 0f || h <= 0f) return
        val panel = kind == Kind.Panel
        val radius = if (panel) min(PanelCornerDp * density, min(w, h) / 2f) else min(w, h) / 2f
        shader.setFloatUniform("u_commonArray", floatArrayOf(w, h, 0f, 0f, w, h, radius, radius, radius, radius, if (panel) MaterialContour.Panel.weight else 1f, 1f))
        val scale = max(1f, density) * .34f
        val nw = w / scale
        val nh = h / scale
        shader.setFloatUniform("u_edgeArray", stroke.edgeArray(panel, density, nw, nh))
        shader.setFloatUniform("u_shadowArray", floatArrayOf(
            1f, 1f, 1f, stroke.fadeIn, 0f, stroke.fadeOut, 120f * scale * stroke.fadeScale, 0f, 20f * scale,
            1f + 120f / nw, 1f + 15f / nh, 4f, .9f, 20f * scale * stroke.fadeScale, 4f, .7f,
        ))
        shader.setFloatUniform("u_edge", 1f)
        shader.setFloatUniform("u_shadow", 1f)
    }

    // A touch-permission change must not recreate a native layer or reset progress.
    fun setButtonSpotlight(enabled: Boolean, held: Offset?) {
        if (kind == Kind.Panel || !buttonEnabled || enabled == (spotlight != null)) return
        if (!enabled) {
            spotlight?.cancel()
            spotlight = null
            return
        }
        val style = if (kind == Kind.Primary) CouiOpen17SpotlightRenderer.Style.DialogPrimary
            else CouiOpen17SpotlightRenderer.Style.DialogSecondary
        spotlight = CouiOpen17SpotlightRenderer(this, style, darkTheme, ::invalidateForeground).also {
            // The holder replays the touch on first layout for a newly attached view.
            if (isLaidOut) {
                it.onSizeChanged(width, height)
                if (held != null) it.onDown(held.x, held.y)
            }
        }
    }

    private fun invalidateForeground() {
        if (deferButtonForeground) foregroundFrame.intValue++ else invalidate()
    }

    fun setButtonPressTint(color: Int) {
        if (pressTint == color) return
        pressTint = color
        invalidate()
    }

    fun spotlightDown(x: Float, y: Float) { spotlight?.onDown(x, y) }
    fun spotlightMove(x: Float, y: Float) { spotlight?.onMove(x, y) }
    fun spotlightUp(x: Float, y: Float) { spotlight?.onUp(x, y) }

    fun setSampleBackdrop(sample: Boolean) {
        if (kind == Kind.Panel || boundGeneration != null) return
        // The sampled layer already includes both color filters.
        val fill = if (sample) null else buttonBackground
        if (background !== fill) background = fill
    }

    // Progress is a tint on the existing material. Never reinstall the blur for an animation frame.
    fun setButtonProgress(fraction: Float, color: Int) {
        if (buttonProgress == fraction && trackColor == color) return
        buttonProgress = fraction
        trackColor = color
        if (boundGeneration == null) invalidate() else nativeLayer.invalidate()
    }

    private fun drawTrack(canvas: Canvas) {
        if (buttonProgress >= 1f) return
        val filled = width * buttonProgress
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val left = if (rtl) 0f else filled
        val right = if (rtl) width - filled else width.toFloat()
        canvas.withClip(left, 0f, right, height.toFloat()) {
            drawColor(trackColor)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (panelBlur?.isInstalled == false) session.fail(RenderCapability.DIALOG, "Panel drawable lost")
        // A synchronous rollback can precede Compose's sampled backdrop by one frame.
        if (kind == Kind.Panel && requestedGeneration != null && boundGeneration == null) {
            canvas.drawColor(if (darkTheme) 0xFF1E1E1E.toInt() else Color.WHITE)
        }
        super.dispatchDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (boundGeneration == null) drawTrack(canvas)
        // The fallback mask goes above the opaque fill, below the stroke and label.
        if (Color.alpha(pressTint) > 0) canvas.drawColor(pressTint)
        if (!deferButtonForeground) drawMaterialForeground(canvas)
    }

    fun drawMaterialForeground(canvas: Canvas) {
        if (deferButtonForeground) foregroundFrame.intValue
        if (width <= 0 || height <= 0) return
        // COUIAlertDialogRootLayout draws its own edge above the window drawable.
        // Buttons instead get their edge from OplusMaterialUtil when bound.
        val buttonNativeStroke = kind != Kind.Panel && boundGeneration != null
        if (drawEdge && !buttonNativeStroke) {
            if (canvas.isHardwareAccelerated && edgeShader != null) {
                materialPaint.shader = edgeShader
                canvas.drawPaint(materialPaint)
                materialPaint.shader = null
            } else canvas.drawPath(edgePath, edgePaint)
        }
        // Stroke and material blur are independent system settings. Hiding the contour
        // must not disable the finger-tracking light.
        spotlight?.draw(canvas)
    }
}
