package com.mi.oruviax.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleIconStateTest {
    @Test fun repeatedReadsNeverClearACheckedSwitch() {
        val state = ModuleIconState(true)
        repeat(12) {
            state.refresh { previous -> previous }
            assertTrue(state.hidden)
        }
        state.refresh { false }
        assertFalse(state.hidden)
    }

    @Test fun onlyOneConfirmedWriteChangesTheSwitch() = runBlocking {
        val state = ModuleIconState(false)
        assertTrue(state.change(true) {
            state.refresh { error("Ignore reads while saving") }
            state.change(true) { error("Do not issue duplicate writes") }
            assertFalse(state.hidden)
            true
        })
        assertTrue(state.hidden)
        assertTrue(state.change(true) { error("Already hidden") })
        assertFalse(state.change(false) { false })
        assertTrue(state.hidden)
        assertTrue(state.change(false) { true })
        assertFalse(state.hidden)
    }
}
