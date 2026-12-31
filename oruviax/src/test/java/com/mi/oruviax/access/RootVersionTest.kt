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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootVersionTest {
    @Test fun magiskHasPriorityAndUsesOnlyVersionFlags() = runBlocking {
        val calls = mutableListOf<String>()
        val result = queryRootVersion { tool, flag ->
            calls += "$tool $flag"
            Reply(if (flag == "-v") "30.0:MAGISK:R\n" else "30000\r\n")
        }
        assertEquals("30.0:MAGISK:R (30000)", result)
        assertEquals(listOf("magisk -v", "magisk -V"), calls)
    }

    @Test fun missingMagiskFallsBackToTheSameSuBuildForBothFields() = runBlocking {
        for (name in listOf("1.2.0-3-gabcd123:KernelSU", "abcd123:KernelSU", "v1.0.0", "3.2:MAGISKSU")) {
            val calls = mutableListOf<String>()
            val result = queryRootVersion { tool, flag ->
                calls += "$tool $flag"
                if (tool == "magisk") throw IOException("missing")
                Reply(if (flag == "-v") name else "32123")
            }
            assertEquals("$name (32123)", result)
            assertEquals(listOf("magisk -v", "su -v", "su -V"), calls)
        }
    }

    @Test fun malformedOrUnavailableCodeDoesNotDiscardOrMixNames() = runBlocking {
        for (code in listOf("", "0", "-1", "01", "4294967296", "unsupported option", "123\n456")) {
            assertEquals("29.0", queryRootVersion { tool, flag ->
                assertEquals("magisk", tool)
                Reply(if (flag == "-v") "29.0" else code)
            })
        }
        assertEquals("29.0", queryRootVersion { _, flag ->
            if (flag == "-V") throw SecurityException()
            Reply("29.0")
        })
    }

    @Test fun diagnosticsAndFailedCommandsAreNotVersions() = runBlocking {
        for (bad in listOf("", "Permission denied", "su: not found", "error 2.0", "exit 127",
            "12345", "0", "29.0\nwarning", "29.0:" + "x".repeat(150))) {
            assertNull(bad, queryRootVersion { _, _ -> Reply(bad) })
        }
        assertNull(queryRootVersion { _, _ -> Reply("29.0", exit = 1) })
        assertNull(queryRootVersion { _, _ -> Reply("29.0", err = "warning") })
        assertNull(queryRootVersion { _, _ -> throw SecurityException() })
    }

    @Test fun timedOutQueryIsDestroyedBeforeFallback() = runBlocking {
        val hung = Reply("99.0", finish = { false })
        assertEquals("1.0:KernelSU", queryRootVersion { tool, flag ->
            if (tool == "magisk") hung else {
                assertTrue(hung.destroyed)
                Reply(if (flag == "-v") "1.0:KernelSU" else "")
            }
        })
    }

    @Test fun cancellationDestroysTheRunningQueryWithoutTryingAnotherTool() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val hung = Reply("") {
            waiting.complete(Unit)
            CountDownLatch(1).await(5, TimeUnit.SECONDS)
        }
        var calls = 0
        val job = launch { queryRootVersion { _, _ -> calls++; hung } }
        withTimeout(3_000) {
            waiting.await()
            job.cancelAndJoin()
        }
        assertEquals(1, calls)
        assertTrue(hung.destroyed)
    }

    private class Reply(
        out: String, err: String = "", private val exit: Int = 0, val finish: () -> Boolean = { true },
    ) : Process() {
        private val stdout = ByteArrayInputStream(out.toByteArray())
        private val stderr = ByteArrayInputStream(err.toByteArray())
        private var complete = false
        var destroyed = false

        override fun getOutputStream() = ByteArrayOutputStream()
        override fun getInputStream() = stdout
        override fun getErrorStream() = stderr
        override fun waitFor(): Int = error("Unbounded wait")
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            assertTrue(unit.toMillis(timeout) in 1L..2_000L)
            complete = finish()
            return complete
        }
        override fun exitValue(): Int = if (complete) exit else throw IllegalThreadStateException()
        override fun destroy() { destroyed = true }
    }
}
