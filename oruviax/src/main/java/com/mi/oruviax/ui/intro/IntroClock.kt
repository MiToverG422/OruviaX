package com.mi.oruviax.ui.intro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.annotation.DrawableRes
import androidx.core.graphics.PathParser
import com.mi.oruviax.R
import org.xmlpull.v1.XmlPullParser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Both intro assets are vector drawables. Read their compiled XML to animate the original paths.
@SuppressLint("ResourceType")
internal fun Context.introVectorPaths(@DrawableRes vector: Int): List<String> = buildList {
    resources.getXml(vector).use { xml ->
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType == XmlPullParser.START_TAG && xml.name == "path") {
                add(requireNotNull(xml.getAttributeValue("http://schemas.android.com/apk/res/android", "pathData")))
            }
        }
    }
}

private const val TAU = 2.0 * PI
private const val RED = 0xFF4938
private const val IVORY = 0xF5F3E9

private fun ratio(a: Double, b: Double, t: Double) = ((t - a) / (b - a)).coerceIn(0.0, 1.0)

private fun smooth(a: Double, b: Double, t: Double): Double {
    val q = ratio(a, b, t)
    return q * q * (3 - 2 * q)
}

private fun ease(a: Double, b: Double, t: Double): Double {
    val q = ratio(a, b, t)
    return q * q * q * (q * (q * 6 - 15) + 10)
}

private fun bell(x: Double, width: Double): Double {
    val v = x / width
    return if (v * v > 24) 0.0 else exp(-v * v)
}

private fun mix(a: Double, b: Double, t: Double) = a + t * (b - a)

// Triples of time, value and velocity. Match the derivatives of the original
// animation at changes in focal length, direction and the snap into place.
private class Track(vararg val data: Double) {
    operator fun invoke(t: Double): Double {
        var i = 0
        while (i + 6 < data.size && data[i + 3] < t) i += 3
        val d = data[i + 3] - data[i]
        val q = ratio(data[i], data[i + 3], t)
        val v = (1 - q) * data[i + 2] - q * data[i + 5]
        return mix(data[i + 1], data[i + 4], q * q * (3 - 2 * q)) + d * q * (1 - q) * v
    }
}

private val collapse = Track(
    6.36, 0.0, 0.0, 6.67, .08, .78, 7.22, .91, .81,
    7.51, 1.026, 0.0, 7.81, 1.0, 0.0, 8.1, 1.0, 0.0,
)
private val lens = Track(
    0.0, 2.27, 0.0, .54, 2.55, 0.0, 1.46, 1.56, -1.48,
    2.29, .974, 0.0, 2.59, .98, 0.0, 3.41, .855, 0.0,
    4.84, 1.006, 0.0, 5.65, .973, 0.0, 5.87, 1.005, 0.0, 6.21, .978, 0.0,
)
private val rotor = Track(
    .05, -4.14, 0.0, .835, -3.42, 2.8, 1.98, .035, 1.85, 2.37, .373, 0.0,
    2.67, .543, 0.0, 3.36, -.16, -1.07, 3.78, -.376, 0.0, 4.31, .791, 4.35,
    5.17, 4.82, 3.97, 5.575, 5.63, 0.0, 5.85, PI * 1.75, 0.0,
)

private fun material(r: Float, vararg colors: Int) = LinearGradient(
    -.86f * r, -.89f * r, .738f * r, .96f * r,
    IntArray(colors.size) { colors[it] or 0xFF000000.toInt() }, null, Shader.TileMode.CLAMP,
)

private fun glow(rgb: Int, shoulder: Int) = RadialGradient(
    0f, 0f, 1f, intArrayOf(
        rgb or 0xFF000000.toInt(), rgb or (shoulder shl 24),
        rgb or ((shoulder * 21 / 100) shl 24), rgb,
    ), floatArrayOf(0f, .29f, .62f, 1f), Shader.TileMode.CLAMP,
)

