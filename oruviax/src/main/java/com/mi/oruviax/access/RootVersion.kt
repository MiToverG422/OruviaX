package com.mi.oruviax.access

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Optional display metadata after UID verification. Neither query opens a privileged shell. */
internal suspend fun readRootVersion(): String? =
    queryRootVersion { tool, flag -> ProcessBuilder(tool, flag).start() }

// Accept release versions, git-describe builds and tagged hashes such as
// 30.0:MAGISK:R, 1.2.0-3-gabcd123:KernelSU and abcd123:KernelSU.
private val versionName = Regex(
    """(?:(?:Magisk(?:SU)?|KernelSU(?:[- ]Next)?|APatch|SuperSU) )?""" +
        """(?:v?[0-9]+(?:\.[0-9]+)+|v?[0-9]+(?=:)|[a-f0-9]{7,40}(?=[:+-]))(?:[-+:_][a-z0-9][a-z0-9_.:+~-]*)?""",
    RegexOption.IGNORE_CASE,
)

internal suspend fun queryRootVersion(start: (String, String) -> Process): String? {
    for (tool in listOf("magisk", "su")) {
        val name = versionLine { start(tool, "-v") }?.takeIf(versionName::matches) ?: continue
        // The code is optional and must come from the same executable as the name.
        val code = versionLine { start(tool, "-V") }
            ?.takeIf { it != "0" && it.toUIntOrNull()?.toString() == it }
        return if (code == null) name else "$name ($code)"
    }
    return null
}

private suspend fun versionLine(start: () -> Process): String? = runInterruptible(Dispatchers.IO) {
    try {
        val process = start()
        try {
            process.outputStream.close()
            if (!process.waitFor(1, TimeUnit.SECONDS) || process.exitValue() != 0 ||
                process.errorStream.available() != 0) return@runInterruptible null
            // Read only bytes already in the finished process's pipe. A descendant
            // holding a descriptor open must not leave a version lookup waiting for EOF.
            val stream = process.inputStream
            val size = stream.available()
            if (size !in 1..128) return@runInterruptible null
            val bytes = ByteArray(size)
            if (stream.read(bytes) != size || stream.available() != 0) return@runInterruptible null
            bytes.toString(Charsets.US_ASCII).trim()
        } finally {
            if (process.isAlive) process.destroyForcibly()
            try { process.inputStream.close() } catch (_: IOException) {}
            try { process.errorStream.close() } catch (_: IOException) {}
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
