package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeFrameworkEdgeTest {
    private val circle = chromeStroke(false, dark = true, drawable = false, immersive = false)
    private val bar = chromeStroke(true, dark = true, drawable = false, immersive = false)

    @Test fun frameworkCircleUsesPhysicalArcsWithoutTwoPixelFloor() {
        for (density in listOf(2f, 3f, 3.5f)) {
            val size = density * 40
            val line = chromeFrameworkLine(size, size, density, false, circle)
            assertEquals(1.9f * density / 4, line[3], .0001f)
            assertEquals(1.9f * density, line[4], .0001f)
            assertEquals(line[3], line[5], 0f)
            assertEquals(1.9f * density * .75f, line[6], .0001f)
            assertEquals(.6f, line[8], 0f)
            assertEquals(3f, line[14], 0f)
            assertEquals(256f, (line[10] - line[9]) * 4 * size, .0001f)
        }
    }

    @Test fun capsuleMapsTheArcsAgainAtEveryVisibleWidth() {
        for (width in listOf(160f, 315f, 600f, 1080f)) {
            val line = chromeFrameworkLine(width, 160f, 3.5f, true, bar)
            assertEquals(1.75f, line[3], .001f)
            assertEquals(8.75f, line[4], .001f)
            assertEquals(4.375f, line[6], .001f)
            assertEquals(.8f, line[8], .001f)
            assertEquals(4f, line[14], 0f)
            val perimeter = 2 * (width + 160)
            assertEquals(width - 200, line[9] * perimeter, .001f)
            assertEquals(width + 150, line[10] * perimeter, .001f)
            assertEquals(width - 250, line[11] * perimeter, .001f)
            assertEquals(width + 100, line[12] * perimeter, .001f)
            assertTrue(line.all { it.isFinite() })
        }
    }

    @Test fun innerLightUsesPhysicalPixelsAndAnIndependentImmersiveScale() {
        val immersive = chromeStroke(false, dark = false, drawable = false, immersive = true)
        val top = chromeFrameworkInnerLight(140f, 140f, false, circle)
        val topImmersive = chromeFrameworkInnerLight(140f, 140f, false, immersive)
        val bottom = chromeFrameworkInnerLight(600f, 160f, true, bar)
        assertEquals(.04f, top[3], .0001f)
        assertEquals(140f, top[6], .001f)
        assertEquals(161f, topImmersive[6], .001f)
        assertEquals(1.4f, top[10], .001f)
        assertEquals(.015f, bottom[3], .0001f)
        assertEquals(1.2f, bottom[9], .001f)
        assertEquals(120f, bottom[6], .001f)
    }

    @Test fun unboundMenuDrawableKeepsItsOwnDensity() {
        assertEquals(87.72f, 86 * MenuEdgeMappingScale, .001f)
    }
}
