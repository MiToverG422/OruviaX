package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BottomBarMetricsTest {
    @Test fun releaseUsesTheChildBoundsAndNeverTheWiderHoverMask() {
        val bar = Density(1f).measureFloatingBar(411, 2)
        for (direction in LayoutDirection.entries) {
            fun release(x: Float, y: Float = 28f) =
                bar.touchItem(Offset(if (direction == LayoutDirection.Rtl) bar.width - x else x, y),
                    4, 52, 2, direction)
            assertEquals(0, release(12f))
            assertEquals(1, release(159f))
            assertNull(release(4f))
            assertNull(release(86f))
            assertNull(release(165f))
            assertNull(release(47f, -3f))
            assertNull(release(125f, 53f))
        }
    }

    @Test fun eachTabGetsItsOwnSeventyDpSlotWithoutDeductingMaskInsets() {
        for (scale in listOf(1, 2, 3)) {
            val density = Density(scale.toFloat())
            for ((count, width) in mapOf(2 to 172, 3 to 250, 4 to 328)) {
                val bar = density.measureFloatingBar(411 * scale, count)
                assertEquals(width * scale, bar.width)
                assertEquals(70 * scale, bar.itemWidth)
                repeat(count) { index ->
                    assertEquals((47f + 78f * index) * scale, bar.center(index), .001f)
                    assertEquals(index, bar.itemAt(bar.center(index), count))
                }
            }
        }
    }

    @Test fun fractionalDensityRoundsEachResourceBeforePositioningAndHitTesting() {
        val bar = Density(210f / 160f).measureFloatingBar(540, 2)
        assertEquals(FloatingBarMetrics(width = 227, itemWidth = 92, padding = 16, gap = 11), bar)
        assertNull(bar.itemAt(15f, 2))
        assertEquals(0, bar.itemAt(16f, 2))
        assertEquals(0, bar.itemAt(107f, 2))
        assertNull(bar.itemAt(108f, 2))
        assertNull(bar.itemAt(118f, 2))
        assertEquals(1, bar.itemAt(119f, 2))
        assertEquals(1, bar.itemAt(210f, 2))
        assertNull(bar.itemAt(211f, 2))
    }

    @Test fun narrowWindowsRetainScreenMarginsAndDivideOnlyTheAvailablePixels() {
        val density = Density(1f)
        val bar = density.measureFloatingBar(211, 3)
        assertEquals(179, bar.width)
        assertEquals(46, bar.itemWidth)
        assertNull(bar.itemAt(166f, 3))
        assertEquals(0, density.measureFloatingBar(31, 2).width)
        assertNull(density.measureFloatingBar(60, 2).itemAt(12f, 2))
        assertEquals(0, density.measureFloatingBar(411, 0).width)
    }
}
