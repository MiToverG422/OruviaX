package com.mi.couiopen17

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** App-owned SDR textures only. No Activity, display capture or window manager is involved. */
@RunWith(AndroidJUnit4::class)
class HardwareWindowFilterTest {
    @Test fun menuAtPhoneDensity() {
        verify(MaterialContour.Menu, dark = true, black = 0x0D0D0D, green = 0x1A381B)
        verify(MaterialContour.Menu, dark = false, black = 0xCBCBCB, green = 0xD9EBD9)
    }

    @Test fun dialogAtPhoneDensity() {
        verify(MaterialContour.Panel, dark = true, black = 0x222222, green = 0x3B4D3B)
        verify(MaterialContour.Panel, dark = false, black = 0xBDBDBD, green = 0xD2DDD2)
    }

    @Test fun bothOuterTiersRenderOpaqueEdgesAndMixInPhysicalPixels() {
        for (radius in listOf(80, 251)) {
            verify(MaterialContour.Menu, true, 0x0D0D0D, 0x1A381B, radius)
        }
    }

    private fun verify(contour: MaterialContour, dark: Boolean, black: Int, green: Int, radius: Int = contour.blurPx) {
        val filter = BuiltinWindowFilter(radius, windowMaterial(contour, dark, hdr = false))
        // A 168 x 176 dp menu at 560 dpi with sampling margins, then a wider crop.
        for (size in listOf(IntSize(114, 118), IntSize(152, 142))) {
            filter.configure(size)
            val chain = filter.textureEffect
            filter.configure(size)
            assertSame(chain, filter.textureEffect)
            val bitmap = render(filter, size)
            try {
                val center = bitmap.width / 2
                fun pixel(x: Int) = bitmap.getPixel(x, bitmap.height / 2)
                val label = "$contour dark=$dark $size"
                fun checkColor(x: Int, expected: Int) {
                    val actual = pixel(x)
                    assertEquals(255, Color.alpha(actual))
                    assertTrue("$label x=$x expected=%06X actual=%08X".format(expected, actual),
                        (0..16 step 8).all { abs((actual shr it and 255) - (expected shr it and 255)) <= 3 })
                }
                checkColor(center / 2, black)
                checkColor(center + center / 2, green)
                // The blur must spread onto both sides, with a continuous transition at the seam.
                val samples = listOf(-center * 3 / 4, -16, 0, 16, center * 3 / 4).map { Color.green(pixel(center + it)) }
                assertTrue("$label green across edge=$samples", samples.zipWithNext().all { (a, b) -> a < b })
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun render(filter: BuiltinWindowFilter, size: IntSize): Bitmap {
        val step = filter.kernel.step
        val width = size.width * step
        val height = size.height * step
        val w = size.width * filter.kernel.reduction
        val h = size.height * filter.kernel.reduction
        val half = RenderNode("half").apply {
            setPosition(0, 0, w, h)
            setRenderEffect(filter.reductionEffect?.asAndroidRenderEffect())
            val canvas = beginRecording()
            canvas.drawColor(Color.BLACK)
            // 80% of #80BF81 over opaque black produces the #669967 reference swatch.
            canvas.drawRect(w / 2f, 0f, w.toFloat(), h.toFloat(),
                Paint().apply { color = 0xCC80BF81.toInt() })
            endRecording()
        }
        val eighth = RenderNode("eighth").apply {
            setPosition(0, 0, size.width, size.height)
            setRenderEffect(checkNotNull(filter.textureEffect).asAndroidRenderEffect())
            val canvas = beginRecording()
            val scale = 1f / filter.kernel.reduction
            canvas.scale(scale, scale)
            canvas.drawRenderNode(half)
            endRecording()
        }
        val root = RenderNode("result").apply {
            setPosition(0, 0, width, height)
            val canvas = beginRecording()
            canvas.scale(step.toFloat(), step.toFloat())
            canvas.drawRenderNode(eighth)
            endRecording()
        }
        return renderSdr(root)
    }
}

internal fun renderSdr(root: RenderNode): Bitmap {
    val width = root.width
    val height = root.height
    val usage = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
    HardwareBuffer.create(width, height, HardwareBuffer.RGBA_8888, 1, usage).use { buffer ->
        HardwareBufferRenderer(buffer).use { renderer ->
            renderer.setContentRoot(root)
            val future = CompletableFuture<HardwareBufferRenderer.RenderResult>()
            val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
            renderer.obtainRenderRequest().setColorSpace(srgb).draw({ it.run() }) { future.complete(it) }
            val result = future.get(5, TimeUnit.SECONDS)
            result.fence.use { fence ->
                assertEquals(HardwareBufferRenderer.RenderResult.SUCCESS, result.status)
                if (fence.isValid) assertTrue(fence.await(Duration.ofSeconds(5)))
            }
            val image = checkNotNull(Bitmap.wrapHardwareBuffer(buffer, srgb))
            try {
                return checkNotNull(image.copy(Bitmap.Config.ARGB_8888, false))
            } finally {
                image.recycle()
            }
        }
    }
}
