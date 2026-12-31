package com.mi.oruviax.diagnostics

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun basicReportAlwaysHasDeviceEvenWithCollectionDisabled() {
        val device = "Device: model\nAndroid: 17\nMemory: free=1, total=2, max=3 bytes"
        val basic = CrashText.basic("OruviaX 1\nThread: main", device, "exception\n  at method")
        val parts = CrashText.sections(basic)
        assertEquals(listOf(CrashPart.Summary, CrashPart.Device, CrashPart.Exception), parts.map { it.kind })
        assertEquals(device, parts[1].text)
        assertEquals("exception\n  at method", parts[2].text)
        val extended = CrashText.extended(basic, "Root (cached): Unknown\nScopes: []", "entry", "main")
        val full = CrashText.sections(extended)
        assertEquals(CrashPart.entries.toList(), full.map { it.kind })
        assertEquals(parts, full.take(3))
        assertEquals("entry", full[4].text)
        assertEquals("main", full[5].text)
    }

    @Test fun originalJsonReportIsReadableAndPrivateFieldsAreRemoved() {
        val folder = temporary.newFolder()
        val source = """
            ONextBox 1
            Thread: main
            Device: model
            Memory: free=1

            Exception / causes / suppressed:
            exception

            Root at crash (cached): granted

            Environment snapshot:
            Scopes: []

            App logs (latest 500 entries):
            token=private

            Thread stacks:
            main
        """.trimIndent()
        val legacy = folder.resolve("1700000000000-0123456789abcdef.json")
        legacy.writeText(buildJsonObject { put("details", source) }.toString())
        assertEquals(listOf(legacy), CrashArchive(folder).reports())
        val text = CrashArchive.details(legacy)
        assertFalse(text.contains("private"))
        val sections = CrashText.sections(text)
        assertEquals(CrashPart.entries.toList(), sections.map { it.kind })
        assertTrue(sections[3].text.contains("granted"))
        assertTrue(sections[3].text.contains("Scopes: []"))
    }

    @Test fun earlierTextReportSeparatesExistingDeviceDataWithoutInventingMissingData() {
        val basic = "OruviaX 1\nThread: main\n\nexception"
        assertEquals(listOf(CrashPart.Summary, CrashPart.Exception), CrashText.sections(basic).map { it.kind })
        val old = basic + "\nEnvironment:\nAndroid 17\nRoot Unchecked\nFramework Checking\nMemory: 123" +
            "\nRecent logs:\nline\nThread stacks:\nmain"
        val parts = CrashText.sections(old.replace("\n", "\r\n"))
        assertEquals(CrashPart.entries.toList(), parts.map { it.kind })
        assertEquals("Android 17\nMemory: 123", parts[1].text)
        assertEquals("Root Unchecked\nFramework Checking", parts[3].text)
        assertTrue(CrashText.sections("").isEmpty())
    }

    @Test fun causeAndSuppressedChainsSurviveIncludingCycles() {
        val first = IllegalStateException("outer")
        val second = IllegalArgumentException("cause", first)
        first.initCause(second)
        first.addSuppressed(UnsupportedOperationException("cleanup"))
        val text = CrashText.stack(first)
        assertTrue(text.contains("IllegalStateException: outer"))
        assertTrue(text.contains("Caused by: java.lang.IllegalArgumentException: cause"))
        assertTrue(text.contains("Suppressed: java.lang.UnsupportedOperationException: cleanup"))
        assertTrue(text.contains("CIRCULAR REFERENCE"))
        assertTrue(text.contains("CrashArchiveTest"))
    }

    @Test fun stackSizeAndStableIdentifiersAreBounded() {
        val stack = CrashText.stack(IllegalStateException("异常".repeat(100_000)))
        assertEquals(48 * 1024, stack.length)
        val id = CrashText.fingerprint(stack)
        assertTrue(id.matches(Regex("[0-9a-f]{16}")))
        assertEquals(id, CrashText.fingerprint(stack))
        assertNotEquals(id, CrashText.fingerprint("other"))
    }

    @Test fun newestTwentyReportsAreVisibleAndPartialFilesAreUntouched() {
        val folder = temporary.newFolder()
        val unrelated = folder.resolve("sample.txt").apply { writeText("leave alone") }
        val pending = folder.resolve("report-123.tmp").apply { writeText("partial") }
        val archive = CrashArchive(folder)
        val id = CrashText.fingerprint("stack")
        val saved = (1L..23L).map { archive.save(it, id, it == 23L, "例外 $it") }
        assertEquals(saved.takeLast(20).reversed(), archive.reports())
        assertFalse(saved.first().exists())
        assertTrue(saved.last().name.endsWith("-demo.txt"))
        assertEquals("例外 23", CrashArchive.details(saved.last()))
        val afterClockReset = archive.save(0, id, false, "current")
        assertTrue(afterClockReset in archive.reports())
        assertEquals(20, archive.reports().size)
        assertEquals("partial", pending.readText())
        assertEquals("leave alone", unrelated.readText())
    }

    @Test fun aReportCannotChooseItsOwnPathOrGrowPastTheCopyLimit() {
        val archive = CrashArchive(temporary.newFolder())
        assertThrows(IllegalArgumentException::class.java) { archive.save(1L, "../outside", true, "invalid") }
        assertTrue(archive.reports().isEmpty())
        val text = "异常".repeat(CrashArchive.MAX_CHARS)
        val report = archive.save(1L, CrashText.fingerprint("test"), false, text)
        assertEquals(text.take(CrashArchive.MAX_CHARS), CrashArchive.details(report))
    }

    @Test fun displayChunksPreserveSurrogatePairsAndNewlines() {
        val sample = "x".repeat(2047) + "😄" + "\n".repeat(100) + "tail"
        val chunks = CrashText.chunks(sample)
        assertEquals(sample, chunks.joinToString(""))
        assertTrue(chunks.all { it.count { c -> c == '\n' } <= 32 })
        assertTrue(chunks.none { it.last().isHighSurrogate() || it.first().isLowSurrogate() })
    }
}
