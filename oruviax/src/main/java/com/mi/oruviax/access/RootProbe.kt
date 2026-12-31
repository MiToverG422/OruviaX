package com.mi.oruviax.access

import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal enum class RootState { Unchecked, Checking, Granted, Denied, Unavailable, TimedOut, Unknown }

/** Before activation this requires explicit confirmation. Never retain a shell or persist a grant. */
internal suspend fun probeRoot(): RootState =
    runRootProbe { ProcessBuilder("su", "-c", "id -u").start() }

internal suspend fun runRootProbe(start: () -> Process): RootState = runInterruptible(Dispatchers.IO) {
    val process = try {
        start()
    } catch (_: IOException) {
        return@runInterruptible RootState.Unavailable
    } catch (_: SecurityException) {
        return@runInterruptible RootState.Unavailable
    }
    try {
        process.outputStream.close()
        // Leave time for a manager's confirmation prompt. Cancellation interrupts waitFor.
        if (!process.waitFor(45, TimeUnit.SECONDS)) return@runInterruptible RootState.TimedOut
        val out = process.inputStream.reply() ?: return@runInterruptible RootState.Unknown
        val err = process.errorStream.reply() ?: return@runInterruptible RootState.Unknown
        classify(process.exitValue(), out, err)
    } catch (_: IOException) {
        RootState.Unknown
    } finally {
        if (process.isAlive) process.destroyForcibly()
        try { process.inputStream.close() } catch (_: IOException) {}
        try { process.errorStream.close() } catch (_: IOException) {}
    }
}

private val denials = setOf("permission denied", "access denied", "request denied", "request rejected")

private fun classify(exit: Int, out: String, err: String): RootState {
    if (out.isEmpty() == err.isEmpty()) return RootState.Unknown
    val raw = out.ifEmpty { err }
    val line = if (raw.endsWith("\r\n")) raw.dropLast(2) else raw.removeSuffix("\n")
    if (exit != 0) {
        return if (line.lowercase().removePrefix("su: ") in denials) RootState.Denied else RootState.Unknown
    }
    if (err.isNotEmpty()) return RootState.Unknown
    return when {
        line == "0" -> RootState.Granted
        line.toUIntOrNull()?.toString() == line -> RootState.Denied
        else -> RootState.Unknown
    }
}

// A finished id command emits one short ASCII line. Never wait for EOF on a descriptor
// inherited by a manager process, and never accept a truncated prefix of a longer reply.
private fun InputStream.reply(): String? {
    val size = available()
    if (size == 0) return ""
    if (size !in 1..256) return null
    val bytes = ByteArray(size)
    if (read(bytes) != size || available() != 0) return null
    return bytes.toString(Charsets.US_ASCII)
}
