package com.mi.oruviax.access

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootProbeTest {
    @Test fun onlyACleanSuccessfulZeroUidIsGranted() = runBlocking {
        for (out in listOf("0", "0\n", "0\r\n")) {
            assertEquals(RootState.Granted, runRootProbe { Reply(out) })
        }
        for (out in listOf("", " ", "+0", "00", " 0", "0\n\n", "uid=0(root)", "banner\n0", "0\n1000",
            "0" + " ".repeat(256), "4294967296")) {
            assertEquals(out, RootState.Unknown, runRootProbe { Reply(out) })
        }
        assertEquals(RootState.Unknown, runRootProbe { Reply("0", "warning") })
        assertEquals(RootState.Unknown, runRootProbe { Reply("", "0") })
        assertEquals(RootState.Unknown, runRootProbe { Reply("0", exit = 1) })
    }

    @Test fun denialRequiresEvidenceOfRefusalOrANonRootUid() = runBlocking {
        assertEquals(RootState.Denied, runRootProbe { Reply("10086\n") })
        assertEquals(RootState.Denied, runRootProbe { Reply("", "su: Permission denied\n", 1) })
        assertEquals(RootState.Denied, runRootProbe { Reply("Request rejected", exit = 1) })
        assertEquals(RootState.Unknown, runRootProbe { Reply("", exit = 1) })
        assertEquals(RootState.Unknown, runRootProbe { Reply("", "id: not found", 127) })
        assertEquals(RootState.Unknown, runRootProbe { Reply("0", "Permission denied", 1) })
        assertEquals(RootState.Unavailable, runRootProbe { throw IOException("missing executable") })
        assertEquals(RootState.Unavailable, runRootProbe { throw SecurityException() })
    }

    @Test fun timeoutNeverTrustsPartialOutputAndStopsTheProcess() = runBlocking {
        val process = Reply("0\n", finished = { false })
        assertEquals(RootState.TimedOut, runRootProbe { process })
        assertTrue(process.destroyed)
    }

    @Test fun cancellingWhileThePromptIsOpenStopsTheProcess() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val process = Reply("") {
            waiting.complete(Unit)
            CountDownLatch(1).await(5, TimeUnit.SECONDS)
        }
        val job = launch { runRootProbe { process } }
        withTimeout(3_000) {
            waiting.await()
            job.cancelAndJoin()
        }
        assertTrue(job.isCancelled)
        assertTrue(process.destroyed)
    }

    // No real su or device is needed, including for timeout and cancellation.
    private class Reply(
        out: String, err: String = "", private val exit: Int = 0, val finished: () -> Boolean = { true },
    ) : Process() {
        private val stdout = ByteArrayInputStream(out.toByteArray())
        private val stderr = ByteArrayInputStream(err.toByteArray())
        var destroyed = false
        private var complete = false

        override fun getOutputStream() = ByteArrayOutputStream()
        override fun getInputStream() = stdout
        override fun getErrorStream() = stderr
        override fun waitFor(): Int = error("Unbounded wait")
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            assertTrue(unit.toSeconds(timeout) in 15L..60L)
            complete = finished()
            return complete
        }
        override fun exitValue(): Int = if (complete) exit else throw IllegalThreadStateException()
        override fun destroy() { destroyed = true }
    }
}