/** Orthogonal rotations followed by a 2170-unit perspective projection.
 * Use a planar homography for the glass and continuous stroked curves, and
 * the same projection for individual particles at varying depths. */
private class ClockCamera {
    private val values = FloatArray(9)
    private val matrix = Matrix()
    private var a = 0.0
    private var b = 0.0
    private var c = 0.0
    private var d = 0.0
    private var e = 0.0
    private var f = 0.0
    private var g = 0.0
    private var h = 0.0
    private var i = 0.0
    private var zoom = 1.0
    var x = 0.0
        private set
    var y = 0.0
        private set
    var scale = 1.0
        private set

    fun set(pitch: Double, yaw: Double, roll: Double, zoom: Double) {
        val cx = cos(pitch)
        val sx = sin(pitch)
        val cy = cos(yaw)
        val sy = sin(yaw)
        val ca = cos(roll)
        val sa = sin(roll)
        this.zoom = zoom
        a = zoom * (cy * ca - sx * sy * sa)
        b = zoom * -cx * sa
        c = zoom * (sy * ca + sx * cy * sa)
        d = zoom * (cy * sa + sx * sy * ca)
        e = zoom * cx * ca
        f = zoom * (sy * sa - sx * cy * ca)
        g = cx * sy / 2170
        h = -sx / 2170
        i = -cx * cy / 2170
    }

    fun project(px: Double, py: Double, pz: Double) {
        val factor = 1.0 / (1 + g * px + h * py + i * pz)
        x = (a * px + b * py + c * pz) * factor
        y = (d * px + e * py + f * pz) * factor
        scale = zoom * factor
    }

    fun polar(radius: Double, angle: Double, z: Double) =
        project(radius * cos(angle), radius * sin(angle), z)

    fun plane(z: Double): Matrix {
        val w = 1.0 / (1 + i * z)
        values[0] = (a * w).toFloat()
        values[1] = (b * w).toFloat()
        values[2] = (c * z * w).toFloat()
        values[3] = (d * w).toFloat()
        values[4] = (e * w).toFloat()
        values[5] = (f * z * w).toFloat()
        values[6] = (g * w).toFloat()
        values[7] = (h * w).toFloat()
        values[8] = 1f
        matrix.setValues(values)
        return matrix
    }
}

/** A sampled centreline for the winding phase. Retain the exact Béziers for
 * the settled mark, including the three separate ends of the light guides. */
private class ClockCurve(val path: Path, n: Int) {
    private val angle = DoubleArray(n)
    private val radius = DoubleArray(n)
    private val x = FloatArray(n)
    private val y = FloatArray(n)
    private val moving = Path()
    private val measure = PathMeasure(path, false)
    private val startTurn: Double
    private val span: Double
    var tipX = 0.0
    var tipY = 0.0

    init {
        val point = FloatArray(2)
        for (j in angle.indices) {
            measure.getPosTan(measure.length * j / (n - 1), point, null)
            angle[j] = atan2(point[1].toDouble(), point[0].toDouble())
            radius[j] = hypot(point[1].toDouble(), point[0].toDouble())
        }
        startTurn = (angle.first() / TAU + 1.25) % 1.0
        span = ((angle.last() - angle.first()) / TAU + 1.0) % 1.0
    }

    fun morph(t: Double, spin: Double, blend: Double, separate: Double, wave: Double) {
        for (j in angle.indices) {
            val a = angle[j]
            val r = mix(329.0, radius[j], blend) +
                separate * (7 + 18 * sin(a * 9 + 3.7 * t)) + wave * sin(a * 9 + 6 * t)
            x[j] = (r * cos(a + spin)).toFloat()
            y[j] = (r * sin(a + spin)).toFloat()
        }
    }

