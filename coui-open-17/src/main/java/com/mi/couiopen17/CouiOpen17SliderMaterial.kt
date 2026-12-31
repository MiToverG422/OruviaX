package com.mi.couiopen17

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import kotlin.math.ceil

/** The standard thumb uses a Paint shadow. Touch replaces the whole thumb with
 * two texture layers under a separately animated white cover (TexturedThumbRenderer). */
internal class SliderThumbPainter(shadowRadius: Float, shadowY: Float, shadowColor: Int) {
    private val resting = Paint(Paint.ANTI_ALIAS_FLAG).apply { setShadowLayer(shadowRadius, 0f, shadowY, shadowColor) }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradient = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private var gradientDiameter = 0f
    private var rim: Bitmap? = null

    fun draw(
        canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, enabled: Boolean,
        texture: Float, cover: Float,
    ) {
        val diameter = radius * 2f
        if (diameter <= 0f) return
        if (!enabled || texture <= 0f) {
            val fill = if (enabled) resting else solid
            fill.color = color
            canvas.drawRoundRect(x - radius, y - radius, x + radius, y + radius, radius, radius, fill)
            return
        }
        canvas.save()
        canvas.translate(x - radius, y - radius)
        val alpha = (texture * 255).toInt().coerceIn(0, 255)
        if (alpha > 0) {
            canvas.saveLayerAlpha(0f, 0f, diameter, diameter, alpha)
            // A. Gradient runs from the bottom upwards, leaving the lower 20% flat.
            if (gradientDiameter != diameter) {
                gradientDiameter = diameter
                gradient.shader = LinearGradient(
                    0f, diameter, 0f, 0f, intArrayOf(0xE6FFFFFF.toInt(), 0xE6FFFFFF.toInt(), 0x8CFFFFFF.toInt()),
                    floatArrayOf(0f, .2f, 1f), Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(0f, 0f, diameter, diameter, radius, radius, gradient)
            // B. Cache once and scale the inset highlight with the moving thumb.
            val bitmap = rim ?: makeRim(diameter).also { rim = it }
            bounds.set(-Pad, -Pad, diameter + Pad, diameter + Pad)
            canvas.drawBitmap(bitmap, null, bounds, bitmapPaint)
            canvas.restore()
        }
        // C. This white cover fades independently of the texture's opacity.
        solid.color = Color.WHITE
        solid.alpha = (cover * 255).toInt().coerceIn(0, 255)
        if (solid.alpha > 0) canvas.drawRoundRect(0f, 0f, diameter, diameter, radius, radius, solid)
        canvas.restore()
    }

    private fun makeRim(diameter: Float): Bitmap {
        // These are raw canvas pixels, including the cache padding and white shadow.
        val side = ceil(diameter + 2 * Pad).toInt()
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val oval = RectF(Pad, Pad, Pad + diameter, Pad + diameter)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x77FFFFFF }
        canvas.drawOval(oval, paint)
        canvas.clipPath(Path().apply { addOval(oval, Path.Direction.CCW) })
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 10f
        paint.color = Color.TRANSPARENT
        paint.setShadowLayer(5f, 0f, .4f, Color.WHITE)
        canvas.drawOval(oval, paint)
        return bitmap
    }

    private companion object { const val Pad = 12f }
}

/** The overlay is clipped to the expanding track, not to the progress fill.
 * The Android spring callbacks must invalidate the Compose draw node, too. */
internal class SliderSpotlight(host: View, dark: Boolean) {
    private val revision = mutableIntStateOf(0)
    private val clip = Path()
    private var held: Offset? = null
    private var enabled = false
    private val light = CouiOpen17SpotlightRenderer(
        host, CouiOpen17SpotlightRenderer.Style.SeekBar, dark,
    ) { revision.intValue++ }

    fun update(dark: Boolean, enabled: Boolean) {
        light.updateAppearance(darkTheme = dark)
        if (this.enabled == enabled) return
        this.enabled = enabled
        if (enabled) held?.let { light.onDown(it.x, it.y) } else light.cancel()
    }

    fun cancel() {
        held = null
        light.cancel()
    }

    fun down(position: Offset, width: Int, height: Int) {
        held = position
        light.onSizeChanged(width, height)
        if (enabled) light.onDown(position.x, position.y)
    }

    fun move(position: Offset) {
        if (held == null) return
        held = position
        if (enabled) light.onMove(position.x, position.y)
    }

    fun release() {
        val position = held ?: return
        held = null
        if (enabled) light.onUp(position.x, position.y)
    }

    fun draw(canvas: Canvas, left: Float, right: Float, center: Float, radius: Float) {
        revision.intValue
        if (!enabled || !light.isVisible) return
        clip.rewind()
        clip.addRoundRect(left, center - radius, right, center + radius, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        light.draw(canvas)
        canvas.restore()
    }
}
