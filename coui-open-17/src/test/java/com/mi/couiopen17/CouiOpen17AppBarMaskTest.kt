package com.mi.couiopen17

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CouiOpen17AppBarMaskTest {
    private val mask = CouiOpen17AppBarMask

    @Test fun lightMaskUsesMonotoneHermiteBetweenTheThreeStops() {
        val samples = listOf(
            0f to 0f, .2f to .42211539f, .4f to .7f,
            .5f to .77831197f, .7f to .91057694f, 1f to 1f,
        )
        for ((position, expected) in samples) {
            assertEquals(expected, mask.alpha(position, darkTheme = false), .000001f)
        }
        var previous = 0f
        for (i in 0..1000) {
            val opacity = mask.alpha(i / 1000f, darkTheme = false)
            assertTrue(opacity in previous..1f)
            previous = opacity
        }
    }

    @Test fun darkMaskIsLinearAndAnExactDitherTieUsesTheLowerLevel() {
        assertEquals(0f, mask.alpha(0f, true), 0f)
        assertEquals(.2f, mask.alpha(.5f, true), .000001f)
        assertEquals(.4f, mask.alpha(1f, true), 0f)
        // Row zero samples p=.75, or 76.5 alpha units. Rank 12 is exactly on the threshold.
        val pixels = mask.pixels(2, 0, true)
        assertArrayEquals(
            intArrayOf(80, 80, 80, 64, 80, 80, 64, 80, 80, 64, 80, 80, 64, 80, 80, 80),
            row(pixels, 0),
        )
    }

    @Test fun pixelCentersAndDitherAreRelativeToTheFullMask() {
        val rgb = 0xf0f1f2
        val pixels = mask.pixels(567, 0x33f0f1f2, false)
        assertEquals(16 * 567, pixels.size)
        assertTrue(pixels.all { (it and 0xffffff) == rgb })
        assertArrayEquals(
            intArrayOf(255, 255, 255, 240, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255, 255),
            row(pixels, 0),
        )
        assertArrayEquals(
            intArrayOf(208, 208, 192, 192, 208, 192, 192, 208, 192, 192, 208, 192, 192, 208, 192, 192),
            row(pixels, 283),
        )
        assertArrayEquals(
            intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 0, 0, 0, 0, 0),
            row(pixels, 566),
        )
    }

    private fun row(pixels: IntArray, y: Int) = IntArray(16) { x -> pixels[y * 16 + x] ushr 24 }
}