    // Trim light on the three original open Béziers. The shape and the gaps
    // never move. Work relative to the head so a stroke can cross twelve o'clock.
    fun light(canvas: Canvas, tail: Double, head: Double, paint: Paint) {
        val end = (head - startTurn + 1.0) % 1.0
        val from = (end - (head - tail)).coerceAtLeast(0.0)
        val to = end.coerceAtMost(span)
        if (to <= from) return
        moving.rewind()
        val units = measure.length / span
        if (measure.getSegment((from * units).toFloat(), (to * units).toFloat(), moving, true)) {
            // Ease a round cap into the next guide instead of popping in a full dot.
            paint.alpha = (paint.alpha * smooth(0.0, .017, to - from)).roundToInt()
            canvas.drawPath(moving, paint)
        }
    }

    fun trace(fraction: Double, closed: Boolean = false): Path {
        val index = fraction * x.lastIndex
        val end = index.toInt()
        moving.rewind()
        moving.moveTo(x[0], y[0])
        for (j in 1..end) moving.lineTo(x[j], y[j])
        tipX = x[end].toDouble()
        tipY = y[end].toDouble()
        if (end < x.lastIndex) {
            tipX += (x[end + 1] - x[end]) * (index - end)
            tipY += (y[end + 1] - y[end]) * (index - end)
            moving.lineTo(tipX.toFloat(), tipY.toFloat())
        }
        if (closed) moving.close()
        return moving
    }
}

// Seeding the particle streams also preserves the per-pin arrival order.
private class ClockMark(context: Context) {
    private var state = 9461
    private fun next(): Double {
        state = state * 1664525 + 1013904223
        return (state.toLong() and 0xffffffffL) / 4294967296.0
    }

    class Pin(val x: Double, val y: Double, val u: Double, val v: Double, val w: Double) {
        val radius = hypot(x, y)
    }

    val gear: ClockCurve
    val guides: Array<ClockCurve>
    val lit: Array<Pin>
    val dark: Array<Pin>
    val dust: DoubleArray
    val litGroups: Array<FloatArray>
    val darkPoints: FloatArray

    init {
        val data = context.introVectorPaths(R.drawable.ic_oruviax_logo)
        fun centered(s: String) = requireNotNull(PathParser.createPathFromPathData(s)).apply {
            offset(-500f, -500f)
        }
        // The two dotted paths in the launcher vector are circles of known
        // radii. Reading their centres avoids tessellating hundreds of ovals.
        fun pins(s: String, r: Double): Array<Pin> =
            s.split('M').drop(1).map {
                val start = it.substringBefore('a')
                Pin(start.substringBefore(' ').toDouble() + r - 500,
                    start.substringAfter(' ').toDouble() - 500, next(), next(), next())
            }.toTypedArray()
        fun points(pins: Array<Pin>) = FloatArray(pins.size * 2) {
            val p = pins[it / 2]
            (if (it % 2 == 0) p.x else p.y).toFloat()
        }
        gear = ClockCurve(centered(data[1]), 360)
        guides = data[2].split('M').drop(1).map { ClockCurve(centered("M$it"), 215) }.toTypedArray()
        lit = pins(data[6], 10.5)
        dark = pins(data[5], 4.0)
        dust = DoubleArray(312 * 4) { next() }
        // Fixed groups let the LEDs fade at slightly different times without
        // moving their centres or creating random noise from frame to frame.
        litGroups = lit.groupBy { (it.u * 8).toInt() }.values.map { points(it.toTypedArray()) }.toTypedArray()
        darkPoints = points(dark)
    }
}

