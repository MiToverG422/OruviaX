package com.mi.couiopen17

import android.graphics.Color
import android.graphics.RenderNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PopupShadowTest {
    @Test fun onePixelDeformationKeepsTheSameShadowAndLeavesTheMaterialClear() {
        val path = PopupContour(98f, null).path(588f, 476f)
        for (dark in listOf(true, false)) {
            val shadow = PopupShadow(path, 588f, 476f, 105f, dark)
            val base = if (dark) Color.BLACK else Color.WHITE
            fun strength(dy: Float, alpha: Int): Float {
                val node = RenderNode("popup shadow").apply { setPosition(0, 0, 800, 720) }
                val canvas = node.beginRecording()
                canvas.drawColor(base)
                canvas.translate(106f, 80f + dy)
                canvas.scale(1f - dy / 588f, 1f + dy / 476f, 294f, 238f)
                shadow.draw(canvas, path, alpha)
                node.endRecording()
                val image = renderSdr(node)
                try {
                    assertEquals(base, image.getPixel(400, 318))
                    return (300 until 500).sumOf {
                        abs(Color.green(image.getPixel(it, 636)) - Color.green(base))
                    } / 200f
                } finally {
                    image.recycle()
                }
            }
            val rest = strength(0f, 255)
            assertTrue("shadow missing, dark=$dark", rest > 2f)
            assertEquals(rest, strength(.6f, 255), 1.1f)
            assertEquals(rest, strength(-.6f, 255), 1.1f)
            assertEquals(rest / 2f, strength(0f, 128), 1.1f)
            assertEquals(0f, strength(0f, 0), 0f)
        }
    }
}
