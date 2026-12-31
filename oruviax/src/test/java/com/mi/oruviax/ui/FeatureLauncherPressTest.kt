package com.mi.oruviax.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import org.junit.Assert.assertEquals
import org.junit.Test

class FeatureLauncherPressTest {
    @Test fun reboundUsesVisibleCompressionAtRelease() {
        val halfwayThroughTime = 1f - .15f * FastOutSlowInEasing.transform(.5f)
        assertEquals(155, featurePressResetMillis(halfwayThroughTime))
        assertEquals(100, featurePressResetMillis(.925f))
        assertEquals(66, featurePressResetMillis(.95f))
    }

    @Test fun reboundClampsBothEndpoints() {
        assertEquals(0, featurePressResetMillis(1.01f))
        assertEquals(0, featurePressResetMillis(1f))
        assertEquals(200, featurePressResetMillis(.85f))
        assertEquals(200, featurePressResetMillis(.8f))
    }

    @Test fun lightPressUsesOnlyTheReducedLauncherLevels() {
        for (level in listOf(null, -1, 0, 1, 2, 3, 4, 5)) {
            assertEquals(level == 3 || level == 4, lightIconPress(level))
        }
    }
}
