package com.mi.oruviax.ui.winter

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withSave
import kotlin.math.*
import kotlin.random.Random

/** Cached, dp-space drawing primitives. No bitmap, blur pass or per-particle composable. */
internal class SnowPainter(private val dark: Boolean) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private fun snowPaint(mid: Int, rim: Int) = Paint(brush).apply {
        shader = RadialGradient(-.27f, -.39f, 1.47f,
            intArrayOf(White, mid, rim), floatArrayOf(0f, .58f, 1f),
            Shader.TileMode.CLAMP)
    }
    private val spheres = arrayOf(
        snowPaint(0xfff7fbff.toInt(), 0xffc8dded.toInt()),
        snowPaint(0xffe7f6ff.toInt(), 0xffacd6ee.toInt()),
        snowPaint(0xfff5f6ff.toInt(), 0xffc5cde9.toInt()),
        snowPaint(0xffeaf9fa.toInt(), 0xffb7dae4.toInt()),
    )
    // Unit-radius paths stay attached to the rolling ball. The light source stays overhead.
    private val ridges = Path().apply {
        moveTo(-.71f, .05f)
        cubicTo(-.43f, .42f, -.24f, .10f, .04f, .34f)
        quadTo(.24f, .50f, .54f, .36f)
        moveTo(-.48f, .46f)
        quadTo(-.29f, .45f, -.11f, .60f)
        moveTo(.27f, -.51f)
        quadTo(.52f, -.57f, .64f, -.31f)
    }
    private val facets = Path().apply {
        fun shard(x: Float, y: Float, size: Float) {
            moveTo(x, y - size)
            lineTo(x + size * .71f, y)
            lineTo(x, y + size)
            lineTo(x - size * .71f, y)
            close()
        }
        shard(.43f, .28f, .14f)
        shard(.23f, .46f, .065f)
        shard(.59f, .05f, .05f)
        shard(-.42f, -.10f, .09f)
        shard(-.25f, -.25f, .055f)
    }
    private val snow = Path()
    private val chunkPaint = snowPaint(0xffe0effb.toInt(), 0xffa4c4df.toInt())
    private val rotation = Matrix()
    private val rotated = Path()
    private val contours = Array(9) { snowContour(it) }
    private val chunks = arrayOf(
        Path().apply {
            moveTo(-.96f, .08f)
            quadTo(-.96f, -.50f, -.46f, -.51f)
            quadTo(-.16f, -1.16f, .32f, -.72f)
            lineTo(.89f, -.11f)
            quadTo(1.05f, .40f, .41f, .40f)
            quadTo(.14f, 1.12f, -.55f, .68f)
            close()
        },
        Path().apply {
            moveTo(-.97f, -.28f)
            quadTo(-.45f, -.81f, -.04f, -.52f)
            lineTo(.56f, -.64f)
            quadTo(1.18f, -.32f, .88f, .31f)
            lineTo(.17f, .70f)
            quadTo(-.40f, .92f, -.50f, .32f)
            quadTo(-1.03f, .19f, -.97f, -.28f)
            close()
        },
        Path().apply {
            moveTo(-.72f, -.49f)
            lineTo(.14f, -.91f)
            quadTo(.60f, -.96f, .58f, -.36f)
            quadTo(1.26f, .19f, .55f, .50f)
            lineTo(-.17f, .93f)
            quadTo(-.60f, 1.02f, -.64f, .38f)
            quadTo(-1.13f, -.08f, -.72f, -.49f)
            close()
        },
    )
    private var previous: SnowBank? = null
    private var revision = -1
    private val crystal = Path().apply {
        for (i in 0..5) {
            val x = cos(i * PI / 3).toFloat()
            val y = sin(i * PI / 3).toFloat()
            moveTo(0f, 0f)
            lineTo(x, y)
            moveTo(x * .78f + y * .22f, y * .78f - x * .22f)
            lineTo(x * .5f, y * .5f)
            lineTo(x * .78f - y * .22f, y * .78f + x * .22f)
        }
    }

    private fun fill(color: Int): Paint {
        brush.style = Paint.Style.FILL
        brush.color = color
        return brush
    }

    private fun stroke(color: Int, width: Float): Paint {
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = width
        brush.color = color
        return brush
    }

    // Separate paints keep the tint, stroke style and highlights out of the per-flake loop.
    private val flake = Paint(brush).apply {
        color = if (dark) 0xfff4faff.toInt() else 0xff7698bb.toInt()
    }
    private val streak = Paint(flake).apply { style = Paint.Style.STROKE }
    private val crystalStroke = Paint(streak).apply {
        strokeWidth = .16f
        alpha = flakeAlpha(215)
    }
    private val highlight = if (dark) null else Paint(brush).apply { color = 0xdaffffff.toInt() }

    private fun flakeAlpha(alpha: Int) = if (dark) alpha else (alpha * .75f).toInt()

    fun drawFlakes(canvas: Canvas, field: Snowfall, top: Float, bottom: Float) {
        for (i in 0 until field.count) {
            val f = field.flakes[i]
            val r = f.size
            // The longest streak reaches 1.575 radii including its round cap. Keep an AA margin.
            val reach = 2f * r + 2f
            if (f.y + reach < top || f.y - reach > bottom) continue
            if (f.kind != 3) {
                val paint = if (f.kind == 1) streak else flake
                paint.alpha = flakeAlpha(min(201, 80 + (r * 82).toInt()))
            }
            when (f.kind) {
                0 -> canvas.drawCircle(f.x, f.y, r * .88f, flake)
                1 -> {
                    streak.strokeWidth = r * 1.15f
                    val dx = f.vx / f.speed * r
                    canvas.drawLine(f.x - dx, f.y - r, f.x + dx, f.y + r, streak)
                }
                else -> canvas.withSave {
                    translate(f.x, f.y)
                    rotate(f.phase * 57.29578f)
                    if (f.kind == 3) {
                        scale(r, r)
                        drawPath(crystal, crystalStroke)
                    } else {
                        drawOval(-r, -r * .65f, r, r * .65f, flake)
                    }
                }
            }
            if (highlight != null && f.kind != 3) canvas.drawCircle(f.x, f.y - r * .32f, r * .55f, highlight)
        }
    }

    fun drawBank(canvas: Canvas, bank: SnowBank) {
        if (previous !== bank || revision != bank.revision) {
            rebuild(bank)
            previous = bank
            revision = bank.revision
        }
        canvas.drawPath(snow, stroke(if (dark) 0x46203249 else 0x627090aa, .92f))
        canvas.drawPath(snow, fill(if (dark) 0xfff1f6fa.toInt() else White))
        for (i in bank.balls.indices) {
            val ball = bank.balls[i]
            if (ball.hidden) continue
            canvas.withSave {
                translate(ball.x, ball.y)
                if (bank.held === ball && bank.dragging) scale(1.09f, 1.09f)
                if (ball.squash > 0f) {
                    scale(1f + .64f * ball.squash, 1f - ball.squash, 0f, ball.radius)
                }
                if (ball.isSnowman) drawSnowman(ball) else drawBall(ball)
            }
        }
        for (i in bank.puffs.indices) {
            val puff = bank.puffs[i]
            if (puff.life <= 0f) continue
            if (puff.chunk) {
                // Keep fragments solid until they rejoin the bank. Rotate the contour, not its light.
                val opacity = min(1f, puff.life * 5f)
                rotation.setRotate(puff.spin * 57.29578f)
                chunks[i % chunks.size].transform(rotation, rotated)
                canvas.withSave {
                    translate(puff.x, puff.y)
                    scale(puff.radius, puff.radius)
                    if (!dark) {
                        stroke(0xff6793b4.toInt(), .72f / puff.radius).alpha = (156f * opacity).toInt()
                        drawPath(rotated, brush)
                    }
                    chunkPaint.alpha = (255f * opacity).toInt()
                    drawPath(rotated, chunkPaint)
                }
                continue
            }
            val r = puff.radius * (.5f + .5f * puff.life)
            if (!dark) {
                fill(0xff81a6c4.toInt()).alpha = (180f * puff.life).toInt()
                canvas.drawCircle(puff.x, puff.y + r * .26f, r, brush)
            }
            fill(White).alpha = (238f * puff.life).toInt()
            canvas.drawCircle(puff.x, puff.y, r, brush)
        }
    }

    private fun rebuild(bank: SnowBank) {
        snow.rewind()
        // Do not leave a continuous white outline across a swept, bare strip.
        var i = 0
        while (i <= bank.lastIndex) {
            if (bank.depthAt(i) == 0f) {
                i++
                continue
            }
            val first = (i - 1).coerceAtLeast(0)
            while (i <= bank.lastIndex && bank.depthAt(i) > 0f) i++
            val last = min(i, bank.lastIndex)
            var x = bank.xAt(first)
            var y = bank.base(x) - bank.depthAt(first)
            snow.moveTo(x, y)
            for (j in first + 1..last) {
                val next = bank.xAt(j)
                val level = bank.base(next) - bank.depthAt(j)
                snow.quadTo(x, y, (next + x) * .5f, (level + y) * .5f)
                x = next
                y = level
            }
            snow.lineTo(x, y)
            for (j in last downTo first) {
                val bottomX = bank.xAt(j)
                snow.lineTo(bottomX, bank.base(bottomX) + .85f)
            }
            snow.close()
        }
    }

    // Short flats and softened, irregular corners on a unit ball. Build the paths once,
    // keeping the middle of each flat close to the contact radius used by the physics.
    private fun snowContour(seed: Int): Path {
        val random = Random(seed)
        val count = 9 + seed % 3
        val sector = (2 * PI / count).toFloat()
        val x = FloatArray(count)
        val y = FloatArray(count)
        for (i in 0 until count) {
            val angle = sector * (i + (random.nextFloat() - .5f) * .1f)
            val radius = (.975f + random.nextFloat() * .042f) / cos(sector * .5f)
            x[i] = cos(angle) * radius
            y[i] = sin(angle) * radius
        }
        return Path().apply {
            moveTo((x.last() + x[0]) * .5f, (y.last() + y[0]) * .5f)
            for (i in 0 until count) {
                val prev = (i + count - 1) % count
                val next = (i + 1) % count
                val trim = .18f + random.nextFloat() * .16f
                lineTo(x[i] + (x[prev] - x[i]) * trim, y[i] + (y[prev] - y[i]) * trim)
                quadTo(x[i], y[i], x[i] + (x[next] - x[i]) * trim, y[i] + (y[next] - y[i]) * trim)
            }
            close()
        }
    }

    private fun Canvas.drawBall(b: Snowball, head: Boolean = false) {
        val r = if (head) b.head else b.radius
        val material = b.seed % spheres.size
        val angle = b.spin * 57.29578f
        val seed = if (head) b.seed + 5 else b.seed
        val turn = angle + (seed % 360) * 137.508f % 360f
        rotation.setRotate(turn)
        contours[seed % contours.size].transform(rotation, rotated)
        withSave {
            scale(r, r)
            // The whole snowman already sways. Undo only its tilt when shading the snow.
            if (b.isSnowman) rotate(-angle)
            drawPath(rotated, stroke(0x77607d9e, .85f / r))
            drawPath(rotated, spheres[material])
            if (!head && material != 0) withSave {
                rotate(turn)
                when (material) {
                    1 -> withSave {
                        translate(.41f, .17f)
                        scale(.25f, .25f)
                        drawPath(crystal, stroke(0x8880b5d5.toInt(), .18f))
                    }
                    2 -> drawPath(ridges, stroke(0x648ca2c6, .052f))
                    3 -> drawPath(facets, fill(0x8080bdd2.toInt()))
                }
            }
            if (b.flash > 0f) {
                fill(White).alpha = (96f * b.flash).toInt()
                drawPath(rotated, brush)
            }
        }
    }

    private fun Canvas.drawSnowman(b: Snowball) {
        val r = b.radius
        val h = b.head
        val y = -r - h * .69f
        val bounce = sin(b.reveal * PI).toFloat()
        scale(1f - .06f * bounce, 1f + .12f * bounce, 0f, r)
        rotate(b.spin * 57.29578f)
        for (side in -1..1 step 2) {
            val tip = side * r * 1.54f
            drawLine(side * r * .6f, -.32f * r, tip, -.9f * r, stroke(0xff945d3a.toInt(), 1.6f))
            drawLine(tip * .85f, -.75f * r, tip * .89f, -1.07f * r, brush)
        }
        drawBall(b)
        for (i in -1..1) drawCircle(0f, r * (.1f + .39f * i), .099f * r, fill(Coal))
        withSave {
            translate(0f, y)
            drawBall(b, head = true)
            for (side in -1..1 step 2) {
                drawCircle(side * h * .35f, -.16f * h, .123f * h, fill(Coal))
                drawOval(side * h * .55f - .16f * h, .05f * h, side * h * .55f + .16f * h, .26f * h,
                    fill(0xfff9b2ae.toInt()))
            }
            drawLine(.02f * h, .1f * h, .31f * h, .18f * h, stroke(0xffff852a.toInt(), h * .23f))
            for (i in -1..1) drawCircle(i * .19f * h, (.46f - abs(i) * .07f) * h, .065f * h, fill(Coal))
        }
        val scarf = y + h * .79f
        drawLine(-h * .76f, scarf, h * .76f, scarf, stroke(Red, h * .36f))
        drawLine(-h * .47f, scarf, -h * .72f, scarf + h * .77f, stroke(Red, h * .32f))
        if (b.reveal > 0f) for (i in 0..7) {
            val angle = i * PI / 4
            val d = r * (2.8f - b.reveal)
            drawCircle(cos(angle).toFloat() * d, y + sin(angle).toFloat() * d,
                1.8f * b.reveal, fill(0xffffce77.toInt()))
        }
    }

    private companion object {
        const val White = -1
        val Coal = 0xff29394c.toInt()
        val Red = 0xffe33444.toInt()
    }
}
