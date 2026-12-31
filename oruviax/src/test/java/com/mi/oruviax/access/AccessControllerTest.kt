package com.mi.oruviax.access

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessControllerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val connected = FrameworkState.Connected(102, "LSPosed", "sample")

    @After fun close() = scope.cancel()

    @Test fun optionalManagerVersionIsOnlyReadForVerifiedHomeAndClearedAfterRevocation() {
        var queries = 0
        var grant = RootState.Granted
        val access = AccessController(scope, probe = { grant }, watch = { it(true); true },
            read = { connected }, readVersion = { queries++; " 30.0:MAGISK:R (30000) " })
        access.verifyRoot()
        assertEquals(0, queries)
        access.refreshAfterActivation()
        assertEquals("30.0:MAGISK:R (30000)", access.snapshot.value.rootVersion)
        grant = RootState.Denied
        access.verifyRoot()
        assertEquals(1, queries)
        assertEquals(null, access.snapshot.value.rootVersion)
    }

    @Test fun lateOrFailedMetadataCannotChangeAuthorization() {
        val pending = CompletableDeferred<String>()
        var calls = 0
        val access = AccessController(scope, probe = { RootState.Granted }, watch = { it(true); true },
            read = { connected }, readVersion = {
                if (calls++ == 0) withContext(NonCancellable) { pending.await() } else error("unavailable")
            })
        access.refreshAfterActivation()
        assertTrue(access.snapshot.value.ready)
        access.verifyRoot()
        pending.complete("old build")
        assertTrue(access.snapshot.value.ready)
        assertEquals(null, access.snapshot.value.rootVersion)
    }

    @Test fun connectionRequiresAPositiveCompatibleApiAndNeverRequiresRootOrScope() {
        assertEquals(FrameworkState.Unbound, frameworkState(false, -1, false) { error("No service") })
        assertEquals(FrameworkState.Unknown, frameworkState(true, -1, true) { error("Read failed") })
        assertEquals(FrameworkState.Unknown, frameworkState(false, 102, true) { error("Conflicting signals") })
        assertEquals(FrameworkState.Unknown, frameworkState(true, 102, false) { error("Inactive") })
        assertEquals(FrameworkState.Incompatible(101), frameworkState(true, 101, true) { error("Old") })
        assertEquals(connected, frameworkState(true, 102, true) { connected })
        assertEquals(103, (frameworkState(null, 103, true) { connected.copy(api = 103) } as FrameworkState.Connected).api)
    }

    @Test fun bothCurrentChecksAreMandatory() {
        val states = listOf(FrameworkState.Checking, FrameworkState.Unknown, FrameworkState.Unbound,
            FrameworkState.Incompatible(101), connected.copy(api = 101), connected)
        for (root in RootState.entries) for (service in states) {
            assertEquals(root == RootState.Granted && service == connected, AccessSnapshot(root, service).ready)
        }
    }

    @Test fun finishRechecksTheServiceAndRejectsDisconnectionEvenAfterBothChecksPassed() = runBlocking {
        var live = true
        val access = AccessController(scope, probe = { RootState.Granted },
            watch = { it(true); true }, read = { if (live) connected else FrameworkState.Unbound })
        access.refreshFramework()
        assertFalse(access.confirmEntry())
        access.verifyRoot()
        assertTrue(access.snapshot.value.ready)
        live = false
        assertFalse(access.confirmEntry())
        assertFalse(access.snapshot.value.ready)
        live = true
        access.refreshFramework()
        assertTrue(access.confirmEntry())
    }

    @Test fun subscriptionsAreSharedAndForegroundRefreshNeverRequestsRoot() {
        var subscriptions = 0
        var calls = 0
        var bound = false
        lateinit var send: (Boolean) -> Unit
        val access = AccessController(scope, probe = { calls++; RootState.Granted },
            watch = { listener ->
                subscriptions++
                send = { bound = it; listener(it) }
                send(false)
                true
            }, read = { if (bound) connected else FrameworkState.Unbound })
        repeat(3) { access.refreshFramework() }
        assertEquals(1, subscriptions)
        assertEquals(0, calls)
        assertEquals(AccessSnapshot(RootState.Unchecked, FrameworkState.Unbound), access.snapshot.value)
        send(true)
        assertEquals(AccessSnapshot(RootState.Unchecked, connected), access.snapshot.value)
        access.verifyRoot()
        send(false)
        assertEquals(AccessSnapshot(RootState.Granted, FrameworkState.Unbound), access.snapshot.value)
        send(true)
        assertEquals(AccessSnapshot(RootState.Granted, connected), access.snapshot.value)
        assertEquals(1, calls)
    }

    @Test fun anOldReadCannotResurrectADeadService() {
        val first = CompletableDeferred<FrameworkState>()
        lateinit var send: (Boolean) -> Unit
        val access = AccessController(scope, watch = { send = it; send(true); true },
            read = { if (it == true) withContext(NonCancellable) { first.await() } else FrameworkState.Unbound })
        access.refreshFramework()
        send(false)
        first.complete(connected)
        assertEquals(FrameworkState.Unbound, access.snapshot.value.framework)
    }

    @Test fun failedRegistrationCanRetryAndProbeErrorsStayIndependent() {
        var attempts = 0
        val access = AccessController(scope, probe = { error("probe") },
            watch = { if (attempts++ == 0) throw NoClassDefFoundError() else { it(true); true } },
            read = { connected })
        access.refreshFramework()
        assertEquals(FrameworkState.Unknown, access.snapshot.value.framework)
        access.refreshFramework()
        access.verifyRoot()
        assertEquals(AccessSnapshot(RootState.Unknown, connected), access.snapshot.value)
    }

    @Test fun returningFromTheManagerDoesNotStartAnAuthorizationLoop() {
        var now = 0L
        var calls = 0
        val access = AccessController(scope, probe = {
            if (calls++ == 0) RootState.Granted else RootState.Denied
        }, watch = { it(true); true }, read = { connected }, clock = { now })
        access.verifyRoot()
        repeat(3) { access.refreshAfterActivation() }
        assertEquals(1, calls)
        now += 6_000
        access.refreshAfterActivation()
        assertEquals(RootState.Denied, access.snapshot.value.root)
        now += 60_000
        access.refreshAfterActivation()
        assertEquals(2, calls)
        access.verifyRoot()
        assertEquals(3, calls)
    }

    @Test fun revocationWhileAwayAndStaleRootEvidenceBlockSubmission() = runBlocking {
        var now = 0L
        var grant = RootState.Granted
        val access = AccessController(scope, probe = { grant }, watch = { it(true); true },
            read = { connected }, clock = { now })
        access.refreshFramework()
        access.verifyRoot()
        access.onSetupBackgrounded()
        grant = RootState.Denied
        assertFalse(access.confirmEntry())
        assertEquals(RootState.Denied, access.snapshot.value.root)
        grant = RootState.Granted
        access.verifyRoot()
        now += 5_000
        grant = RootState.TimedOut
        assertFalse(access.confirmEntry())
        assertEquals(RootState.TimedOut, access.snapshot.value.root)
    }

    @Test fun simultaneousRequestsShareOneProbeAndAnExplicitRetryReplacesTheResult() {
        val gate = CompletableDeferred<RootState>()
        var calls = 0
        val access = AccessController(scope, probe = { if (calls++ == 0) gate.await() else RootState.Granted })
        access.verifyRoot()
        access.verifyRoot()
        assertEquals(1, calls)
        assertEquals(RootState.Checking, access.snapshot.value.root)
        gate.complete(RootState.TimedOut)
        assertEquals(RootState.TimedOut, access.snapshot.value.root)
        access.verifyRoot()
        assertEquals(2, calls)
        assertEquals(RootState.Granted, access.snapshot.value.root)
    }
}
