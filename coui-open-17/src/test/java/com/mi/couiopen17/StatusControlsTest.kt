package com.mi.couiopen17

import androidx.compose.ui.state.ToggleableState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusControlsTest {
    @Test fun loaderUsesUptimeNotTheRepaintCycle() {
        assertEquals(0f, loadingPhase(1000), .001f)
        assertEquals(172.8f, loadingPhase(480), .001f)
        assertEquals(180f, loadingPhase(1500), .001f)
        assertEquals(60f, loadingSweep(0f), .001f)
        assertEquals(120f, loadingSweep(180f), .001f)
        assertEquals(loadingSweep(60f), loadingSweep(300f), .001f)
    }

    @Test fun partialSelectionPromotesToFullSelection() {
        assertTrue(nextCheck(ToggleableState.Indeterminate))
        assertTrue(nextCheck(ToggleableState.Off))
        assertFalse(nextCheck(ToggleableState.On))
    }
}
