package com.mi.couiopen17

import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import kotlin.math.min

/** .301 CONTENT_SEGMENT_BUTTON and FRAMEWORK_CAPSULE_6. No external shadow by default. */
internal fun segmentGlass(dark: Boolean) = if (dark) {
    ChromeGlass(25f, 0x7F7F7F7F, ChromeBlend.Overlay, 0x99262626.toInt(), ChromeBlend.Luminosity)
} else {
    ChromeGlass(25f, 0x7F333333, ChromeBlend.ColorDodge, 0x99EFEFEF.toInt(), ChromeBlend.Luminosity)
}

internal fun segmentStroke(dark: Boolean) =
    if (dark) ChromeStroke(2.5f, .8f, .05f, 1f) else ChromeStroke(2.5f, .6f, .15f, 1f, 1.15f)

@Composable
internal fun SegmentTrack(modifier: Modifier, dark: Boolean) {
    val effects = LocalCouiOpen17Effects.current
    val session = LocalCouiOpen17Render.current
    val blur = effects.backgroundBlur
    val outline = effects.outline
    val density = LocalDensity.current.density
    val base = if (dark) Color(0x1FFFFFFF) else Color(0x0F000000)
    val glass = remember(dark) { segmentGlass(dark) }
    val stroke = remember(dark) { segmentStroke(dark) }
    if (session.native && (blur || outline)) {
        key(session, session.generation, density, dark, blur, outline) {
            AndroidView(
                modifier = modifier,
                factory = { context ->
                    object : View(context) {
                        init {
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                            isForceDarkAllowed = false
                            outlineProvider = object : ViewOutlineProvider() {
                                override fun getOutline(view: View, shape: Outline) {
                                    shape.setRoundRect(0, 0, width, height, min(width, height) / 2f)
                                }
                            }
                            clipToOutline = true
                            setBackgroundColor(if (blur) 0 else base.toArgb())
                        }

                        override fun onAttachedToWindow() {
                            super.onAttachedToWindow()
                            bind()
                        }

                        override fun onDetachedFromWindow() {
                            session.release(this)
                            super.onDetachedFromWindow()
                        }

                        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                            super.onSizeChanged(w, h, oldw, oldh)
                            invalidateOutline()
                            bind()
                        }

                        private fun bind() {
                            if (!isAttachedToWindow || !session.native) return
                            if (width <= 0 || height <= 0) return session.release(this)
                            val cleanup = DialogMaterialCleanup()
                            session.bind(this, RenderCapability.CHROME, { check(cleanup.clear()) }) install@{
                                if (!validRenderWindow(this)) return@install false
                                installSegmentTrack(
                                    this, density, if (blur) glass else null, if (outline) stroke else null, cleanup,
                                )
                                true
                            }
                        }
                    }
                },
            )
        }
        return
    }

    val backdrop = if (blur) LocalButtonBackdrop.current else null
    val edge = if (outline) remember(stroke, density) {
        runCatching { ChromeFrameworkEdge(true, density, stroke) }.getOrNull()
    } else null
    val background = when {
        backdrop != null -> modifier.textureBlur(
            backdrop, CircleShape, glass.radiusPx / density,
            colors = remember(glass) {
                BlurColors(listOf(
                    BlendColorEntry(Color(glass.first), glass.firstMode.blendMode()),
                    BlendColorEntry(Color(glass.second), glass.secondMode.blendMode()),
                ))
            },
            base = base, finish = edge?.let { it::effect },
        )
        edge != null -> modifier.graphicsLayer { renderEffect = edge.effect(size.width, size.height) }.background(base)
        else -> modifier.background(base, CircleShape)
    }
    Box(background)
}

private fun installSegmentTrack(
    view: View, density: Float, glass: ChromeGlass?, stroke: ChromeStroke?, cleanup: DialogMaterialCleanup,
) {
    val api = chromeApi
    cleanup.register { api.setCorner.invokeOplus(null, view, null) }
    updateDialogButtonCorner(view, min(view.width, view.height) / 2f)
    if (stroke != null) {
        cleanup.register { api.setShadow.invokeOplus(null, view, null) }
        api.setShadow.invokeOplus(null, view, api.createShadow.newInstance(1, stroke.fadeScale, stroke.fadeIn, stroke.fadeOut))
        cleanup.register { api.setEdge.invokeOplus(null, view, null) }
        api.setEdge.invokeOplus(null, view, api.createEdge.newInstance(1, stroke.widthDp * density, stroke.alpha, 0f))
    }
    if (glass != null) {
        val blur = RenderEffect.createBlurEffect(glass.radiusPx, glass.radiusPx, Shader.TileMode.MIRROR)
        val first = RenderEffect.createColorFilterEffect(BlendModeColorFilter(glass.first, glass.firstMode.blendMode().mode), blur)
        val result = RenderEffect.createColorFilterEffect(BlendModeColorFilter(glass.second, glass.secondMode.blendMode().mode), first)
        cleanup.register { api.background.invokeOplus(null, null, view) }
        api.background.invokeOplus(null, result, view)
    }
    val old = api.readShadowClip.invoke(null, view) as Boolean
    if (old != (glass != null)) {
        cleanup.register { api.setShadowClip.invokeOplus(null, view, old) }
        api.setShadowClip.invokeOplus(null, view, !old)
    }
}

