package com.mi.oruviax.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class DawnTone { Red, Dynamic, Grey }

/** The 03 artwork uses the accent's hue and chroma with its own lightness curve. */
private class DawnPalette(private val tone: DawnTone, accent: Color) {
    private val seed = when (tone) {
        DawnTone.Red -> Color(0xFFD9443F)
        DawnTone.Dynamic -> accent
        DawnTone.Grey -> Color(0xFF77818F)
    }
    private val hsl = FloatArray(3)
    private val hue = hsl.apply { ColorUtils.colorToHSL(seed.toArgb(), this) }[0]
    private val amount = when (tone) {
        DawnTone.Red -> .935f
        DawnTone.Grey -> .085f
        DawnTone.Dynamic -> {
            val chroma = maxOf(seed.red, seed.green, seed.blue) - minOf(seed.red, seed.green, seed.blue)
            .96f * (chroma * 2).coerceAtMost(1f)
        }
    }
    private val shift = when {
        tone == DawnTone.Grey -> -.45f
        hue > 100f && hue < 310f -> -1f
        else -> 1f
    }

    fun color(light: Float, saturation: Float, delta: Int): Int {
        val h = (hue + delta * shift + 360f) % 360f
        val s = (saturation * amount).coerceIn(0f, 1f)
        // Preserve the ink contrast when a theme shifts the glow towards yellow or cyan.
        val bias = if (tone == DawnTone.Dynamic && h in 12f..206f) {
            sin((h - 12f) * PI / 194).toFloat()
        } else 0f
        hsl[0] = h
        hsl[1] = s
        hsl[2] = (light - .85f * bias * s * light * (1f - light)).coerceIn(0f, 1f)
        return ColorUtils.HSLToColor(hsl)
    }
}

private const val Width = 1000f
private const val Height = Width * 819f / 1160f
private const val Phase = .3 * PI
private val S = sin(Phase).toFloat()
private val K = cos(Phase).toFloat()
private val U = sin(Phase + 1.12).toFloat()
private val PoolStops = floatArrayOf(0f, .32f, .72f, 1f)

private fun ease(value: Float): Float {
    val x = value.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Port of design/ota-03-dawn/source/dawn.cjs. Each pool is a unit gradient, moved
 * with the canvas rather than allocating bitmaps or rebuilding eight shaders per frame.
 */
internal class DawnRenderer(private val dark: Boolean, tone: DawnTone, accent: Color) {
    private val palette = DawnPalette(tone, accent)
    private val paint = Paint(Paint.DITHER_FLAG)
    private val stops = if (dark) floatArrayOf(0f, .4f, .7f, 1f) else floatArrayOf(0f, .46f, .69f, 1f)
    private val colors = if (dark) {
        intArrayOf(0xFF292E32.toInt(), 0xFF2A2E32.toInt(), 0xFF292C31.toInt(), 0xFF22262B.toInt())
    } else with(palette) {
        intArrayOf(color(.874f, .42f, 8), color(.917f, .33f, 5), color(.89f, .46f, 14), color(.68f, .88f, 8))
    }

    private fun wash() = LinearGradient(0f, 0f, if (dark) 8f else 170f, Height, colors, stops, Shader.TileMode.CLAMP)
    private var background = wash()

    private fun pool(light: Float, saturation: Float, delta: Int): RadialGradient {
        val c = palette.color(light, saturation, delta)
        return RadialGradient(0f, 0f, 1f, intArrayOf(c, ColorUtils.setAlphaComponent(c, 176),
            ColorUtils.setAlphaComponent(c, 38), ColorUtils.setAlphaComponent(c, 0)), PoolStops, Shader.TileMode.CLAMP)
    }

    // Layer order matters where the bottom reflection crosses the shadow.
    private val pools = if (dark) arrayOf(
        pool(.48f, .12f, 28), pool(.22f, .31f, -18), pool(.41f, .47f, 6), pool(.55f, .50f, 7),
        pool(.62f, .62f, 5), pool(.78f, .48f, 18), pool(.22f, .47f, -10), pool(.49f, .38f, 7),
    ) else arrayOf(
        pool(.985f, .76f, 28), pool(.72f, .59f, -16), pool(.979f, .7f, 29), pool(.47f, .93f, -3),
        pool(.56f, 1f, 4), pool(.985f, .89f, 34), pool(.26f, .83f, -11), pool(.89f, .84f, 20),
    )

    private fun Canvas.layer(index: Int, x: Float, y: Float, rx: Float, ry: Float, alpha: Float, angle: Float) {
        if (alpha <= 0f) return
        paint.shader = pools[index]
        paint.alpha = (alpha * 255).roundToInt()
        withSave {
            translate(x, y)
            rotate(angle * (180 / PI).toFloat())
            scale(rx, ry)
            drawRect(-1f, -1f, 1f, 1f, paint)
        }
    }

    fun draw(canvas: Canvas, width: Float, height: Float, progress: Float) {
        val t = progress.coerceIn(0f, 1f)
        val rest = 1f - ease(1f - (1f - t).pow(1.75f))
        val reveal = ease(t / .88f)
        val glint = ease((t - .1f) / .9f)
        val haze = 1f - reveal
        val tail = 1f - glint
        if (!dark) {
            val bottom = palette.color(.68f + .17f * rest, .88f - .46f * rest, 8)
            if (colors[3] != bottom) {
                colors[3] = bottom
                background = wash()
            }
        }
        canvas.withSave {
            clipRect(0f, 0f, width, height)
            scale(width / Width, height / Height)
            paint.shader = background
            paint.alpha = 255
            drawRect(0f, 0f, Width, Height, paint)
            if (dark) {
                layer(0, 118-112*rest, -85f, 820f, 520f, .108f, -.28f)
                layer(1, 985+123*rest, 65+62*rest, 702f, 415f, .25f-.12f*rest, -.43f)
                layer(2, 502-102*rest, 806+120*rest, 928-95*rest, 677f, .72f-.56f*rest, -.02f)
                layer(3, 532-196*rest, 775+105*rest, 715-148*rest, 386f, .69f-.53f*rest, -.044f)
                layer(4, 491-209*haze, 766+94*haze, 518f, 238f, .68f*reveal, .06f)
                layer(5, 608-352*tail, 716+58*tail, 405-88*tail, 124f, .51f*glint, -.092f+.14f*tail)
                layer(6, 856+118*haze, 819+87*haze, 375f, 244f, .51f*reveal, -.16f)
                layer(7, 72-23*haze, 718+70*haze, 365f, 134f, .28f*reveal, .2f)
            } else {
                layer(0, 105+S*88-112*rest, -66-44*rest, 760f, 455f, .87f, -.25f)
                layer(1, 1005+110*rest, 130-94*S+63*rest, 565f, 442f, .58f-.28f*rest, -.46f)
                layer(2, 80-95*rest, 570+66*rest, 712f, 215f, .94f, .15f)
                layer(3, 518+135*S-215*rest, 807-48*K+139*rest, 739+72*K-184*rest, 305+34*U, .99f-.58f*rest, -.093f*S)
                layer(4, 330+153*U-244*haze, 728+36*S+95*haze, 477f, 187f, .83f-.66f*haze, .06f)
                layer(5, 220+265*(K+1)-410*tail, 640+23*S+66*tail, 433-98*tail, 97f, .91f*glint, -.105f*U+.16f*tail)
                layer(6, 765+92*S+93*haze, 812-10*K+95*haze, 407f, 206f, .77f*reveal, -.22f)
                layer(7, 0f, 665+28*haze, 317f, 151f, .56f*reveal, .45f)
            }
        }
    }
}