/** Motion in the intro's centred 1060 × 2310 coordinate system. */
internal class IntroClock(context: Context) {
    private val mark = ClockMark(context)
    private val camera = ClockCamera()
    private val cover = Path()
    private val discX = DoubleArray(240) { cos(it * TAU / 240) }
    private val discY = DoubleArray(240) { sin(it * TAU / 240) }
    private val tileRadius = DoubleArray(240) {
        494.0 / (abs(discX[it]).pow(4.8) + abs(discY[it]).pow(4.8)).pow(1.0 / 4.8)
    }
    private val tile = Path().also { platePath(it, 1.0) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val metal = material(459f, 0x9096a7, 0xffffff, 0x7386a9, 0x30384d, 0xa3b2cb, 0xffdbbe)
    private val glass = material(476f, 0x42495e, 0x1a1c23, 0x111217, 0x14151a, 0x25252a, 0x34384e)
    private val wheel = material(365f, 0x464b58, 0x31313c, 0x121317, 0x2f2f36, 0x3b3c43)
    private val light = material(328f, 0xdaf1ff, 0xfffcf5, 0xf6f4eb, 0xffe2d9)
    private val hub = material(260f, 0x393a43, 0x141722, 0x0c0d13, 0x111216, 0x222838)
    private val ambient = glow(0x7da1f9, 122)
    private val tip = glow(0xe1edff, 105)
    private val warmTip = glow(0xffd2a6, 84)
    private val redGlow = glow(0xff3116, 82)
    private val reflection = glow(0xffdec9, 97)
    private val pivot = glow(0xff5b35, 71)
    private var time = 0.0
    private var separate = 0.0
    private var depth = 0.0
    private var angle = 0.0
    private var emerge = 0.0
    private var tick = 0.0
    private var warm = 0.0

    private fun brush(color: Int, alpha: Double, width: Double = 0.0, shader: Shader? = null): Paint {
        paint.shader = shader
        paint.color = color or 0xff000000.toInt()
        paint.alpha = (255 * alpha).roundToInt().coerceIn(0, 255)
        if (width > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width.toFloat()
        } else {
            paint.style = Paint.Style.FILL
        }
        return paint
    }

    private fun Canvas.disc(x: Double, y: Double, r: Double, color: Int, opacity: Double = 1.0) {
        if (opacity > .0019 && r > 0.0) drawCircle(x.toFloat(), y.toFloat(), r.toFloat(), brush(color, opacity))
    }

    private fun Canvas.halo(x: Double, y: Double, r: Double, shader: Shader, opacity: Double) {
        if (opacity < .002 || r <= 0.0) return
        val saved = save()
        translate(x.toFloat(), y.toFloat())
        scale(r.toFloat(), r.toFloat())
        drawCircle(0f, 0f, 1f, brush(0xffffff, opacity, shader = shader))
        restoreToCount(saved)
    }

    private inline fun Canvas.plane(z: Double, draw: Canvas.() -> Unit) {
        val saved = save()
        concat(camera.plane(z))
        draw()
        restoreToCount(saved)
    }

    private fun Canvas.edge(r: Float, z: Double, width: Double, alpha: Double) {
        plane(z) { drawCircle(0f, 0f, r, brush(0xffffff, alpha, width, metal)) }
    }

    private fun platePath(path: Path, amount: Double) {
        path.rewind()
        for (j in tileRadius.indices) {
            val r = mix(408.0, tileRadius[j], amount)
            val x = (discX[j] * r).toFloat()
            val y = (discY[j] * r).toFloat()
            if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    fun draw(canvas: Canvas, seconds: Float, idleSeconds: Float, settle: Float = 0f) {
        val t = seconds.toDouble().coerceIn(0.0, 9.0)
        val saved = canvas.save()
        // Once the hand has docked there are no perspective transforms or
        // moving particles. The final zoom uses the original vector paths.
        if (t >= 6.46) {
            val end = if (t >= 7.81) 1.0 else collapse(t)
            val size = (.978 - .466 * end).toFloat()
            canvas.translate(0f, (-59 - 150 * end).toFloat())
            canvas.scale(size, size)
            // The parent takes over the same tile at 8.02s to reveal the full window.
            if (seconds < IntroTiming.Plate) {
                canvas.halo(0.0, 0.0, 898.0, ambient, .089 * (1 - .76 * end) * (1 - ease(6.46, 7.93, t)))
                canvas.drawPath(tile, brush(0x202022, 1.0))
                canvas.drawPath(tile, brush(0xffffff, .08 * (1 - ease(6.46, 7.93, t)), 1.68, metal))
            }
            canvas.markAtRest(idleSeconds.toDouble().coerceAtLeast(0.0), 1.0 - settle)
        } else {
            time = t
            canvas.assemble()
        }
        canvas.restoreToCount(saved)
    }

    private fun Canvas.assemble() {
        val t = time
        val pull = ease(.36, 2.32, t)
        separate = ease(2.53, 3.49, t) * (1 - ease(3.58, 5.02, t))
        val fixed = ease(3.75, 5.68, t)
        val snap = bell(t - 5.85, .105)
        val end = collapse(t)
        val zoom = lens(t) - .466 * end
        val pitch = 1.03 * (1 - ease(1.12, 2.81, t)) + .72 * separate - .058 * bell(t - 4.86, .38)
        val yaw = -.376 * (1 - pull) + .32 * separate
        val roll = -.44 * (1 - pull) - .12 * separate
        camera.set(pitch, yaw, roll, zoom)
        depth = 41 * (1 - fixed) + 241 * separate
        angle = rotor(t)
        val radius = 339 + 71 * ease(3.27, 4.62, t) * (1 - ease(5.06, 5.83, t)) +
            (263 * sqrt(2.0) - 339) * fixed
        val redDepth = depth * (.285 + .524 * separate) + 7 * (1 - fixed)
        camera.polar(radius, angle, redDepth)
        val ride = 1 - ease(.55, 2.22, t)
        translate((-camera.x * ride).toFloat(),
            (-camera.y * ride - 59 * pull - 150 * end + 27 * separate).toFloat())
        emerge = smooth(.145, .927, t)
        tick = emerge * (1 - ease(3.48, 4.85, t))
        warm = ease(4.37, 5.51, t)
        halo(0.0, 0.0, 898 * zoom, ambient, emerge * (.089 + .116 * separate + .155 * snap) * (1 - .76 * end))
        outerDust()
        dial()
        teethAndGuides()
        face()
        redHand(radius, redDepth, fixed, snap)
    }

    private fun Canvas.outerDust() {
        val t = time
        val strength = ease(.79, 2.51, t) * (1 - ease(4.21, 5.775, t))
        if (strength <= .002) return
        val dust = mark.dust
        for (i in dust.indices step 4) {
            val a = dust[i]
            val b = dust[i + 1]
            val c = dust[i + 2]
            val d = dust[i + 3]
            val k = ease(2.64 + .8 * d, 4.87 + .49 * b, t)
            val r = (490 + 332 * b * b + 145 * c) * (1 - k) + k * (200 + d * 256)
            camera.polar(r, a * TAU + .17 * t + .15 * b + k * 1.89, (c - .5) * 653)
            val alpha = .097 + .34 * (.5 + .5 * cos(a * 34 + c + 5.92 * t))
            disc(camera.x, camera.y, camera.scale * (.84 + 2.76 * c), IVORY, strength * alpha * (1 - k * .77))
        }
    }

    private fun Canvas.dial() {
        val z = -depth * .939
        val shell = ease(3.18, 5.56, time)
        platePath(cover, shell)
        plane(z) {
            if (warm < 1) drawPath(cover, brush(0xffffff, .81 * emerge, shader = glass))
            if (warm > 0) drawPath(cover, brush(0x202022, warm))
            drawPath(cover, brush(0xffffff, emerge * (.51 - .43 * warm), 1.68, metal))
        }
        if (tick < .002) return
        edge(394f, z + 4, 1.5, .25 * tick)
        edge(409f, -depth * .6, 2.0, .28 * tick)
        edge(396f, -depth * .54, 7.7, .12 * tick)
        edge(438f, z, 1.33, .36 * tick)
        val theta = -PI * .5 + .135 * separate
        for (j in 0 until 120) {
            val a = theta + j * TAU / 120
            camera.polar(454.0, a, z)
            val lightUp = .5 + .5 * cos(7.2 * time - j * TAU / 120)
            disc(camera.x, camera.y, camera.scale * (if (j % 10 == 0) 3.9 else 1.89), IVORY,
                tick * (.27 + .48 * lightUp))
            if (j % 2 == 0) {
                val major = j % 10 == 0
                val pulse = bell(2 * sin((a - angle) * .5), .23)
                val length = if (major) 31 else 9
                camera.polar(388.0, a, z + 3)
                val x = camera.x.toFloat()
                val y = camera.y.toFloat()
                val width = camera.scale * if (major) 4.6 else 2.08
                camera.polar(388.0 - length - 13 * pulse, a, z + 3)
                drawLine(x, y, camera.x.toFloat(), camera.y.toFloat(),
                    brush(IVORY, tick * ((if (major) .79 else .48) + pulse * .45), width))
            }
        }
    }

    private fun Canvas.teethAndGuides() {
        if (emerge <= .002) return
        val t = time
        val mid = -.12 * depth
        val outer = ease(3.06, 5.54, t)
        val spin = -.74 * (1 - ease(1.14, 2.81, t)) + .25 * separate +
            TAU / 9 * (ease(3.92, 5.13, t) - 1)
        val wave = 14 * bell(t - 4.625, .48)
        mark.gear.morph(t, spin, outer, separate, wave)
        val body = mark.gear.trace(1.0, closed = true)
        plane(mid) {
            if (warm < .999) drawPath(body, brush(0xffffff, .94 * emerge, shader = wheel))
            if (warm > .001) drawPath(body, brush(0x303033, warm))
            if (warm < .999) drawPath(body, brush(0xffffff, .5 * emerge * (1 - warm), 1.6, metal))
        }
        if (separate > .002) for (j in 1..2) {
            plane(mid - depth * (.22 * j)) {
                drawPath(body, brush(0xffffff, .055 * separate, shader = metal))
                drawPath(body, brush(0xffffff, .51 * separate, 1.4, metal))
            }
        }

        // Under the camera the channels have a common circular radius. As
        // the planes fold in, each one recovers its own original centreline.
        val width = 31.84 + 9.16 * ease(3.77, 5.61, t)
        for (j in mark.guides.indices) {
            val line = mark.guides[j]
            line.morph(t, spin, outer, separate, wave)
            val z = depth * (.104 + separate * (j + .25) * .086)
            val ink = ease(.49 + .45 * j, 1.78 + .501 * j, t)
            val off = ease(2.97 + .092 * j, 3.85 + .12 * j, t)
            val right = ease(3.55 + .284 * j, 4.93 + .372 * j, t)
            val full = line.trace(1.0)
            if (warm < .999) plane(z - 2) {
                drawPath(full, brush(0x08090b, .82 * emerge * (1 - warm), width + 7.1))
            }
            if (right < .999) {
                plane(z) { drawPath(full, brush(0x393a43, emerge, width)) }
                if (ink > .0001) {
                    val path = if (ink >= 1.0) full else line.trace(ink)
                    plane(z + 1) { channel(path, width, emerge * (1 - .833 * off), light) }
                    if (ink < 1.0) {
                        camera.project(line.tipX, line.tipY, z)
                        halo(camera.x, camera.y, 122 * camera.scale, tip, .74 * sin(PI * ink))
                    }
                }
            }
            if (right > .0001) {
                val path = if (right >= 1.0) full else line.trace(right)
                plane(z + 1) { channel(path, width, 1.0, null) }
                if (right < 1.0) {
                    val headLight = sin(right * PI)
                    camera.project(line.tipX, line.tipY, z)
                    disc(camera.x, camera.y, 10 * camera.scale, RED, headLight)
                    halo(camera.x, camera.y, 153 * camera.scale, warmTip, .65 * headLight)
                }
            }
        }
    }

    private fun Canvas.channel(path: Path, width: Double, strength: Double, color: Shader?) {
        if (warm < .99) {
            drawPath(path, brush(0xffffff, .085 * strength * (1 - warm), width * 2.08, metal))
            drawPath(path, brush(0xffffff, .138 * strength * (1 - warm), width * 1.328, metal))
        }
        drawPath(path, brush(IVORY, strength, width, color))
    }

    private fun Canvas.face() {
        val t = time
        val top = depth * .964
        val led = ease(.4, 1.35, t)
        val lift = 1 - ease(2.94, 4.201, t)
        if (led > .001 && tick > .001) {
            edge(251f, top - 11, 4.33, .18 * tick)
            edge(247f, top, 3.0, .55 * tick)
        }
        plane(top) {
            if (warm < 1) drawCircle(0f, 0f, 247f, brush(0xffffff, emerge, shader = hub))
            if (warm > 0) drawCircle(0f, 0f, 247f, brush(0x141416, warm))
        }
        if (tick > .001) {
            for (j in 0 until 60) {
                val a = -PI * .5 + j * TAU / 60
                camera.polar(224.0, a, top + 1)
                if (j % 5 == 0) {
                    val x = camera.x.toFloat()
                    val y = camera.y.toFloat()
                    val w = camera.scale * 4.9
                    camera.polar(210.0, a, top + 1)
                    drawLine(x, y, camera.x.toFloat(), camera.y.toFloat(), brush(IVORY, .88 * tick, w))
                } else disc(camera.x, camera.y, 1.98 * camera.scale, IVORY, .53 * tick)
            }
        }
        val bend = 1 - ease(3.63, 4.942, t)
        for (j in 0 until mark.dark.size + mark.lit.size) {
            val dark = j < mark.dark.size
            if (!dark && tick <= .001) break
            val pin = if (dark) mark.dark[j] else mark.lit[j - mark.dark.size]
            val dist = pin.radius
            val k = mix(1.0, 1.028 - .05 * dist / 220, bend)
            camera.project(pin.x * k, pin.y * k, top + 12 * bend * cos(dist * .0064))
            if (tick > .001) {
                val pulse = bell(dist - (t - 1.25) * 183, 32.0) + .75 * bell(dist - 206 + (t - 2.88) * 257, 32.0)
                disc(camera.x, camera.y, camera.scale * (2.65 + pulse * 2.2), IVORY, (.137 + pulse * .47) * tick)
            }
            if (dark) disc(camera.x, camera.y, camera.scale * 4, 0x303033, 1 - lift)
        }
        if (lift > .001 && led > .001) {
            val alpha = lift * led
            hand(-2.616 + .061 * angle, 113.0, 17.8, IVORY, top + 16, lift, alpha)
            hand(-.62 + .18 * angle, 167.0, 13.24, IVORY, top + 20, lift, alpha)
            hand(angle, 203.0, 5.14, RED, top + 24, lift, alpha)
            camera.project(0.0, 0.0, top + 29)
            disc(camera.x, camera.y, 14 * camera.scale, RED, alpha)
            disc(camera.x, camera.y, 5.7 * camera.scale, 0x131316, alpha)
            halo(camera.x, camera.y, 124 * camera.scale, pivot, alpha * .39 * (1 - lift))
        }

        val wink = bell(t - 6.104, .066)
        val rise = ease(2.96, 3.99, t)
        for (j in mark.lit.indices) {
            val p = mark.lit[j]
            val seed = j.toDouble() / mark.lit.size
            val m = ease(2.96 + p.u * .91, 4.66 + p.v * .552 + .49 * (p.y + 120) / 240, t)
            val a = seed * TAU - .2 - .21 * t + 2.02 * m
            val flare = sin(PI * m)
            val r = 277 + 13 * sin(31 * seed + .386 * t) + 104 * rise + 138 * p.w * flare
            val x = mix(r * cos(a), p.x, m) + 31 * flare * sin(seed * 93 + 2.86 * t)
            val y = mix(r * sin(a), p.y, m) + 32 * flare * cos(3 * t + p.u * TAU) -
                13.5 * bell(t - 5.26 - .24 * p.x / 190, .15) * cos(p.x * .01)
            val z = mix(depth * .372, top, m) + flare * (186 * p.w + 44)
            camera.project(x, y, z)
            val lit = smooth(.67 + seed * 1.19, 1.23 + seed * 1.19, t)
            val lamp = .29 + .72 * bell(seed - (t - 1.07) * .695, .138)
            val radius = mix(2.83 + 1.16 * lamp, 10.5, m) + flare * 2.77
            disc(camera.x, camera.y, radius * camera.scale, IVORY, lit * mix(lamp, 1.0, rise))
        }
        if (wink > .004) plane(top) {
            disc(72.0, 24.0, 10.5 * wink, IVORY)
            disc(96.0, 24.0, 10.5 * wink, IVORY)
        }
    }

    private fun Canvas.hand(a: Double, length: Double, width: Double, color: Int, z: Double,
                            lift: Double, opacity: Double) {
        camera.polar(if (color == RED) -41 * lift else 0.0, a, z)
        val x = camera.x.toFloat()
        val y = camera.y.toFloat()
        camera.polar(length * lift, a, z)
        val u = camera.x.toFloat()
        val v = camera.y.toFloat()
        val shift = (5 * camera.scale).toFloat()
        drawLine(x, y + shift, u, v + shift, brush(0x030406, .25 * opacity, (width + 5) * camera.scale))
        drawLine(x, y, u, v, brush(color, opacity, width * camera.scale))
    }

    private fun Canvas.redHand(r: Double, z: Double, fixed: Double, snap: Double) {
        val t = time
        camera.polar(r, angle, z)
        val x = camera.x
        val y = camera.y
        val bead = mix(17.0, camera.scale * mix(21.0, 36.0, fixed) + snap * 4.61, ease(.04, .565, t))
        val energy = ease(.08, .61, t) * (1 - .62 * warm)
        if (t > .1 && t < 5.93) {
            val width = .38 * ease(.133, .85, t) * (1 - ease(5.36, 5.84, t)) + .51 * bell(t - 4.672, .54)
            for (j in 1..23) {
                val k = j / 24.0
                camera.polar(r, angle - width * k, z)
                disc(camera.x, camera.y, bead * (1 - k), RED, .086 * (1 - k) * energy)
            }
        }
        halo(x, y, bead * 4.53, redGlow, .545 * energy)
        disc(x, y, bead, RED)
        halo(x - .215 * bead, y - .34 * bead, bead * .772, reflection, .6 * energy * (1 - warm))
        if (t > 5.69 && t < 6.46) {
            val q = 1 - ratio(5.72, 6.41, t)
            drawCircle(x.toFloat(), y.toFloat(), (33 + (1 - q * q * q) * 119).toFloat(),
                brush(RED, bell(t - 5.94, .125) * .71, 2.7))
        }
    }

    private fun Canvas.markAtRest(idle: Double, motion: Double) {
        drawPath(mark.gear.path, brush(0x303033, 1.0))
        val gain = ease(0.0, .58, idle) * motion
        val lap = (idle % (2.0 * IntroTiming.RingStroke)).toFloat()
        val tail = IntroTiming.ringTurns(lap, head = false).toDouble()
        val head = IntroTiming.ringTurns(lap, head = true).toDouble()
        for (guide in mark.guides) {
            drawPath(guide.path, brush(IVORY, 1.0 - .64 * gain, 41.0))
            if (gain > 0.0) guide.light(this, tail, head, brush(IVORY, gain, 41.0))
        }
        disc(0.0, 0.0, 247.0, 0x141416)
        drawPoints(mark.darkPoints, brush(0x303033, 1.0, 8.0))
        val phase = TAU * idle / IntroTiming.DotPeriod
        val depth = .21 * ease(0.0, 2.0, idle) * motion
        for (i in mark.litGroups.indices) {
            val brightness = 1.0 - depth * (1.0 - cos(phase - i * .30))
            drawPoints(mark.litGroups[i], brush(IVORY, brightness, 21.0))
        }
        halo(263.0, -263.0, 36 * 4.53, redGlow, .545 * .38)
        disc(263.0, -263.0, 36.0, RED)
    }
}
