package com.mi.oruviax.launcher

import com.mi.oruviax.launcher.pages.LeftScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LauncherSystemValueTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    @After fun stop() = scope.cancel()

    @Test fun foregroundPrefetchAndReentryShareConfirmedState() {
        val first = CompletableDeferred<LeftScreen>()
        val calls = mutableListOf<LeftScreen?>()
        val option = LauncherSystemValue<LeftScreen>(scope, { true }, { fail() }) {
            calls += it
            it ?: first.await()
        }
        option.refresh()
        option.ensureLoaded()
        option.set(LeftScreen.Default)
        assertFalse(option.state.value.editable)
        first.complete(LeftScreen.Disabled)
        option.ensureLoaded()
        assertEquals(listOf(null), calls)
        assertEquals(SystemValue(LeftScreen.Disabled), option.state.value)
        option.set(LeftScreen.Shelf)
        option.ensureLoaded()
        assertEquals(listOf(null, LeftScreen.Shelf), calls)
        assertEquals(SystemValue(LeftScreen.Shelf), option.state.value)
    }

    @Test fun revokedScopeRejectsTapsAndLateReadsUntilAConfirmedRead() {
        var ready = true
        var reads = 0
        val late = CompletableDeferred<Boolean>()
        val option = LauncherSystemValue<Boolean>(scope, { ready }, { fail() }) {
            assertNull(it)
            if (++reads == 1) late.await() else false
        }
        option.refresh()
        ready = false
        option.refresh()
        late.complete(true)
        option.set(true)
        assertFalse(option.state.value.editable)
        ready = true
        option.refresh()
        assertEquals(SystemValue(false), option.state.value)
        assertEquals(2, reads)
    }

    @Test fun delayedWriteKeepsTheSwitchInteractiveAndPreservesTheLastTap() {
        val first = CompletableDeferred<Boolean>()
        val writes = mutableListOf<Boolean>()
        val option = LauncherSystemValue<Boolean>(scope, { true }, { fail() }) { requested ->
            when (requested) {
                null -> false
                true -> { writes += true; first.await() }
                false -> { writes += false; false }
            }
        }
        option.refresh()
        option.set(true)
        assertTrue(option.state.value.editable)
        option.set(false)
        assertEquals(SystemValue(false, saving = true), option.state.value)
        assertEquals(listOf(true), writes)
        first.complete(true)
        assertEquals(listOf(true, false), writes)
        assertEquals(SystemValue(false), option.state.value)
    }

    @Test fun staleForegroundReadCannotRollBackEditAndFailedWriteReadsActualValue() {
        val late = CompletableDeferred<Boolean>()
        val calls = mutableListOf<Boolean?>()
        var failures = 0
        val option = LauncherSystemValue<Boolean>(scope, { true }, { failures++ }) {
            calls += it
            when (calls.size) {
                1 -> false
                2 -> late.await()
                3 -> it
                4 -> null
                else -> true
            }
        }
        option.refresh()
        option.refresh()
        option.set(true)
        late.complete(false)
        assertEquals(SystemValue(true), option.state.value)
        option.set(false)
        assertEquals(1, failures)
        assertEquals(listOf(null, null, true, false, null), calls)
        assertEquals(SystemValue(true), option.state.value)
    }
}
