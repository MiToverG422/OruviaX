package com.mi.couiopen17

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** ColorOS 17.0.2.301 Settings, GradientBackgroundDrawable. Positions start at the bottom. */
internal object CouiOpen17AppBarMask {
    const val Width = 16

    // Monotone cubic Hermite tangents for the light stops (0,0), (.4,.7), (1,1).
    // The last one-sided slope is negative, so the monotonicity constraint sets it to zero.
    private const val Split = .4f
    private const val Middle = .7f
    private const val Tail = 1f - Split
    private const val FirstSlope = Middle / Split
    private const val LastSlope = (1f - Middle) / Tail
    private const val BottomTangent = (2f * Split + Tail) * FirstSlope - Split * LastSlope
    private const val FirstWeight = 2f * Tail + Split
    private const val LastWeight = Tail + 2f * Split
    private const val MiddleTangent =
        (FirstWeight + LastWeight) / (FirstWeight / FirstSlope + LastWeight / LastSlope)

    fun alpha(position: Float, darkTheme: Boolean): Float {
        val p = position.coerceIn(0f, 1f)
        // Retain the same Float arithmetic even for the two-stop dark ramp. Rounding
        // right at a dither threshold can otherwise change a whole column of pixels.
        return when {
            darkTheme -> segment(p, 1f, 0f, .4f, .4f, .4f)
            p <= Split -> segment(p / Split, Split, 0f, Middle, BottomTangent, MiddleTangent)
            else -> segment((p - Split) / Tail, Tail, Middle, 1f, MiddleTangent, 0f)
        }
    }

    private fun segment(t: Float, span: Float, a: Float, b: Float, da: Float, db: Float): Float {
        val square = t * t
        val cube = square * t
        return ((2f * cube - 3f * square + 1f) * a +
            (cube - 2f * square + t) * span * da +
            (-2f * cube + 3f * square) * b +
            (cube - square) * span * db).coerceIn(0f, 1f)
    }

    fun pixels(height: Int, baseColor: Int, darkTheme: Boolean): IntArray {
        val rgb = baseColor and 0x00ffffff
        val pixels = IntArray(Width * height)
        for (y in 0 until height) {
            val position = 1f - (y + .5f) / height
            val level = alpha(position, darkTheme) * 255f / 16f
            val low = level.toInt() * 16
            val high = (low + 16).coerceAtMost(255)
            val fraction = level - level.toInt()
            for (x in 0 until Width) {
                val rank = ((x * 5) xor (y * 3)) and 15
                val opacity = if (fraction > (rank + .5f) / 16f) high else low
                pixels[y * Width + x] = rgb or (opacity shl 24)
            }
        }
        return pixels
    }
}

/** Shared by the OPlus View and the Compose backdrop. The host applies the scroll fade. */
internal class CouiOpen17AppBarGradientDrawable(
    private val baseColor: Int,
    private val darkTheme: Boolean,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private class Tile(val height: Int, val shader: BitmapShader)

    // Scrolling translates the full mask. Only the fully collapsed state adds 14 dp.
    private var current: Tile? = null
    private var previous: Tile? = null

    private fun tileFor(height: Int): Tile {
        current?.let { if (it.height == height) return it }
        val next = previous?.takeIf { it.height == height } ?: run {
            val bitmap = Bitmap.createBitmap(
                CouiOpen17AppBarMask.pixels(height, baseColor, darkTheme),
                CouiOpen17AppBarMask.Width, height, Bitmap.Config.ARGB_8888,
            )
            Tile(height, BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP))
        }
        previous = current
        current = next
        return next
    }

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        val shader = tileFor(bounds.height()).shader
        matrix.setTranslate(bounds.left.toFloat(), bounds.top.toFloat())
        shader.setLocalMatrix(matrix)
        paint.shader = shader
    }

    override fun draw(canvas: Canvas) {
        if (!bounds.isEmpty) canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        val clamped = alpha.coerceIn(0, 255)
        if (paint.alpha == clamped) return
        paint.alpha = clamped
        invalidateSelf()
    }

    override fun getAlpha(): Int = paint.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
