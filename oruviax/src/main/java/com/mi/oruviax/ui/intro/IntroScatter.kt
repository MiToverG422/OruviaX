package com.mi.oruviax.ui.intro

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withSave
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** The liquid sphere breaks into its own circular dot grid, then the grid loses cohesion. */
internal class IntroScatter {
    private companion object {
        const val Ivory = 0xfffff5e4.toInt()
        const val Vermilion = 0xffff4b38.toInt()
        const val Layers = 12

        fun smooth(start: Float, end: Float, value: Float): Float {
            val u = ((value - start) / (end - start)).coerceIn(0f, 1f)
            return u * u * (3f - 2f * u)
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val rim = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0x00ffc597, 0x07ffc597, 0x37ffdfbe, 0x00fff7ee),
        floatArrayOf(0f, .74f, .91f, 1f), Shader.TileMode.CLAMP,
    )
    private val ripple = FloatArray(112 * 2)
    private val directions = FloatArray(ripple.size) { i ->
        val angle = (i / 2) * (2.0 * Math.PI / (ripple.size / 2))
        (if (i % 2 == 0) cos(angle) else sin(angle)).toFloat()
    }

    // Batch points by depth, size and colour. Each flight stores starting position, displacement
    // and the tangent impulse left over from the four drops' rotation. No frame-to-frame state.
    private class Layer(val index: Int) {
        val red = index >= Layers
        val depth = index % Layers / 3
        val size = index % 3
        val diameter = 4.3f + 2.9f * size + 1.15f * depth
        val drag = .24f + .055f * depth
        val delay = .004f + depth * .011f + size * .0035f
        val life = .61f + depth * .106f + size * .036f
        val luminosity = if (red) 1f else .53f + .15f * depth
        lateinit var flight: FloatArray
        lateinit var points: FloatArray
    }

    private val layers = Array(Layers * 2) { Layer(it) }

    init {
        val random = Random(0x3a17)
        val selected = IntArray(29 * 29) { -1 }
        val count = IntArray(layers.size)
        for (j in -14..14) for (i in -14..14) {
            if (i * i + j * j > 14 * 14) continue
            val layer = random.nextInt(Layers) + if (random.nextInt(16) == 0) Layers else 0
            selected[(j + 14) * 29 + i + 14] = layer
            count[layer]++
        }
        for (layer in layers) {
            layer.points = FloatArray(2 * count[layer.index])
            layer.flight = FloatArray(6 * count[layer.index])
        }
        for (cell in selected.indices) {
            val id = selected[cell]
            if (id < 0) continue
            val x = cell % 29 - 14f
            val y = cell / 29 - 14f
            val dist = sqrt(x * x + y * y) / 14f
            val a = atan2(y, x) + (random.nextFloat() - .5f) * (.46f - .28f * dist)
            val nx = cos(a)
            val ny = sin(a)
            val layer = layers[id]
            val travel = (158f + 910f * dist) * (.61f + random.nextFloat() * .76f)
            val curl = (.018f + random.nextFloat() * .106f) * travel
            val f = layer.flight
            val off = --count[id] * 6
            f[off] = x * 12f
            f[off + 1] = y * 12f
            f[off + 2] = nx * travel
            f[off + 3] = ny * travel
            f[off + 4] = -ny * curl
            f[off + 5] = nx * curl
        }
    }

    /** The release phase is 0 at Burst and 1 at Quiet, independent of the device refresh rate. */
    fun draw(canvas: Canvas, phase: Float) {
        if (phase <= 0f || phase >= 1f) return
        wave(canvas, phase, false)
        wave(canvas, phase - .12f, true)
        for (layer in layers) {
            val age = phase - layer.delay
            if (age <= 0f || phase >= layer.life) continue
            val fade = 1f - smooth(layer.life * .34f, layer.life, phase)
            val light = smooth(0f, .054f, age) * fade * layer.luminosity
            if (light < .003f) continue
            // Closed form of a decelerating radial flight, without Euler integration or random jitter.
            val d = age * (1f + layer.drag) / (age + layer.drag)
            val bend = 4f * d * (1f - d)
            val points = layer.points
            val f = layer.flight
            var dst = 0
            var src = 0
            while (dst < points.size) {
                points[dst] = f[src] + d * f[src + 2] + bend * f[src + 4]
                points[dst + 1] = f[src + 1] + d * f[src + 3] + bend * f[src + 5]
                dst += 2
                src += 6
            }
            val width = layer.diameter * (.39f + .61f * fade)
            paint.color = if (layer.red) Vermilion else Ivory
            if (layer.red || layer.depth == 3 && layer.size == 2) {
                paint.strokeWidth = width * 2.18f
                paint.alpha = (light * 26f).roundToInt()
                canvas.drawPoints(points, paint)
            }
            paint.strokeWidth = width
            paint.alpha = (light * 255f).roundToInt()
            canvas.drawPoints(points, paint)
        }
    }

    private fun wave(canvas: Canvas, age: Float, dotted: Boolean) {
        if (age <= 0f || age >= .57f) return
        val light = smooth(0f, .038f, age) * (1f - smooth(.042f, .57f, age))
        val radius = (if (dotted) 58f else 166f) + (if (dotted) 870f else 1260f) * age / (age + .30f)
        paint.color = Ivory
        if (dotted) {
            for (i in ripple.indices) ripple[i] = directions[i] * radius
            paint.strokeWidth = 3.2f + 4.4f * light
            paint.alpha = (light * 139f).roundToInt()
            canvas.drawPoints(ripple, paint)
        } else {
            paint.style = Paint.Style.FILL
            paint.shader = rim
            paint.alpha = (light * 213f).roundToInt()
            canvas.withSave {
                scale(radius / .91f, radius / .91f)
                drawRect(-1f, -1f, 1f, 1f, paint)
            }
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.alpha = (light * 110f).roundToInt()
            paint.strokeWidth = 1.6f + 2.1f * light
            canvas.drawCircle(0f, 0f, radius, paint)
            paint.style = Paint.Style.FILL
        }
    }
}
