package com.mi.oruviax.diagnostics

import org.junit.Assert.*
import org.junit.Test

class FrameWindowTest {
    @Test fun rollingAverageWorstOnePercentAndPeakUseFrameDurations() {
        val samples = FrameWindow()
        for (tick in 0L until 30L) assertNull(samples.frame(tick * 10_000_000))
        assertEquals(FrameStats(100, 100, 100), samples.frame(300_000_000))
        assertNull(samples.frame(360_000_000))
        for (tick in 37L until 80L) assertNull(samples.frame(tick * 10_000_000))
        assertEquals(FrameStats(93, 16, 100), samples.frame(800_000_000))
    }

    @Test fun gapsDoNotBecomeSlowFramesAndTheReferencePeakExpires() {
        val samples = FrameWindow()
        var time = 0L
        var last: FrameStats? = null
        fun advance(ns: Long) {
            time += ns
            samples.frame(time)?.let { last = it }
        }
        advance(0)
        repeat(30) { advance(10_000_000) }
        advance(1_000_000_000)
        advance(10_000_000)
        assertEquals(FrameStats(100, 100, 100), last)
        repeat(300) { advance(20_000_000) }
        assertEquals(FrameStats(50, 50, 100), last)
        // The 30 s peak covers rolling 5 s averages. The mixed-rate samples
        // must also age out before the peak is exclusively 50 fps.
        repeat(1500) { advance(20_000_000) }
        assertEquals(FrameStats(50, 50, 50), last)
    }
}