/** .301 draws an offset cutout below the moving indicator. Only the day shadow is radial. */
internal class SegmentIndicator(private val density: Float, private val dark: Boolean, outline: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowOffset = (2 * density).toInt()
    private val clip = Path()
    private var last = Rect.Zero
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0x14000000 else 0x0D000000 }
    private val edge = if (outline) runCatching { RuntimeShader(CouiOpen17ShadowEdgeShader) }.getOrNull() else null

    fun draw(canvas: Canvas, rect: Rect, trackHeight: Float) {
        if (rect.isEmpty) return
        val radius = rect.height / 2f
        if (last != rect) {
            clip.rewind()
            clip.addRoundRect(rect.left, rect.top, rect.right, rect.bottom, radius, radius, Path.Direction.CCW)
            if (!dark) shadow.shader = RadialGradient(
                rect.center.x, rect.center.y, rect.width / 2f, 0x0D000000, 0x03000000, Shader.TileMode.CLAMP,
            )
            if (last.size != rect.size) edge?.configure(rect.width, rect.height, radius)
            last = rect
        }
        canvas.withSave {
            clipOutPath(clip)
            drawRoundRect(rect.left, rect.top + shadowOffset, rect.right, trackHeight, radius, radius, shadow)
        }
        paint.color = if (dark) 0x33FFFFFF else 0xB2FFFFFF.toInt()
        canvas.drawPath(clip, paint)
        if (edge != null && canvas.isHardwareAccelerated) {
            paint.color = android.graphics.Color.WHITE
            paint.shader = edge
            canvas.withTranslation(rect.left, rect.top) { drawRect(0f, 0f, rect.width, rect.height, paint) }
            paint.shader = null
        }
    }

    private fun RuntimeShader.configure(w: Float, h: Float, r: Float) {
        // FRAMEWORK_CAPSULE_10 is a drawable with setShadowEnable(false).
        val stroke = DialogStroke(1.8f, if (dark) .15f else .8f, if (dark) .02f else .05f)
        val unit = density.coerceAtLeast(1f) * .34f
        setFloatUniform("u_commonArray", floatArrayOf(w, h, 0f, 0f, w, h, r, r, r, r, 2f, 1f))
        setFloatUniform("u_shadowArray", FloatArray(16))
        setFloatUniform("u_shadow", 0f)
        setFloatUniform("u_edge", 1f)
        setFloatUniform("u_edgeArray", stroke.edgeArray(false, density, w / unit, h / unit))
    }
}

internal class SegmentLight(host: View, dark: Boolean) {
    private val revision = mutableIntStateOf(0)
    private val renderer = CouiOpen17SpotlightRenderer(host, CouiOpen17SpotlightRenderer.Style.Segment, dark) {
        revision.intValue++
    }
    private val clip = Path()
    private var active = false
    private var point: Offset? = null

    fun update(dark: Boolean, enabled: Boolean) {
        renderer.updateAppearance(darkTheme = dark)
        if (active == enabled) return
        active = enabled
        if (enabled) point?.let { renderer.onDown(it.x, it.y) } else renderer.cancel()
    }

    fun down(p: Offset, w: Int, h: Int) {
        point = p
        renderer.onSizeChanged(w, h)
        clip.rewind()
        clip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), h / 2f, h / 2f, Path.Direction.CW)
        if (active) renderer.onDown(p.x, p.y)
    }

    fun move(p: Offset) {
        point = p
        if (active) renderer.onMove(p.x, p.y)
    }

    fun up() {
        val p = point ?: return
        point = null
        if (active) renderer.onUp(p.x, p.y)
    }

    fun dispose() {
        point = null
        renderer.cancel()
    }

    fun draw(canvas: Canvas) {
        revision.intValue
        if (active && renderer.isVisible) canvas.withSave {
            clipPath(clip)
            renderer.draw(this)
        }
    }
}
