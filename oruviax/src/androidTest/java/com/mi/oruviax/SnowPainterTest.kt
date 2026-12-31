package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.winter.SnowBank
import com.mi.oruviax.ui.winter.SnowPainter
import com.mi.oruviax.ui.winter.Snowball
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.hypot

@RunWith(AndroidJUnit4::class)
class SnowPainterTest {
    @Test fun snowballContourRollsAndContainsTheImpactFlash() {
        // Magnify the real 20 dp ball to distinguish small facets from pixel rounding.
        val size = 384
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(8f, 8f) }
        val bank = SnowBank().apply { place(0f, 72f, 48f, 0f) }
        val painter = SnowPainter(dark = true)
        fun draw(angle: Float, impact: Float = 0f): IntArray {
            bitmap.eraseColor(0)
            bank.balls.clear()
            bank.balls.add(Snowball(24f, 24f, 20f, seed = 7).apply {
                spin = angle
                flash = impact
            })
            painter.drawBank(canvas, bank)
            return IntArray(size * size).also { bitmap.getPixels(it, 0, size, 0, 0, size, size) }
        }

        val rest = draw(0f)
        val turned = draw((PI / 2).toFloat())
        val flash = draw(0f, 1f)
        assertArrayEquals(rest, draw(0f))
        assertTrue("Flash should brighten the ball", !rest.contentEquals(flash))

        var inner = Float.MAX_VALUE
        var outer = 0f
        var changed = 0
        var rotationError = 0
        for (i in rest.indices) {
            val x = i % size
            val y = i / size
            val distance = hypot(x + .5f - size / 2, y + .5f - size / 2)
            val alpha = rest[i] ushr 24
            val filled = alpha >= 180 // Ignore the translucent stroke and texture colors.
            if (filled) outer = maxOf(outer, distance) else inner = minOf(inner, distance)
            if (filled != (turned[i] ushr 24 >= 180)) changed++
            if (filled != (turned[x * size + size - 1 - y] ushr 24 >= 180)) rotationError++
            if (alpha == 0 && flash[i] ushr 24 > 3) error("Flash outside silhouette at ($x, $y)")
        }
        assertTrue("Unexpected radial range $inner..$outer",
            inner > 144f && outer < 176f && outer - inner > 2f)
        assertTrue("Changed $changed pixels, quarter-turn error $rotationError",
            changed > 200 && rotationError < changed / 2 && rotationError < size)
    }
}
