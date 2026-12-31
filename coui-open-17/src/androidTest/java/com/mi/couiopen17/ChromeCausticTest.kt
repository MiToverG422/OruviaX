package com.mi.couiopen17

import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Isolate the light from the opaque glass and the Android black shadow. */
@RunWith(AndroidJUnit4::class)
class ChromeCausticTest {
    @Test fun lightTracksTheUnfilteredPixelsAndStopsAtTheBottomInset() {
        val shader = RuntimeShader(ChromeCausticShader)
        for (floating in listOf(false, true)) {
            val size = if (floating) IntSize(602, 196) else IntSize(140, 140)
            val fieldWidth = size.width
            val fieldHeight = size.height
            val shadow = chromeShadow(floating, dark = true, density = 3.5f)
            val light = RenderNode("light").apply {
                // Deliberately oversize the layer to expose any light escaping the formula.
                setPosition(0, 0, fieldWidth, fieldHeight + 37)
                setRenderEffect(shader.causticFilter(size, shadow))
                setUseCompositingLayer(true, Paint().apply { blendMode = BlendMode.PLUS })
                val canvas = beginRecording()
                canvas.drawColor(Color.BLACK)
                canvas.drawRect(fieldWidth / 2f, 0f, fieldWidth.toFloat(), fieldHeight + 37f,
                    Paint().apply { color = Color.WHITE })
                endRecording()
            }
            val root = RenderNode("sum").apply {
                setPosition(0, 0, fieldWidth, fieldHeight + 37)
                val canvas = beginRecording()
                canvas.drawColor(Color.rgb(80, 80, 80))
                canvas.drawRenderNode(light)
                endRecording()
            }
            val bitmap = renderSdr(root)
            try {
                // Black/white samples straddle the center. Check just the added RGB,
                // using a gray destination so SrcOver cannot pass as Plus.
                fun gain(dx: Int, dy: Int) = Color.red(bitmap.getPixel(fieldWidth / 2 + dx, fieldHeight + dy)) - 80
                assertEquals(if (floating) 28.0 else 21.0, gain(-1, 0).toDouble(), 1.0)
                assertEquals(if (floating) 17.0 else 14.0, gain(-1, 7).toDouble(), 1.0)
                assertEquals(if (floating) 13.0 else 9.0, gain(0, 0).toDouble(), 1.0)
                assertEquals(0, gain(-fieldWidth / 2, 0))
                for (dy in 17..36) assertEquals(0, gain(-1, dy))
            } finally {
                bitmap.recycle()
            }
        }
    }
}
