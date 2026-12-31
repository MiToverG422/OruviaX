package com.mi.couiopen17

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderNode
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.graphics.Color as Tint

/** Only synthetic SDR buffers. The test does not require vendor APIs or a visible Activity. */
@RunWith(AndroidJUnit4::class)
class GlassFilterTest {
    private val dimensions = IntSize(256, 128)
    private val filters = CouiOpen17BlurKernels()
    private val palette = BlurColors(listOf(
        BlendColorEntry(Tint(0x80FF0000), BlurBlendMode.SrcOver),
        BlendColorEntry(Tint(0x4000FF00), BlurBlendMode.SrcOver),
    ))

    @Test fun bothTintsStayInOrderWhenTheSearchRadiusReachesZeroAndReturns() {
        val sharp = sample(0f)
        val full = sample(25f)
        val medium = sample(12.5f)
        val pinned = sample(0f)
        assertTrue(sharp.contentEquals(pinned))
        for (pixels in listOf(sharp, full, medium)) {
            // 50% red, then 25% green over black and white respectively.
            for ((x, target) in listOf(4 to 0x604000, 251 to 0xBF9F5F)) {
                val color = pixels[x]
                assertEquals(255, Color.alpha(color))
                for (shift in 0..16 step 8) {
                    assertEquals((target shr shift and 255).toFloat(), (color shr shift and 255).toFloat(), 2f)
                }
            }
        }
        fun contrast(pixels: IntArray) = Color.blue(pixels[131]) - Color.blue(pixels[124])
        assertTrue(contrast(full) in 1 until contrast(medium))
        assertTrue(contrast(medium) < contrast(pinned))
        assertTrue(contrast(pinned) >= 93)
    }

    @Test fun translationAndGeometryChangesReuseUniformFilterButClearingThePaletteRemovesIt() {
        filters.configure(dimensions, 25f, false, palette)
        val previous = checkNotNull(filters.blur)
        filters.configure(IntSize(420, 79), 25f, false, palette)
        assertSame(previous, filters.blur)
        filters.configure(dimensions, 0f, false, BlurColors())
        assertNull(filters.blur)
    }

    private fun sample(radius: Float): IntArray {
        filters.configure(dimensions, radius, false, palette)
        assertEquals(1, filters.factor)
        val stage = RenderNode("glass").apply {
            setPosition(0, 0, dimensions.width, dimensions.height)
            setRenderEffect(checkNotNull(filters.blur).asAndroidRenderEffect())
            val canvas = beginRecording()
            canvas.drawColor(Color.BLACK)
            canvas.drawRect(128f, 0f, 256f, 128f, Paint().apply { color = Color.WHITE })
            endRecording()
        }
        val root = RenderNode("output").apply {
            setPosition(0, 0, dimensions.width, dimensions.height)
            beginRecording().drawRenderNode(stage)
            endRecording()
        }
        val sample = renderSdr(root)
        return try {
            IntArray(dimensions.width) { sample.getPixel(it, dimensions.height / 2) }
        } finally {
            sample.recycle()
        }
    }
}
