package com.mi.oruviax.ui.intro

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withSave
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Liquid overture. The caller supplies a black background and the foreground animation clock. */
internal class IntroLiquid {
    private companion object {
        const val P = 3.1415927f
        const val Grid = 288
        const val Pitch = 3.25f
        const val DotColor = 0xfff8f6ec.toInt()
        const val WaveColor = 0xfff7f5ed.toInt()
        const val Merge = 5.25f // Drop field time. The four centres coincide at 5.60 s on screen.
        const val MergedRadius = 132f

        // Triples of time, offset and velocity for the two successive splits.
        val splitKeys = floatArrayOf(
            .60f, 0f, 0f, .91f, 42f, 236f, 1.18f, 121f, 393f, 1.53f, 206f, 0f,
            1.91f, 168f, 0f, 2.39f, 215f, 0f, 2.82f, 108f, -468f, 3.11f, 0f, 0f,
        )
        val orbitKeys = floatArrayOf(
            3.12f, 0f, 0f, 3.47f, 51f, 317f, 3.69f, 139f, 427f, 4.12f, 249f, 12f,
            4.48f, 219f, 0f, 4.68f, 229f, 0f, 5.12f, 78f, -171f, Merge, 0f, 0f,
        )

        fun smooth(a: Float, b: Float, t: Float): Float {
            val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        fun ease(a: Float, b: Float, t: Float): Float {
            val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
            return x * x * x * (x * (x * 6f - 15f) + 10f)
        }

        fun pulse(t: Float, width: Float): Float = exp(-t * t / (width * width))

        fun track(t: Float, keys: FloatArray): Float {
            var i = 0
            while (i < keys.size - 6 && keys[i + 3] < t) i += 3
            val dt = keys[i + 3] - keys[i]
            val u = ((t - keys[i]) / dt).coerceIn(0f, 1f)
            return keys[i + 1] + (keys[i + 4] - keys[i + 1]) * u * u * (3f - 2f * u) +
                dt * u * (1f - u) * ((1f - u) * keys[i + 2] - u * keys[i + 5])
        }

        fun pool(rgb: Int, fade: Float) = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(rgb or 0xff000000.toInt(), rgb or ((255f * fade).roundToInt() shl 24),
                rgb or ((255f * fade * .21f).roundToInt() shl 24), rgb),
            floatArrayOf(0f, .29f, .62f, 1f), Shader.TileMode.CLAMP,
        )
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val liquid = LinearGradient(
        -153f, -143f, 131f, 164f,
        intArrayOf(0xffe5ebfa.toInt(), Color.WHITE, 0xfffbfaf5.toInt(), 0xffe7ecfa.toInt()),
        null, Shader.TileMode.CLAMP,
    )
    private val highlight = RadialGradient(
        -.33f, -.48f, .027f, 0f, 0f, 1.64f,
        longArrayOf(Color.pack(0xffff5b45.toInt()), Color.pack(0xffff362a.toInt()),
            Color.pack(0xffff3423.toInt()), Color.pack(0xffff4634.toInt()), Color.pack(0x00ff6542)),
        floatArrayOf(0f, .56f, .60f, .63f, 1f), Shader.TileMode.CLAMP,
    )
    private val ice = pool(0xb6c6ff, .37f)
    private val fire = pool(0xff4131, .37f)
    private val warm = pool(0xffbf8a, .47f)
    private val blue = pool(0x60b8ff, .5f)
    private val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val x = FloatArray(4)
    private val y = FloatArray(4)
    private val radius = FloatArray(4)
    private var count = 0
    private var hot = 0
    private var heat = 0f
    private val burst = IntroTiming.Burst / IntroTiming.LiquidRate
    private val quiet = IntroTiming.Quiet / IntroTiming.LiquidRate
    private val scatter = IntroScatter()

    fun draw(canvas: Canvas, seconds: Float) {
        if (seconds < .05f / IntroTiming.DropRate || seconds >= quiet) return
        val release = ((seconds - burst) / (quiet - burst)).coerceIn(0f, 1f)
        if (release < .26f) {
            glow(canvas, min(seconds, burst) * IntroTiming.DropRate, release)
            waves(canvas, seconds)
        }
        if (release > 0f) scatter.draw(canvas, release)
    }

    private fun fields(t: Float) {
        if (t >= Merge) {
            count = 1
            heat = 0f
            x[0] = 0f
            y[0] = 0f
            // A short, visible compression followed by acceleration into the launch.
            val load = ((t - Merge) / (burst * IntroTiming.DropRate - Merge)).coerceIn(0f, 1f)
            val launch = ((load - .5f) * 2f).coerceAtLeast(0f)
            radius[0] = MergedRadius - 34f * smooth(0f, .5f, load) + 76f * launch * launch
            return
        }
        val y0 = 23f * pulse(t - .27f, .15f) - 18f * pulse(t - 1.28f, .24f) +
            28f * pulse(t - 2.43f, .34f) - 22f * pulse(t - 3.72f, .2f) + 14f * pulse(t - 4.62f, .24f)
        if (t < 3.10f) {
            count = 2
            hot = 0
            heat = ease(.52f, 1.17f, t) * (1f - ease(2.86f, 3.11f, t))
            val shift = 9f * sin(t * 4.18f) * smooth(.36f, 1.8f, t) * (1f - ease(2.15f, 3.08f, t))
            val angle = -.31f + .12f * pulse(t - 1.16f, .21f) + .21f * pulse(t - 1.67f, .24f) -
                P * 1.43f * ease(1.57f, 3.19f, t)
            val sep = track(t, splitKeys)
            val r = smooth(.05f, .37f, t) * (92f + 8f * pulse(t - .39f, .102f) -
                8f * pulse(t - .645f, .095f) - 17f * ease(.7f, 1.54f, t) +
                18f * ease(2.56f, 3.24f, t) + 10f * pulse(t - 3.09f, .091f))
            for (i in 0..1) {
                val sign = if (i == 0) 1f else -1f
                x[i] = shift + sign * sep * cos(angle)
                y[i] = y0 + sign * sep * sin(angle) * .75f
                radius[i] = r * (1f + heat * sign * .11f * sin(1.5f * angle) - .12f * (1f - heat))
            }
        } else {
            count = 4
            hot = 3
            val expand = ease(3.24f, 3.86f, t)
            heat = expand * (1f - ease(4.88f, 5.32f, t))
            val rotation = -P * .21f + P * 1.66f * ease(3.26f, 5.38f, t)
            val distance = track(t, orbitKeys)
            val merge = ease(5.07f, Merge, t)
            val r = 75f - 11f * expand + 15.36f * pulse(t - 3.09f, .103f) + 23f * ease(4.8f, 5.41f, t)
            for (i in 0..3) {
                val a = rotation + P * .5f * i
                val d = distance * (1f + .065f * sin(a * 2.2f) * expand)
                x[i] = d * cos(a)
                y[i] = y0 * (1f - merge) + d * sin(a) * (.86f + .10f * ease(4.5f, 5.2f, t))
                val lobe = r * (1f + sin(a) * .14f * expand * (1f - ease(4.74f, 5.16f, t)))
                radius[i] = lobe + (MergedRadius - lobe) * merge
            }
        }
    }

    private fun halo(canvas: Canvas, cx: Float, cy: Float, r: Float, shader: Shader, opacity: Float) {
        if (opacity < .003f || r <= 0f) return
        paint.shader = shader
        paint.alpha = (255f * opacity).roundToInt()
        canvas.withSave {
            translate(cx, cy)
            scale(r, r)
            drawRect(-1f, -1f, 1f, 1f, paint)
        }
    }

    private fun glow(canvas: Canvas, t: Float, release: Float) {
        fields(t)
        paint.style = Paint.Style.FILL
        pores(canvas, t)
        val light = 1f - smooth(0f, .26f, release)
        for (i in 0 until count) {
            val red = if (i == hot) heat else 0f
            halo(canvas, x[i], y[i], radius[i] * 3.5f, ice, .09f * (1f - red) * light / count)
            halo(canvas, x[i], y[i], radius[i] * 3.5f, fire, .17f * red)
        }
        val flux = ease(4.68f, 5.43f, t) * light
        val spread = 1f + .72f * smooth(0f, .23f, release)
        halo(canvas, -31f, -38f, 460f * spread, warm, .55f * flux)
        halo(canvas, 34f, 47f, 476f * spread, blue, (.67f - .42f * ease(5f, Merge, t)) * flux)
        paint.shader = null
        if (release >= .113f) return
        val pull = pulse(t - 1.03f, .15f) * .054f + pulse(t - 3.068f, .093f) * .11f -
            pulse(t - 3.195f, .12f) * .08f
        val squash = .128f * pulse(t - Merge, .087f) - .137f * pulse(t - Merge - .15f, .068f)
        if (count > 1) surface(t)
        canvas.withSave {
            scale((1f + pull) * (1f + squash), (1f - pull) / (1f + squash))
            paint.shader = liquid
            paint.alpha = (255f * (1f - smooth(0f, .113f, release))).roundToInt()
            if (count == 1) {
                val remaining = 1f - release / .113f
                drawCircle(0f, 0f, radius[0] + 74f * (1f - remaining * remaining), paint)
            } else {
                drawPath(path, paint)
            }
            if (heat > .001f) {
                clipPath(path)
                translate(x[hot], y[hot])
                scale(radius[hot], radius[hot])
                paint.shader = highlight
                paint.alpha = (255f * heat).roundToInt()
                drawRect(-2f, -2f, 2f, 2f, paint)
            }
        }
        paint.shader = null
    }

    // A node is an edge shared by two cells. Trace the crossing bits in the cells
    // directly, so the fluid needs neither a graph of objects nor a bitmap per frame.
    private val samples = FloatArray(Grid * Grid)
    private val crossings = ByteArray(Grid * Grid)

    private fun surface(t: Float) {
        path.rewind()
        val blend = 71f * ease(.46f, 1.12f, t) * (1f - ease(2.8f, 3.15f, t)) +
            62f * smooth(3.16f, 3.65f, t) * (1f - ease(5.07f, Merge, t))
        if (count == 2 && x[0] == x[1] && y[0] == y[1] && radius[0] == radius[1]) {
            path.addCircle(x[0], y[0], radius[0] + blend * .25f, Path.Direction.CW)
            return
        }
        var connected = false
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (i in 0 until count) {
            left = min(left, x[i] - radius[i])
            top = min(top, y[i] - radius[i])
            right = max(right, x[i] + radius[i])
            bottom = max(bottom, y[i] + radius[i])
            for (j in 0 until i) {
                val dx = x[i] - x[j]
                val dy = y[i] - y[j]
                val reach = radius[i] + radius[j] + blend
                if (dx * dx + dy * dy < reach * reach) connected = true
            }
        }
        // Outside the blend support the implicit contour is exactly circular.
        if (!connected) {
            for (i in 0 until count) path.addCircle(x[i], y[i], radius[i], Path.Direction.CW)
            return
        }
        val x0 = left - blend - 7f
        val y0 = top - blend - 7f
        val w = right + blend + 7f - x0
        val h = bottom + blend + 7f - y0
        val step = max(Pitch, max(w, h) / (Grid - 2))
        val nx = ceil(w / step).toInt() + 1
        val ny = ceil(h / step).toInt() + 1
        val divisor = max(.01f, 4f * blend)
        for (j in 0 until ny) {
            val py = y0 + j * step
            for (i in 0 until nx) {
                val px = x0 + i * step
                var z = 5000f
                for (k in 0 until count) {
                    val dx = px - x[k]
                    val dy = py - y[k]
                    val d = sqrt(dx * dx + dy * dy) - radius[k]
                    val u = max(0f, blend - abs(z - d))
                    z = min(z, d) - u * u / divisor
                }
                samples[j * nx + i] = z
            }
        }
        for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            val k = j * nx + i
            val a = samples[k] < 0f
            val b = samples[k + 1] < 0f
            val c = samples[k + nx + 1] < 0f
            val d = samples[k + nx] < 0f
            var mask = 0
            if (a != b) mask = mask or 1
            if (b != c) mask = mask or 2
            if (c != d) mask = mask or 4
            if (d != a) mask = mask or 8
            crossings[k] = mask.toByte()
        }
        for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            val first = j * nx + i
            while (crossings[first].toInt() != 0) {
                var cell = first
                val start = crossings[first].toInt().takeLowestOneBit()
                var entry = start
                do {
                    val id = when (entry) {
                        2 -> cell + 1
                        4 -> cell + nx
                        else -> cell
                    }
                    val vertical = entry == 2 || entry == 8
                    val next = if (vertical) id + nx else id + 1
                    val fraction = samples[id] / (samples[id] - samples[next])
                    val px = x0 + (id % nx + if (vertical) 0f else fraction) * step
                    val py = y0 + (id / nx + if (vertical) fraction else 0f) * step
                    if (cell == first && entry == start) path.moveTo(px, py) else path.lineTo(px, py)
                    val mask = crossings[cell].toInt()
                    // Saddle cells pair top/right and bottom/left, as in the preview.
                    val exit = if (mask == 15) entry xor (if (entry <= 2) 3 else 12) else mask xor entry
                    crossings[cell] = (mask xor entry xor exit).toByte()
                    when (exit) {
                        1 -> { cell -= nx; entry = 4 }
                        2 -> { cell++; entry = 8 }
                        4 -> { cell += nx; entry = 1 }
                        8 -> { cell--; entry = 2 }
                    }
                } while (cell != first || entry != start)
                path.close()
            }
        }
    }

    // The outer rows of the 27-unit lattice fall outside the 534-unit fading radius.
    private val distance = FloatArray(39 * 39) { i ->
        val ix = i % 39 - 19
        val iy = i / 39 - 19
        27f * sqrt((ix * ix + iy * iy).toFloat())
    }
    private val gain = FloatArray(distance.size) { 1f - smooth(314f, 534f, distance[it]) }
    private val dotSize = FloatArray(distance.size) { sqrt(gain[it]) }

    private fun pores(canvas: Canvas, t: Float) {
        val field = smooth(.3f, 1.2f, t) * (1f - smooth(4.6f, 5.25f, t))
        if (field <= .001f) return
        paint.color = DotColor
        val rippleA = (t - .74f) * 486f
        val rippleB = (t - 3.04f) * 475f
        for (i in distance.indices) {
            if (gain[i] < .01f) continue
            val px = (i % 39 - 19) * 27f
            val py = (i / 39 - 19) * 27f
            var near = 1e6f
            for (k in 0 until count) {
                val dx = px - x[k]
                val dy = py - y[k]
                near = min(near, dx * dx + dy * dy)
            }
            val d = distance[i]
            val proximity = sqrt(near)
            val ripple = pulse(d - rippleA, 69f) + pulse(d - rippleB, 64f)
            val lens = .76f * pulse(proximity - 123f, 58f) + .17f * pulse(proximity - 238f, 70f)
            val alpha = (.052f + .32f * ripple + .38f * lens) * field * gain[i]
            if (alpha <= .002f) continue
            paint.alpha = (alpha * 255f).roundToInt()
            canvas.drawCircle(px, py, (2.1f + 2.2f * lens + 1.38f * ripple) * dotSize[i], paint)
        }
    }

    private val ring = FloatArray(87 * 2)
    private val waveGain = FloatArray(61) { pulse(it - 30f, 21f) }

    private fun waves(canvas: Canvas, t: Float) {
        val flash = smooth(1.39f, 2.36f, t) * (1f - smooth(4.09f, 4.9f, t))
        if (flash <= .002f) return
        val r = 399f + 125f * cos(2.2f * t)
        for (i in 0 until 87) {
            val angle = t * 1.59f + 2f * P * i / 87f
            ring[i * 2] = r * cos(angle)
            ring[i * 2 + 1] = r * sin(angle)
        }
        paint.color = WaveColor
        paint.alpha = (255f * .42f * flash).roundToInt()
        paint.strokeWidth = 6.6f
        canvas.drawPoints(ring, paint)
        path.rewind()
        for (i in -30..30) {
            val px = 18f * i
            val py = 635f + 132f * sin(px * .004f + t * 1.67f) + 77f * cos(px * .005f + t * .77f)
            if (i == -30) path.moveTo(px, py) else path.lineTo(px, py)
            val opacity = .21f * flash * waveGain[i + 30]
            for (k in 0..5) {
                val alpha = opacity * (1f - k / 6f)
                if (alpha <= .002f) break
                paint.alpha = (alpha * 255f).roundToInt()
                val size = 3.63f - k * .21f
                val dy = py + k * 18f
                canvas.drawCircle(px, dy, size, paint)
                canvas.drawCircle(px, -dy, size, paint)
            }
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.36f
        paint.alpha = (255f * .21f * flash).roundToInt()
        canvas.drawPath(path, paint)
        canvas.withSave {
            scale(1f, -1f)
            drawPath(path, paint)
        }
    }
}
