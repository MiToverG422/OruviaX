package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.season.Holiday
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HolidayArtworkTest {
    private val scope = CanvasDrawScope()

    private fun Bitmap.paintAtBaseline(w: Int, h: Int, art: Ornament): IntArray {
        eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(this)
        canvas.translate(2f, 2f)
        scope.draw(Density(3f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas),
            Size(w.toFloat(), h.toFloat()), art)
        return IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    }

    @Test fun fiveDifferentObjectsRestOnTheActualBottomEdge() {
        val tile = Bitmap.createBitmap(76, 76, Bitmap.Config.ARGB_8888)
        for (dark in listOf(true, false)) for (holiday in Holiday.entries) {
            val seen = mutableSetOf<Int>()
            val props = holiday.cardProps(dark)
            check(props.size == 5)
            props.forEachIndexed { index, art ->
                val id = "$holiday item=${index + 1} dark=$dark"
                val pixels = tile.paintAtBaseline(72, 72) { scale(3f, pivot = Offset.Zero) { art() } }
                check(seen.add(pixels.contentHashCode())) { "$id duplicate" }
                check((2..73).any { Color.alpha(pixels[73 * tile.width + it]) > 100 }) { "$id floats" }
                check((0..75).none { Color.alpha(pixels[74 * tile.width + it]) > 30 }) { "$id sinks" }
            }
        }
        tile.recycle()
    }

    @Test fun changingTheWidthKeepsTheSameBaseline() {
        val strip = Bitmap.createBitmap(1304, 64, Bitmap.Config.ARGB_8888)
        for (holiday in Holiday.entries) {
            val scene = holiday.trimArt(dark = false)
            // Include split screen, a phone at rest, the long-press stretch and a wider tablet.
            for (width in listOf(288, 624, 684, 1300)) {
                val pixels = strip.paintAtBaseline(width, 60, scene)
                for (section in 0..2) {
                    val start = 2 + section * width / 3
                    val end = 2 + (section + 1) * width / 3
                    check((start until end).any { Color.alpha(pixels[61 * strip.width + it]) > 80 }) {
                        "$holiday floats at width $width in section $section"
                    }
                }
                check((0 until width + 4).none { Color.alpha(pixels[62 * strip.width + it]) > 30 }) {
                    "$holiday sinks at width $width"
                }
            }
        }
        strip.recycle()
    }

    /** Render only our paths to an off-screen surface. No dependency on device theme or screen contents. */
    @Test fun artworkCoversTheEdgeInBothThemes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preview = InstrumentationRegistry.getArguments().getString("holidayPreview") == "true"
        val density = Density(2.5f)
        val cell = 930
        val pitch = 214
        val page = Bitmap.createBitmap(cell * 2, pitch * Holiday.entries.size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = 33f
        }
        val width = 830f
        val radius = 50f
        val mainWidth = with(density) { HolidayMainWidth.toPx() }
        val mainHeight = with(density) { HolidayMainHeight.toPx() }
        val trimHeight = with(density) { HolidayTrimHeight.toPx() }
        val mainX = width - radius + 11f * density.density - mainWidth
        val trimWidth = mainX - radius - 6f * density.density
        val base = 124
        for (dark in listOf(true, false)) for ((index, holiday) in Holiday.entries.withIndex()) {
            val x = if (dark) 0 else cell
            val y = index * pitch
            canvas.save()
            canvas.translate(x + 50f, y.toFloat())
            fun render(left: Float, w: Float, h: Float, draw: Ornament) {
                canvas.save()
                canvas.translate(left, base - h)
                scope.draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(w, h), draw)
                canvas.restore()
            }
            render(radius, trimWidth, trimHeight, holiday.trimArt(dark))
            val main = holiday.mainArt(dark)
            render(mainX, mainWidth, mainHeight) {
                scale(size.width / 80f, size.height / 52f, pivot = Offset.Zero) { main() }
            }
            val pixels = IntArray(cell * (base + 4))
            page.getPixels(pixels, 0, cell, x, y, cell, base + 4)
            // Require visible ink to the left, middle and right, including the hero at the corner.
            for (section in 0..3) {
                val occupied = (0 until base).any { row ->
                    val start = row * cell + 50 + section * width.toInt() / 4
                    (start until start + width.toInt() / 4).any { Color.alpha(pixels[it]) > 128 }
                }
                check(occupied) { "$holiday dark=$dark section=$section" }
            }
            check((0 until cell).all { Color.alpha(pixels[(base + 3) * cell + it]) == 0 }) { "$holiday overhang" }
            if (preview) {
                paint.color = if (dark) Color.BLACK else Color.rgb(248, 249, 252)
                paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OVER)
                canvas.drawRect(-50f, 0f, width + 50f, pitch.toFloat(), paint)
                paint.xfermode = null
                paint.color = if (dark) Color.rgb(38, 43, 58) else Color.rgb(222, 230, 248)
                canvas.save()
                canvas.clipRect(0f, base.toFloat(), width, pitch - 10f)
                canvas.drawRoundRect(0f, base.toFloat(), width, pitch + 60f, radius, radius, paint)
                paint.color = if (dark) Color.WHITE else Color.rgb(43, 49, 64)
                canvas.drawText(context.getString(holidayLabels.getValue(holiday).first), 44f, base + 53f, paint)
                canvas.restore()
            }
            canvas.restore()
        }
        if (preview) context.testArtifact("holiday-edges.png").outputStream().use {
            check(page.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        page.recycle()
    }
}
