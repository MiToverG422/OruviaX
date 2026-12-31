package com.mi.couiopen17

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.hardware.display.DisplayManager
import android.os.Binder
import android.util.Log
import android.view.Display
import android.view.SurfaceControlViewHost
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.IntSize
import androidx.core.view.doOnLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Compare the real View backdrop and the built-in shader on generated strokes only. */
@RunWith(AndroidJUnit4::class)
class AppBarGradientFilterTest {
    private val width = 256
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private class Probe(context: Context) : FrameLayout(context) {
        val effectView = View(context).also { addView(it) }
        fun record(canvas: Canvas) = drawChild(canvas, effectView, drawingTime)
    }

    private fun node(name: String, height: Int, record: (Canvas) -> Unit): RenderNode {
        val node = RenderNode(name)
        node.setPosition(0, 0, width, height)
        record(node.beginRecording())
        node.endRecording()
        return node
    }

    private fun strokes(canvas: Canvas, height: Int, transparent: Boolean) {
        canvas.drawColor(if (transparent) Color.TRANSPARENT else Color.BLACK, BlendMode.SRC)
        val white = Paint().apply { color = Color.WHITE }
        canvas.drawRect(61f, 0f, 67f, height.toFloat(), white)
        for (center in 24 until height step 48) {
            canvas.drawRect(128f, center - 3f, width.toFloat(), center + 3f, white)
        }
    }

    private fun response(root: RenderNode): IntArray {
        val bitmap = renderSdr(root)
        return try {
            IntArray(width * root.height).also {
                bitmap.getPixels(it, 0, width, 0, 0, width, root.height)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun builtInResponse(kernel: CouiOpen17BlurKernels, height: Int, transparent: Boolean): IntArray {
        kernel.configure(IntSize(width, height), AppBarBlurKernel.RadiusPx, true, BlurColors())
        assertEquals(1, kernel.factor)
        val sample = node("strokes", height) { strokes(it, height, transparent) }
        sample.setRenderEffect(checkNotNull(kernel.blur).asAndroidRenderEffect())
        return response(node("built-in", height) { it.drawRenderNode(sample) })
    }

    // Also guard the r=2 -> r=1 boundary on devices without Oplus APIs. Immediately
    // left of a stroke the last two sample pairs carry ~51/255 of its coverage.
    @Test fun lastBlurredRowUsesVisibleHeight() {
        val kernel = CouiOpen17BlurKernels()
        for ((height, firstSharp) in listOf(325 to 311, 374 to 358, 466 to 446)) {
            val pixels = builtInResponse(kernel, height, transparent = true)
            val edge = firstSharp * width + 60
            val coverage = Color.alpha(pixels[edge - width])
            assertTrue("height=$height alpha=$coverage", coverage in 50..52)
            assertEquals(0, Color.alpha(pixels[edge]))
            assertEquals(255, Color.alpha(pixels[edge + 1]))
        }
    }

    // An ordinary RenderNode.setRenderEffect() reference introduces a different
    // one-pixel filter workspace. Attach a View without publishing its surface.
    @Suppress("DEPRECATION")
    @Test fun compareWithDeviceGradient() {
        val vendor = runCatching { chromeApi.createGradient }.getOrNull()
        assumeNotNull(vendor)
        val reference = vendor!!.invoke(null, 30f, 0f, true, 3f, 0, 0, 0) as RenderEffect
        val ready = CountDownLatch(1)
        lateinit var probe: Probe
        lateinit var owner: SurfaceControlViewHost
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            val local = context.createDisplayContext(display)
            owner = SurfaceControlViewHost(local, display, Binder())
            probe = Probe(local).apply {
                alpha = 0f
                doOnLayout { ready.countDown() }
            }
            owner.setView(probe, width, 780)
        }
        try {
            assertTrue("Offscreen host did not lay out", ready.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            val kernel = CouiOpen17BlurKernels()
            // Fixed page, collapsed header, partial offsets and full-size controls.
            for ((top, height) in listOf(0 to 325, -406 to 780, -265 to 731, -318 to 731,
                -57 to 731, -106 to 731, -234 to 780, 0 to 780, 0 to 731)) {
                compare(probe, reference, kernel, top, height, transparent = false)
            }
            compare(probe, reference, kernel, -406, 780, transparent = true)
        } finally {
            instrumentation.runOnMainSync {
                try {
                    chromeApi.background.invoke(null, null, probe.effectView)
                } finally {
                    owner.release()
                }
            }
        }
    }

    private fun compare(
        probe: Probe,
        reference: RenderEffect,
        kernel: CouiOpen17BlurKernels,
        top: Int,
        fullHeight: Int,
        transparent: Boolean,
    ) {
        val height = fullHeight + top
        lateinit var nativeNode: RenderNode
        instrumentation.runOnMainSync {
            check(probe.isHardwareAccelerated)
            probe.effectView.layout(0, top, width, height)
            probe.effectView.invalidate()
            chromeApi.background.invoke(null, reference, probe.effectView)
            nativeNode = node("View backdrop", height) {
                strokes(it, height, transparent)
                probe.record(it)
            }
        }
        val expected = response(nativeNode)
        val actual = builtInResponse(kernel, height, transparent)

        // Alpha is compared separately to avoid unpremultiplying nearly transparent RGB.
        fun channel(argb: Int) = if (transparent) Color.alpha(argb) else Color.red(argb)
        val points = listOf(24, 143, 234, 300, height - 2).joinToString { y ->
            val index = width * y + 64
            "$y=${channel(expected[index])}/${channel(actual[index])}"
        }
        var error = 0L
        var max = 0
        var worst = 0
        for (index in expected.indices) {
            val difference = abs(channel(expected[index]) - channel(actual[index]))
            if (difference > max) {
                max = difference
                worst = index
            }
            error += difference
        }
        val mean = error.toDouble() / expected.size
        val label = "height=$height alpha=$transparent vendor/builtin $points " +
            "n=${expected.size} meanError=$mean max=$max at=${worst % width},${worst / width}"
        Log.i("AppBarMetrics", label)
        // Independent dither phases can change quantization on each pass.
        assertTrue(label, mean < 1.0 && max <= 3)
    }
}
