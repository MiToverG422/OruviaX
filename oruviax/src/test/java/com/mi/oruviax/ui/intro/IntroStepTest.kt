package com.mi.oruviax.ui.intro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntroStepTest {
    @Test fun routesAndFractionsMatchTheSevenPages() {
        val pages = listOf(IntroStep.Language, IntroStep.Theme, IntroStep.Colors,
            IntroStep.Icons, IntroStep.Navigation, IntroStep.Agreements, IntroStep.Permissions)
        var last = IntroStep.Mark
        for ((i, step) in pages.withIndex()) {
            assertEquals(step, last.next)
            assertEquals(last, step.previous)
            assertEquals((i + 1) / 7f, step.position / IntroStep.Permissions.position, 0f)
            assertEquals(step, IntroStep.restore(step.name, false))
            last = step
        }
        assertNull(last.next)
    }

    @Test fun oldInterruptedLanguagePageResumesWithoutSkippingOtherSteps() {
        assertEquals(IntroStep.Language, IntroStep.restore(null, true))
        assertEquals(IntroStep.Mark, IntroStep.restore(null, false))
        assertEquals(IntroStep.Mark, IntroStep.restore("unknown", false))
        assertEquals(IntroStep.Theme, IntroStep.restore("Theme", true))
    }
}
