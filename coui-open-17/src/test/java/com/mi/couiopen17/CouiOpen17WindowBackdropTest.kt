package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CouiOpen17WindowBackdropTest {
    private val host = Rect(32f, 80f, 1112f, 2000f)

    private fun sample(target: Rect, size: IntSize = IntSize(300, 400)) =
        couiOpen17WindowSample(host, IntSize(1080, 1920), target, size, 160f, 8f)

    @Test fun cropUsesPhysicalScreenOffsetsAndHostAnchoredTexels() {
        val initial = requireNotNull(sample(Rect(461f, 763f, 761f, 1163f)))
        assertEquals(Offset(429f, 683f), initial.targetOrigin)
        assertEquals(Offset(104f, 360f), initial.sampleOrigin)
        assertEquals(IntSize(119, 131), initial.sampleSize)
        val dragged = requireNotNull(sample(Rect(462f, 764f, 762f, 1164f)))
        assertEquals(initial.sampleOrigin, dragged.sampleOrigin)
        assertEquals(initial.targetOrigin + Offset(1f, 1f), dragged.targetOrigin)
    }

    @Test fun previewScaleAndPopupStretchAreIndependent() {
        val sample = requireNotNull(
            couiOpen17WindowSample(
                Rect(250f, 100f, 750f, 1000f), IntSize(1000, 1800),
                Rect(390f, 350f, 610f, 710f), IntSize(200, 400), 200f, 8f,
            ),
        )
        assertEquals(Offset(.5f, .5f), sample.sourceScale)
        assertEquals(Offset(1.1f, .9f), sample.targetScale)
        assertEquals(Offset(140f, 250f), sample.targetOrigin)
        assertEquals(Offset.Zero, sample.sampleOrigin)
        assertEquals(IntSize(63, 113), sample.sampleSize)
    }

    @Test fun partialOverlapIncludesOffscreenPixelsForFallback() {
        val sample = requireNotNull(sample(Rect(-1f, 1850f, 299f, 2250f)))
        assertEquals(Offset(-40f, 1448f), sample.sampleOrigin)
        assertEquals(IntSize(79, 91), sample.sampleSize)
    }

    @Test fun physicalMenuKeepsOneFilterSizeThroughOpeningAndOvershoot() {
        val kernel = WindowKawase(160)
        val screen = Rect(0f, 0f, 1216f, 2640f)
        val sizes = (1..102).map { step ->
            val scale = step / 100f
            val menu = Rect(1160f - 588f * scale, 1220f, 1160f, 1220f + 616f * scale)
            val crop = requireNotNull(couiOpen17WindowSample(screen, IntSize(1216, 2640),
                menu, IntSize(588, 616), 160f, 8f, kernel))
            assertEquals(0f, crop.sampleOrigin.x % 8f, 0f)
            assertEquals(0f, crop.sampleOrigin.y % 8f, 0f)
            assertTrue(crop.sampleOrigin.x <= menu.left - kernel.supportPx)
            assertTrue(crop.sampleOrigin.y <= menu.top - kernel.supportPx)
            assertTrue(crop.sampleOrigin.x + 8 * crop.sampleSize.width >= screen.right)
            assertTrue(crop.sampleOrigin.y + 8 * crop.sampleSize.height >= menu.bottom + kernel.supportPx)
            crop.sampleSize
        }
        assertEquals(setOf(IntSize(114, 118)), sizes.toSet())
    }

    @Test fun stationaryMenuCropCoversTheMovingMaskAndFilterAtTheScreenEdge() {
        val screen = Rect(0f, 0f, 1216f, 2640f)
        val viewport = IntSize(1216, 2640)
        val size = IntSize(588, 476)
        val kernel = WindowKawase(160)
        val travel = 28 * 3.5f
        for (origin in listOf(Offset(572f, 1810f), Offset(56f, 112f))) {
            val menu = Rect(origin, Size(588f, 476f))
            val margin = popupOverscan(menu.width, menu.height, travel)
            val crop = requireNotNull(couiOpen17WindowSample(screen, viewport, menu, size, 160f, 8f, kernel, margin))
            assertEquals(Offset(1f, 1f), crop.targetScale)
            assertEquals(origin, crop.targetOrigin)
            for (direction in listOf(-1f, 1f)) {
                for (progress in listOf(0f, .01f, .5f, 1f, 1.016f)) {
                    val pivot = if (direction > 0) 1f else 0f
                    val frame = PopupTransform(
                        TransformOrigin(pivot, pivot),
                        progress, 1.2f, 1.2f, Offset(travel, travel) * direction,
                    )
                    val center = menu.center + frame.translation(menu.width, menu.height)
                    val half = Offset(frame.scaleX * menu.width, frame.scaleY * menu.height) / 2f
                    val edge = center + half * direction
                    fun covers(start: Float, count: Int, limit: Float, p: Float) {
                        assertTrue(start <= minOf(p, maxOf(0f, p - kernel.supportPx)))
                        assertTrue(start + count * 8 >= maxOf(p, minOf(limit, p + kernel.supportPx)))
                    }
                    covers(crop.sampleOrigin.x, crop.sampleSize.width, screen.width, edge.x)
                    covers(crop.sampleOrigin.y, crop.sampleSize.height, screen.height, edge.y)
                }
            }
        }
    }

    @Test fun slidingPanelCoversOutsideFillAsWellAsItsVisibleKernel() {
        val kernel = WindowKawase(200)
        for (y in -780..1910 step 9) {
            val rect = Rect(50f, y.toFloat(), 1090f, y + 880f)
            val crop = requireNotNull(couiOpen17WindowSample(host, IntSize(1080, 1920),
                rect, IntSize(1040, 880), 200f, 8f, kernel))
            val top = crop.sampleOrigin.y + host.top
            val bottom = top + crop.sampleSize.height * 8
            assertTrue(top <= minOf(rect.top, maxOf(host.top, rect.top - kernel.supportPx)))
            assertTrue(bottom >= maxOf(rect.bottom, minOf(host.bottom, rect.bottom + kernel.supportPx)))
            assertEquals(0, crop.sampleSize.height % 2)
        }
    }

    @Test fun missingZeroOrUnprojectableBackgroundIsNotSampled() {
        assertNull(sample(Rect(1500f, 200f, 1700f, 400f)))
        assertNull(sample(Rect(32f, 100f, 32f, 400f)))
        assertNull(sample(Rect(Float.NaN, 100f, 300f, 400f)))
        assertNull(sample(host, IntSize.Zero))
    }
}
