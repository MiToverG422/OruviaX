package com.mi.oruviax.ui.winter

import com.mi.oruviax.ui.winter.SnowStroke.Action
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test

class SnowStrokeTest {
    private fun classify(step: Long, position: (Float) -> Float): Action {
        val stroke = SnowStroke(0f, 0L)
        for (t in step..220L step step) {
            val x = position(t / 1000f)
            val result = stroke.sample(x, t, abs(x) >= 8f, true)
            if (result != Action.Pending) return result
        }
        return stroke.action
    }

    @Test fun slowStartThenFlickWorksAcrossRefreshRatesAndDirections() {
        for (step in listOf(4L, 8L, 11L, 16L, 33L)) {
            for (direction in listOf(-1, 1)) {
                // The previous 26 dp / 48 ms decision had already made a ball by 90 ms.
                assertEquals(Action.Sweep, classify(step) { t ->
                    direction * (t * 315f + (t - .09f).coerceAtLeast(0f) * 840f)
                })
                assertEquals(Action.Sweep, classify(step) { t -> direction * t * 535f })
                assertEquals(Action.Roll, classify(step) { t -> direction * t * 350f })
            }
        }
    }

    @Test fun holdBeforeSwipingDoesNotDiluteTheStroke() {
        val stroke = SnowStroke(100f, 0L)
        stroke.sample(101f, 600L, false, true)
        stroke.sample(112f, 616L, true, true)
        assertEquals(Action.Sweep, stroke.sample(132f, 632L, true, true))
        assertEquals(Action.Sweep, stroke.sample(133f, 744L, true, false))
    }

    @Test fun shortFlickWorksEvenWithOneMoveAndAJitterDoesNotSweep() {
        assertEquals(Action.Sweep, SnowStroke(70f, 0L).sample(52f, 32L, true, false))
        val stroke = SnowStroke(0f, 0L)
        assertEquals(Action.Pending, stroke.sample(9f, 6L, true, true))
        assertEquals(Action.Roll, stroke.sample(10f, 42L, true, false))
        assertEquals(Action.Roll, stroke.sample(100f, 70L, true, true))
    }
}
