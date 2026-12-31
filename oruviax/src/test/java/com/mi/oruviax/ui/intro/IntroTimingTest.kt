package com.mi.oruviax.ui.intro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroTimingTest {
    @Test fun burstClearsBefore750msOfQuietAndTheGreeting() {
        assertEquals(5.92f, IntroTiming.Burst, .00001f)
        assertEquals(1.40f, IntroTiming.Quiet - IntroTiming.Burst, .00001f)
        assertEquals(7.32f, IntroTiming.Quiet, .00001f)
        assertEquals(.75f, IntroTiming.Greeting - IntroTiming.Quiet, .00001f)
        assertEquals(8.07f, IntroTiming.Greeting, .00001f)

        val burst = requireNotNull(IntroTiming.contactBetween(IntroTiming.Burst - .01f, IntroTiming.Burst))
        assertEquals(1f, burst.strength, .00001f)
        val next = IntroTiming.contacts.first { it.time > burst.time }
        assertEquals(IntroTiming.Greeting + .91f, next.time, .00001f)
        for (ms in 1..750) {
            val t = IntroTiming.Quiet + ms / 1000f
            assertNull(IntroTiming.contactBetween(t - .001f, t))
        }
    }

    @Test fun clockStopsBetweenNames() {
        assertEquals(4.52f, IntroTiming.Dial - IntroTiming.Greeting, .00001f)
        assertEquals(2.70f, IntroTiming.Rewind - IntroTiming.Dial, .00001f)
        assertEquals(2.40f, IntroTiming.OldGone - IntroTiming.Rewind, .00001f)
        assertEquals(.95f, IntroTiming.Write - IntroTiming.OldGone, .00001f)
        assertEquals(2.37f, IntroTiming.NewSet - IntroTiming.Write, .00001f)
        assertEquals(1.01f, IntroTiming.Fresh - IntroTiming.NewSet, .00001f)
        assertEquals(2.92f, IntroTiming.Collect - IntroTiming.Fresh, .00001f)
        assertEquals(1.45f, IntroTiming.Clock - IntroTiming.Collect, .00001f)
        assertEquals(37.73f, IntroTiming.Finish, .00001f)
        assertEquals(0f, IntroTiming.sweep(IntroTiming.Rewind), .00001f)
        for (ms in 0..950 step 10) {
            assertEquals(1f, IntroTiming.sweep(IntroTiming.OldGone + ms / 1000f), .00001f)
        }
        assertEquals(2f, IntroTiming.sweep(IntroTiming.NewSet), .00001f)
        assertEquals(0f, IntroTiming.clockTime(IntroTiming.Clock), .00001f)
        assertEquals(9f, IntroTiming.clockTime(IntroTiming.Finish), .00001f)
    }

    @Test fun whiteRingStretchesAndCatchesUpThroughTheSeam() {
        val stroke = IntroTiming.RingStroke
        for (head in listOf(false, true)) {
            var previous = IntroTiming.ringTurns(0f, head)
            for (ms in 1..7500) {
                val t = ms / 1000f
                val current = IntroTiming.ringTurns(t, head)
                assertTrue(current - previous in 0f..0.002f)
                assertEquals(current + 1f, IntroTiming.ringTurns(t + 2 * stroke, head), .00001f)
                previous = current
            }
        }
        fun length(t: Float) = IntroTiming.ringTurns(t, true) - IntroTiming.ringTurns(t, false)
        for (i in listOf(0, 1, 5, 6, 7, 30, 71, 1000)) {
            val peak = IntroTiming.Finish + (i + .5f) * stroke
            val hit = requireNotNull(IntroTiming.contactBetween(peak - .012f, peak + .004f))
            assertEquals(peak, hit.time, .0001f)
            assertTrue(length(peak - IntroTiming.Finish) > .40f)
            assertEquals(.075f, length(i * stroke), .0001f)
            assertNull(IntroTiming.contactBetween(peak, peak + .04f))
            assertNull(IntroTiming.contactBetween(peak - .14f, peak + .12f))
        }
    }

    @Test fun ballMotionBuildsToEachContactWithoutCoveringTheNextOne() {
        val drops = IntroTiming.contacts.takeWhile { it.time < IntroTiming.Quiet }
        assertEquals(14, drops.count { it.riseMs == 0 })
        assertEquals(6, drops.count { it.riseMs > 0 })
        assertEquals(145, drops[drops.lastIndex - 1].riseMs)
        assertEquals(IntroTiming.Burst, drops.last().time, .00001f)
        drops.zipWithNext().forEach { (a, b) ->
            if (a.riseMs > 0) {
                assertEquals(a.time + a.riseMs / 1000f, b.time, .0001f)
                assertEquals(0, b.riseMs)
            }
        }
        assertTrue(drops.zipWithNext().all { (a, b) -> b.time - a.time <= .55f })
    }

    @Test fun noDelayedOrDuplicateContactsAcrossRefreshRates() {
        val events = IntroTiming.contacts
        assertTrue(events.zipWithNext().all { (a, b) -> b.time - a.time > .09f })
        assertTrue(events.all { it.strength in 0f..1f && it.rebound in 0f..1f })
        assertTrue(events.last().time < IntroTiming.Finish)
        assertNull(IntroTiming.contactBetween(0f, IntroTiming.Finish))
        assertNull(IntroTiming.contactBetween(2f, 2f))
        val strokes = 48
        val end = IntroTiming.Finish + strokes * IntroTiming.RingStroke
        for (hz in listOf(30, 60, 90, 120, 165)) {
            val emitted = (1..(end * hz).toInt()).mapNotNull {
                IntroTiming.contactBetween((it - 1f) / hz, it.toFloat() / hz)
            }
            assertEquals(events, emitted.take(events.size))
            val repeating = emitted.drop(events.size)
            assertEquals(strokes, repeating.size)
            repeating.forEachIndexed { index, cue ->
                assertEquals(IntroTiming.Finish + (index + .5f) * IntroTiming.RingStroke, cue.time, .0001f)
            }
        }
    }
}
