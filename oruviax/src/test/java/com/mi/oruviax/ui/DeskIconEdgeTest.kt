package com.mi.oruviax.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskIconEdgeTest {
    private fun circle(side: Int, inset: Int = 0): IntArray {
        val r = side * .5f
        return IntArray(side * side) { index ->
            val dx = index % side + .5f - r
            val dy = index / side + .5f - r
            when {
                dx * dx + dy * dy > (r - inset) * (r - inset) -> 0
                dx * dx + dy * dy < r * r / 4 -> -1
                dy < 0 -> 0xff0088ff.toInt()
                else -> 0xff005599.toInt()
            }
        }
    }

    @Test fun onlyTheDiscardedCornersAreExtendedWithoutResizingTheGlyph() {
        for (side in listOf(96, 147, 196, 210)) {
            val pixels = circle(side)
            val source = pixels.copyOf()
            assertTrue(hasDeskCircleMask(pixels, side))
            extendDeskCircleEdges(pixels, side)
            for (i in pixels.indices) {
                val expected = when {
                    source[i] != 0 -> source[i]
                    i / side < side / 2 -> 0xff0088ff.toInt()
                    else -> 0xff005599.toInt()
                }
                assertEquals(expected, pixels[i])
            }
        }
    }

    @Test fun onlyFullOpaqueCirclesAreCandidates() {
        val side = 100
        val cases = listOf(
            IntArray(side * side) { -1 },
            IntArray(side * side) { if (it % side in 40..60) -1 else 0 },
            circle(side, inset = 6),
            circle(side).apply { this[5050] = 0 },
            circle(side).apply { this[5050] = 0x99887766.toInt() },
            circle(side).apply { this[303] = -1 },
        )
        for (pixels in cases) {
            val source = pixels.copyOf()
            assertFalse(hasDeskCircleMask(pixels, side))
            assertArrayEquals(source, pixels)
        }
    }
}
