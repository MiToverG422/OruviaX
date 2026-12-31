package com.mi.oruviax.ui.intro

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.PathParser
import androidx.core.graphics.withSave
import com.mi.oruviax.R
import com.mi.oruviax.ui.intro.IntroTiming.Collect
import com.mi.oruviax.ui.intro.IntroTiming.Dial
import com.mi.oruviax.ui.intro.IntroTiming.Fresh
import com.mi.oruviax.ui.intro.IntroTiming.Greeting
import com.mi.oruviax.ui.intro.IntroTiming.NewSet
import com.mi.oruviax.ui.intro.IntroTiming.OldGone
import com.mi.oruviax.ui.intro.IntroTiming.Rewind
import com.mi.oruviax.ui.intro.IntroTiming.Write
import com.mi.oruviax.ui.intro.IntroTiming.ease
import com.mi.oruviax.ui.intro.IntroTiming.spring
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val IntroRed = 0xffff4938.toInt()
internal const val IntroInk = 0xfff7f5ed.toInt()

/** The moving hand is the boundary of the clip, so the names can never overlap. */
internal class IntroTitles(context: Context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val greeting = Line(context.getString(R.string.intro_greeting), 226f, 781f)
    private val fresh = Line(context.getString(R.string.intro_fresh), 105f, 776f)
    private val old = Line("ONextBox", 174f, 776f)
    private val mask = Path()
    private val sweepMatrix = Matrix()
    private val glint = LinearGradient(
        -480f, 0f, 480f, 0f,
        intArrayOf(IntroInk, 0xffdfe9ff.toInt(), 0xffbcd8ff.toInt(), 0xffefcbff.toInt(), 0xffffdabf.toInt(), IntroInk),
        null, Shader.TileMode.CLAMP,
    )
    private val accent = context.getColor(R.color.oruviax_wordmark_x)
    private val letters = context.introVectorPaths(R.drawable.oruviax_classic_wordmark).map { data ->
        PathParser.createPathFromPathData(data).apply { fillType = Path.FillType.EVEN_ODD }
    }
    private val dx = FloatArray(96) { cos(it * PI / 48).toFloat() }
    private val dy = FloatArray(96) { sin(it * PI / 48).toFloat() }
    private val markers = FloatArray(60 * 4)

    private class Line(val text: String, size: Float, maxWidth: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = size
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            textAlign = Paint.Align.CENTER
            color = IntroInk
            textSize *= (maxWidth / measureText(text)).coerceAtMost(1f)
        }
        val halfWidth = paint.measureText(text) / 2f
        private val baseline = -(paint.descent() + paint.ascent()) * .5f

        fun draw(c: Canvas, y: Float, alpha: Float) {
            paint.alpha = opacity(alpha)
            c.drawText(text, 0f, y + baseline, paint)
        }
    }

    fun draw(c: Canvas, t: Float) {
        if (t < Greeting) return
        if (t < Dial) welcome(c, t) else changeName(c, t)
    }

    private fun welcome(c: Canvas, t: Float) {
        val age = t - Greeting + .28f
        val appear = ease(.28f, 1.26f, age)
        val exit = ease(3.46f, 4.72f, age)
        val progress = spring(age - .28f, 5.3f, .74f)
        val scale = (.79f + .21f * progress) * (1f - .37f * exit)
        val wave = ease(0f, 2.14f, age)
        paint.color = IntroInk
        paint.style = Paint.Style.FILL
        if (wave < 1f) {
            for (j in 0..3) {
                val r = 98f + wave * (550f + j * 74f)
                paint.alpha = opacity(.5f * (1f - wave) * appear)
                for (i in dx.indices) c.drawCircle(dx[i] * r, dy[i] * r, 4.2f - j * .47f, paint)
            }
        }
        paint.alpha = opacity(.42f * appear * (1f - exit))
        paint.strokeWidth = 3.3f
        for (i in -14..14) {
            val x = i * 30f
            val h = (if (i % 7 == 0) 17 else 6) + 12f * (1f + sin(age * 3.2f + i * .4f))
            for (j in -1..1 step 2) c.drawLine(x, j * 388f, x, j * (388f + h), paint)
        }
        c.withSave {
            translate(-18f, -125f * exit + 64f * (1f - progress))
            scale(scale, scale)
            greeting.draw(this, 0f, appear * (1f - ease(3.44f, 4.35f, age)))
        }
        val travel = ease(.17f, 1.71f, age)
        val x = (greeting.halfWidth + 24f) * travel + 74f * sin(travel * PI.toFloat())
        val y = greeting.paint.textSize * .28f * travel - 222f * sin(travel * PI.toFloat())
        red(c, x * (1f - exit), y * (1f - exit), 17f + 10f * (1f - travel), ease(.28f, .55f, age))
    }

    private fun changeName(c: Canvas, t: Float) {
        val entry = spring(t - Dial, 5.6f, .82f)
        val dialAlpha = ease(Dial, Dial + .83f, t) * (1f - ease(NewSet + .12f, Fresh + .13f, t))
        val sweep = IntroTiming.sweep(t)
        val angle = -90f - 360f * sweep
        val rad = angle * (PI.toFloat() / 180f)
        val x = cos(rad)
        val y = sin(rad)
        val radius = 450f * entry
        if (dialAlpha > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.82f
            paint.color = IntroInk
            paint.alpha = opacity(dialAlpha * .33f)
            c.drawCircle(0f, 0f, (radius - 18f).coerceAtLeast(0f), paint)
            paint.strokeWidth = 3f
            paint.alpha = opacity(dialAlpha * .54f)
            for (i in 0..59) {
                val a = i * PI.toFloat() / 30
                val u = cos(a)
                val v = sin(a)
                val r0 = radius - if (i % 5 == 0) 6f else 0f
                val r1 = radius + if (i % 5 == 0) 23f else 9f
                markers[4 * i] = u * r0
                markers[4 * i + 1] = v * r0
                markers[4 * i + 2] = u * r1
                markers[4 * i + 3] = v * r1
            }
            c.drawLines(markers, paint)
            paint.style = Paint.Style.FILL
        }
        if (t < OldGone) {
            sector(c, -90f, 360f * (1f - sweep)) {
                val enter = spring(t - Dial - .26f, 5.4f, .81f)
                val k = .78f + .22f * enter
                c.scale(k, k)
                old.draw(c, 54f * (1f - enter), ease(Dial + .24f, Dial + 1.12f, t))
            }
        } else if (t >= Write) {
            val move = ease(Fresh, Fresh + .97f, t)
            val end = ease(Collect, IntroTiming.Clock - .18f, t)
            sector(c, angle, 360f * (sweep - 1f)) {
                wordmark(c, -98f * move * (1f - end), 751f * (1f - move * .055f) * (1f - end))
            }
            if (move > 0f) {
                val f = ease(Fresh + .25f, Collect + .49f, t)
                sweepMatrix.setTranslate(-784f + 1648f * f, 0f)
                glint.setLocalMatrix(sweepMatrix)
                fresh.paint.shader = glint
                val curve = spring(t - Fresh - .22f, 6.09f, .78f)
                val show = ease(Fresh + .19f, Fresh + .93f, t)
                c.withSave {
                    translate(0f, 147f * (1f - end) + (1f - curve) * 85f)
                    val factor = 1f - .48f * end
                    scale(factor, factor)
                    fresh.draw(this, 0f, show * (1f - ease(Collect, Collect + .9f, t)))
                }
                val hop = ease(Fresh + .62f, Fresh + 1.21f, t)
                red(c, (fresh.halfWidth + 44f) * (1f - end), 177f * (1f - end) - 93f * sin(hop * PI.toFloat()), 17f, hop)
            }
        }
        if (t <= Fresh + .14f) {
            val hand = ease(Rewind - .3f, Rewind + .51f, t) * (1f - ease(NewSet - .45f, NewSet + .19f, t))
            paint.color = IntroRed
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            paint.alpha = opacity(hand)
            c.drawLine(-76f * x, -76f * y, x * radius, y * radius, paint)
            c.drawArc(-radius, -radius, radius, radius, angle, 31f * hand, false, paint)
            red(c, 0f, 0f, 14f, hand)
            red(c, x * radius, y * radius, 17f, 1f - ease(NewSet + .1f, Fresh + .1f, t))
        }
    }

    private inline fun sector(c: Canvas, angle: Float, arc: Float, draw: () -> Unit) {
        if (arc <= 0f) return
        c.withSave {
            if (arc < 359.999f) {
                mask.rewind()
                mask.moveTo(0f, 0f)
                mask.arcTo(-520f, -520f, 520f, 520f, angle, arc, false)
                mask.close()
                clipPath(mask)
            }
            draw()
        }
    }

    private fun red(c: Canvas, x: Float, y: Float, r: Float, alpha: Float) {
        paint.style = Paint.Style.FILL
        paint.color = IntroRed
        paint.alpha = opacity(alpha)
        c.drawCircle(x, y, r, paint)
    }

    fun signature(c: Canvas, seconds: Float) {
        if (seconds <= 6.76f) return
        wordmark(c, 202f + 448f * (1f - ease(6.36f, 7.64f, seconds)), 618f, seconds)
    }

    private fun wordmark(c: Canvas, y: Float, width: Float, stamp: Float = 9f) {
        if (width < 1f) return
        c.withSave {
            translate(0f, y)
            scale(width / 462f, width / 462f)
            translate(-231f, -48f)
            paint.style = Paint.Style.FILL
            for (i in letters.indices) {
                val age = stamp - 6.76f - i * .083f
                if (age <= 0f) continue
                val bounce = 1f - spring(age, 8.88f, .746f)
                withSave {
                    translate((i - 3) * bounce * 15f, bounce * 58f)
                    paint.color = if (i == letters.lastIndex) accent else IntroInk
                    paint.alpha = opacity(ease(0f, .51f, age))
                    drawPath(letters[i], paint)
                }
            }
        }
    }

    private companion object {
        fun opacity(a: Float) = (255 * a).toInt().coerceIn(0, 255)
    }
}
