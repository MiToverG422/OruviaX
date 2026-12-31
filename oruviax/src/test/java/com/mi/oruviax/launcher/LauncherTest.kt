package com.mi.oruviax.launcher

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test

class LauncherTest {
    @Test fun allFourSpansRestoreToOneCellIncludingRtl() {
        for (x in 1..2) for (y in 1..2) for (rtl in listOf(false, true)) {
            val start = floatArrayOf(if (x == 1 && y == 1) .25f else .61f, 42f, 62f)
            val target = restoreTarget(start, start.copyOf(), x, y, 196f, 36, 40, 280*x-36, 334*y-60,
                280*x, 334*y, rtl)
            assertArrayEquals(floatArrayOf(1f, if (rtl) 280*x-232f else 36f, 40f), target, 0f)
        }
    }

    @Test fun leaveWorkingOrUnknownAnimationsAlone() {
        val start = floatArrayOf(.54f, 30f, 40f)
        fun target(end: FloatArray = start, span: Int = 2, size: Float = 188f, top: Int = 22) =
            restoreTarget(start, end, span, 1, size, 18, top, 504, 262, 544, 304, false)
        assertNull(target(floatArrayOf(1f, 18f, 22f)))
        assertNull(target(floatArrayOf(.54f, 31f, 40f)))
        assertNull(target(floatArrayOf(Float.NaN, 30f, 40f)))
        assertNull(target(floatArrayOf(.54f)))
        assertNull(target(span = 3))
        assertNull(target(size = Float.NaN))
        assertNull(target(top = -1))
    }

    @Test fun noDefaultWritesAndFailedCommitDoesNotShowSuccess() {
        var value = false
        val writes = mutableListOf<Boolean>()
        fun run(request: Boolean?, ok: Boolean = true) = accessLauncherSetting(request, { value }) {
            writes += it
            value = it
            ok
        }
        assertEquals(LauncherState(LauncherStatus.Ready), run(null))
        run(false)
        assertTrue(writes.isEmpty())
        assertEquals(LauncherState(LauncherStatus.Failed), run(true, false))
        assertFalse(value)
        assertEquals(LauncherState(LauncherStatus.Ready, true), run(true))
        assertEquals(LauncherState(LauncherStatus.Ready), run(false))
        assertEquals(listOf(true, false, true, false), writes)
    }

    @Test fun enteringPagesSharesTheForegroundReadAndNeverWritesDefaults() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val result = CompletableDeferred<LauncherState>()
            val requests = mutableListOf<LauncherChange?>()
            val controller = LauncherController(scope) { change ->
                requests += change
                result.await()
            }
            controller.refresh()
            controller.ensureLoaded()
            controller.setEnabled(true)
            assertFalse(controller.state.value.editable)
            result.complete(LauncherState(LauncherStatus.Ready, true))
            controller.ensureLoaded()
            assertEquals(listOf(null), requests)
            assertEquals(LauncherState(LauncherStatus.Ready, true), controller.state.value)
        } finally { scope.cancel() }
    }

    @Test fun oldReadCannotEnableSettingsAfterFrameworkDisconnectsAndReconnects() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val first = CompletableDeferred<LauncherState>()
            val second = CompletableDeferred<LauncherState>()
            var reads = 0
            val controller = LauncherController(scope) {
                if (++reads == 1) first.await() else second.await()
            }
            controller.refresh()
            controller.frameworkUnavailable()
            assertEquals(LauncherStatus.Unavailable, controller.state.value.status)
            controller.refresh()
            first.complete(LauncherState(LauncherStatus.Ready, true))
            assertEquals(LauncherStatus.Checking, controller.state.value.status)
            second.complete(LauncherState(LauncherStatus.ScopeMissing))
            assertEquals(2, reads)
            assertEquals(LauncherStatus.ScopeMissing, controller.state.value.status)
        } finally { scope.cancel() }
    }

    @Test fun ignoreDoubleTapsAndReadLatestValueAfterRefreshDuringWrite() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val barrier = CompletableDeferred<Unit>()
            var selected = false
            val requests = mutableListOf<Boolean?>()
            val controller = LauncherController(scope) { change ->
                val requested = (change as? LauncherChange.Folder)?.enabled
                requests += requested
                if (requested != null) {
                    barrier.await()
                    selected = requested
                }
                LauncherState(LauncherStatus.Ready, selected)
            }
            controller.setEnabled(true)
            controller.refresh()
            controller.setEnabled(true)
            controller.setEnabled(true)
            controller.refresh()
            assertEquals(LauncherStatus.Saving, controller.state.value.status)
            barrier.complete(Unit)
            assertEquals(listOf(null, true, null), requests)
            assertEquals(LauncherState(LauncherStatus.Ready, true), controller.state.value)
        } finally { scope.cancel() }
    }
}
