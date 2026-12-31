package com.mi.oruviax.diagnostics

import org.junit.Assert.*
import org.junit.Test

class DeveloperStateTest {
    @Test fun reportTextMasksPersonalFieldsWithoutDroppingStackFrames() {
        val text = """account=example
            |authorization: Bearer demo
            |/storage/emulated/0/Documents/file.txt
            |+8613800000000 example@example.com https://example.com/private
            |at com.mi.oruviax.Caller.open(Caller.kt:10)""".trimMargin()
        val printable = DiagnosticPrivacy.redact(text)
        for (value in listOf("example", "Bearer", "Documents", "86138", "private")) {
            assertFalse(printable.contains(value))
        }
        assertTrue(printable.contains("Caller.open(Caller.kt:10)"))
        assertEquals(printable, DiagnosticPrivacy.redact(printable))
    }

    @Test fun traceExpiresAndOnlyRecordsSelectedTags() {
        val state = DeveloperState.read(mapOf(UNTIL to 901_000L, TAGS to setOf("DexKit")))
        assertFalse(state.detailed("App", 1000))
        assertTrue(state.detailed("DexKit", 1000))
        assertFalse(state.detailed("DexKit", 901_000))
        assertFalse(state.detailed("DexKit", 0))
        assertTrue(state.copy(debug = true).detailed("App", 901_000))
        assertTrue(state.copy(tags = setOf("*")).detailed("App", 1000))
        assertTrue(DeveloperState.read(emptyMap<String, Any>()).automatic)
    }

    @Test fun receiptsAreSeparatedByProcessAndGeneration() {
        fun row(process: String, generation: Long) = DiagEvent(0, generation, process, "config", "group", "", 0)
        val current = listOf(row("system", 8), row("app", 2))
        assertEquals(current, (listOf(row("app", 1)) + current).latestProcesses())
    }
}
