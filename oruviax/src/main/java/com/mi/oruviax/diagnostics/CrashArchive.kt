package com.mi.oruviax.diagnostics

import java.io.File
import java.io.PrintWriter
import java.io.Writer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Only complete app-created reports are visible to history, export and deletion. */
internal class CrashArchive(private val directory: File) {
    private val format = Regex("""[0-9]{13}-[a-f0-9]{16}(?:\.json|(?:-demo)?\.txt)""")

    fun reports(): List<File> = directory.listFiles().orEmpty()
        .filter { format.matches(it.name) && Files.isRegularFile(it.toPath(), LinkOption.NOFOLLOW_LINKS) }
        .sortedByDescending { it.name }

    fun save(time: Long, id: String, demo: Boolean, text: String): File {
        val stamp = time.toString().padStart(13, '0')
        val file = File(directory, "$stamp-$id${if (demo) "-demo" else ""}.txt")
        require(format.matches(file.name) && file.parentFile == directory)
        if (!directory.isDirectory) check(directory.mkdirs() || directory.isDirectory)
        val pending = File.createTempFile("report-", ".tmp", directory)
        try {
            pending.outputStream().use {
                it.write(limit(text).toByteArray())
                it.fd.sync()
            }
            check(pending.renameTo(file))
        } finally {
            pending.delete()
        }
        // Even after a manual clock rollback, the crash being displayed must survive trimming.
        reports().filterNot { it == file }.drop(19).forEach { it.delete() }
        return file
    }

    companion object {
        // Keep UTF-16 clipboard data comfortably below the Binder transaction limit.
        const val MAX_CHARS = 128 * 1024

        private fun limit(text: String): String {
            if (text.length <= MAX_CHARS) return text
            val end = if (text[MAX_CHARS - 1].isHighSurrogate()) MAX_CHARS - 1 else MAX_CHARS
            return text.substring(0, end)
        }

        fun details(file: File): String {
            check(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
            check(file.length() in 1..MAX_CHARS * 8L)
            val source = file.readText()
            if (file.extension != "json") return limit(source)
            // ONextBox wrapped the report in JSON and could include unfiltered logs.
            val details = Json.parseToJsonElement(source).jsonObject.getValue("details").jsonPrimitive
            check(details.isString)
            return limit(DiagnosticPrivacy.redact(details.content))
        }
    }
}

internal enum class CrashPart { Summary, Device, Exception, Environment, Logs, Threads }
internal data class CrashSection(val kind: CrashPart, val text: String)

internal object CrashText {
    private const val EXCEPTION = "Exception / causes / suppressed:"
    private const val ENVIRONMENT = "Environment:"
    private const val LOGS = "Recent logs:"
    private const val THREADS = "Thread stacks:"

    fun basic(summary: String, device: String, stack: String): String =
        "${summary.trimEnd()}\n${device.trimEnd()}\n\n$EXCEPTION\n${stack.trimEnd()}\n"

    fun extended(basic: String, environment: String, logs: String, threads: String): String = buildString {
        append(basic)
        appendLine("\n$ENVIRONMENT")
        appendLine(environment.trimEnd())
        appendLine("\n$LOGS")
        appendLine(logs.trimEnd().ifEmpty { "(empty)" })
        appendLine("\n$THREADS")
        appendLine(threads.trimEnd().ifEmpty { "(unavailable)" })
    }

    /** Older OruviaX reports started the exception after a blank line and put device
     * information inside Environment. ONextBox used a separate header for cached Root. */
    fun sections(text: String): List<CrashSection> {
        if (text.isBlank()) return emptyList()
        val parts = mutableMapOf<CrashPart, StringBuilder>()
        var part = CrashPart.Summary
        var legacy = false
        for (line in text.lineSequence()) {
            when {
                part == CrashPart.Summary && line.startsWith("Device: ") -> part = CrashPart.Device
                part == CrashPart.Summary && line.isBlank() && parts.isNotEmpty() -> {
                    part = CrashPart.Exception
                    legacy = true
                    continue
                }
                part <= CrashPart.Exception && line == EXCEPTION -> {
                    part = CrashPart.Exception
                    legacy = false
                    continue
                }
                part == CrashPart.Exception && line.startsWith("Root at crash (cached):") ->
                    part = CrashPart.Environment
                part in CrashPart.Exception..CrashPart.Environment &&
                    (line == ENVIRONMENT || line == "Environment snapshot:") -> {
                    part = CrashPart.Environment
                    continue
                }
                part == CrashPart.Environment && (line == LOGS || line == "App logs (latest 500 entries):") -> {
                    part = CrashPart.Logs
                    continue
                }
                part == CrashPart.Logs && line == THREADS -> {
                    part = CrashPart.Threads
                    continue
                }
            }
            val target = if (legacy && part == CrashPart.Environment &&
                !line.startsWith("Root ") && !line.startsWith("Framework ")) CrashPart.Device else part
            parts.getOrPut(target) { StringBuilder() }.appendLine(line)
        }
        return CrashPart.entries.mapNotNull { kind ->
            parts[kind]?.toString()?.trimEnd()?.takeIf { it.isNotBlank() }?.let { CrashSection(kind, it) }
        }
    }

    fun stack(error: Throwable): String {
        // Let Throwable handle causes, suppressed exceptions and cycles. Bound the writer
        // before formatting so a large exception message cannot fill a second buffer.
        val text = StringBuilder()
        val output = object : Writer() {
            override fun write(chars: CharArray, offset: Int, length: Int) {
                text.appendRange(chars, offset, offset + minOf(length, 48 * 1024 - text.length))
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        PrintWriter(output).use { error.printStackTrace(it) }
        return text.toString()
    }

    fun fingerprint(stack: String): String = MessageDigest.getInstance("SHA-256")
        .digest(stack.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    /** A single very tall Text layout can exceed the packed dimensions used by Compose. */
    fun chunks(text: String): List<String> = buildList {
        var start = 0
        var lines = 0
        for (index in text.indices) {
            if (text[index] == '\n') lines++
            if (lines >= 32 || index - start >= 2047 && !text[index].isHighSurrogate()) {
                add(text.substring(start, index + 1))
                start = index + 1
                lines = 0
            }
        }
        if (start < text.length) add(text.substring(start))
    }
}
