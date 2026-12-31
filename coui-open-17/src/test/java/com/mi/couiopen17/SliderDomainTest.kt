package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderDomainTest {
    @Test fun flingUsesTheVelocityThresholdCapAndDampedFirstStep() {
        fun release(velocity: Float, rtl: Boolean = false) = SliderFling.start(.5f, velocity, 1000f, rtl, 120f)
        assertNull(release(99.999f))
        assertNull(release(-99.999f))
        assertNull(release(Float.NaN))
        assertNull(SliderFling.start(0f, -500f, 1000f, false, 120f))
        assertNull(SliderFling.start(1f, -500f, 1000f, true, 120f))
        val threshold = checkNotNull(release(100f))
        assertFalse(threshold.advance())
        assertEquals(.5f + .1f / 135f, threshold.fraction, .000001f)
        val capped = checkNotNull(release(9000f, rtl = true))
        assertFalse(capped.advance())
        assertEquals(.5f - 8f / 135f, capped.fraction, .000001f)
    }

    @Test fun flingTracksPhysicalDistanceAtDifferentFrameRatesAndStopsAtTheBounds() {
        for (hz in listOf(60f, 90f, 120f, 165f)) {
            val path = checkNotNull(SliderFling.start(.25f, 1500f, 1000f, false, hz))
            var ticks = 0
            while (!path.advance()) assertTrue(++ticks < hz)
            // Sum of the damped steps is v/15 within the 0.1 px/s stop tolerance.
            assertEquals(.35f, path.fraction, .00001f)
            val edge = checkNotNull(SliderFling.start(.99f, 8000f, 1000f, false, hz))
            assertTrue(edge.advance())
            assertEquals(1f, edge.fraction, 0f)
        }
    }

    @Test fun clampInputsAndRejectInvalidIntervals() {
        val domain = SliderDomain(-40f..60f, 0)
        assertEquals(-40f, domain.clamp(Float.NaN), 0f)
        assertEquals(-40f, domain.sample(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(60f, domain.sample(Float.POSITIVE_INFINITY), 0f)
        for (bounds in listOf(2f..2f, 3f..1f, Float.NaN..4f, 0f..Float.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { SliderDomain(bounds, 0) }
        }
        for (steps in listOf(-1, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { SliderDomain(-1f..1f, steps) }
        }
    }

    @Test fun endpointDifferenceCannotOverflow() {
        val full = SliderDomain(-Float.MAX_VALUE..Float.MAX_VALUE, 0)
        assertEquals(.5f, full.fraction(0f), 0f)
        assertEquals(0f, full.sample(.5f), 0f)
        assertEquals(Float.MAX_VALUE, full.sample(1f), 0f)
        assertEquals(-Float.MAX_VALUE, full.sample(0f), 0f)
    }

    @Test fun discreteModelUsesInteriorStepCountAndStablePercentages() {
        val signed = SliderDomain(-20f..20f, 3)
        assertEquals(-10f, signed.sample(.37499f), 0f)
        assertEquals(0f, signed.sample(.375f), 0f)
        assertEquals(20f, signed.sample(.875f), 0f)
        val percentage = SliderDomain(0f..1f, 99)
        for (i in 0..100) {
            val p = i / 100f
            assertEquals(p, percentage.sample(percentage.fraction(p)), 0f)
        }
    }

    @Test fun pointerAndPaintingUseTheSameAxisIncludingRtlAndSmallConstraints() {
        for (rtl in listOf(true, false)) {
            val axis = SliderAxis(428f, 14f, rtl)
            assertEquals(400f, axis.length, 0f)
            assertEquals(if (rtl) 414f else 14f, axis.x(0f), 0f)
            assertEquals(if (rtl) 0f else 1f, axis.fraction(500f), 0f)
            assertEquals(if (rtl) 1f else 0f, axis.fraction(-50f), 0f)
            for (i in 0..100) {
                val t = i / 100f
                assertEquals(t, axis.fraction(axis.x(t)), .000001f)
            }
            val short = SliderAxis(15f, 14f, rtl)
            assertEquals(7.5f, short.x(0f), 0f)
            assertEquals(7.5f, short.x(1f), 0f)
            assertEquals(.5f, short.fraction(7.5f), 0f)
        }
    }
}
