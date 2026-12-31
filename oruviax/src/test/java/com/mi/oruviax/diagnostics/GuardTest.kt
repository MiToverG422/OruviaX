package com.mi.oruviax.diagnostics

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Assert.*
import org.junit.Test

class GuardTest {
    @Test fun crashStreakUsesInclusiveTwoMinuteWindowAndResetsOnReboot() {
        val start = GuardPolicy.forBoot(null, "a")
        val two = start.record(10).record(50_000)
        assertFalse(two.blocked)
        val blocked = two.record(120_010)
        assertTrue(blocked.blocked)
        assertEquals(blocked, blocked.record(300_000))
        assertTrue(GuardPolicy.forBoot(blocked, "a").blocked)
        assertEquals(GuardPolicy.State("b"), GuardPolicy.forBoot(blocked, "b"))
        assertFalse(two.record(120_011).blocked)
        assertEquals(listOf(1L), two.record(1).crashes)
    }

    @Test fun onlyCriticalMainProcessesAreObserved() {
        assertEquals("system", GuardPolicy.scope("android", true))
        listOf("com.android.systemui", "com.android.phone", "com.android.launcher", "com.android.launcher3",
            "com.oplus.launcher", "com.oneplus.launcher").forEach {
            assertEquals(it, GuardPolicy.scope(it, false))
            assertNull(GuardPolicy.scope("$it:secondary", false))
        }
        assertNull(GuardPolicy.scope("com.android.settings", false))
        assertNull(GuardPolicy.scope("com.coloros.phonemanager", false))
    }

    @Test fun generationOrApkChangeDiscardsOldDescriptorsAndIncompleteSetsAreRetried() {
        val index = GuardDexIndex("apk1:0")
        index.remember("empty", emptyList())
        assertFalse(index.changed)
        index.remember("query", listOf("a", "b"))
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use(index::write)
        fun read(identity: String) = DataInputStream(ByteArrayInputStream(buffer.toByteArray())).use {
            GuardDexIndex.read(it, identity)
        }
        for (identity in listOf("apk1:1", "apk2:0"))
            assertNull(read(identity).resolve("query") { it })
        val restored = read("apk1:0")
        assertFalse(restored.changed)
        assertEquals(listOf("a", "b"), restored.resolve("query") { it })
        assertNull(restored.resolve("query") { it.takeUnless { signature -> signature == "b" } })
        assertTrue(restored.changed)
        assertNull(restored.resolve("query") { it })
        restored.remember("query", listOf("c"))
        assertEquals(listOf("c"), restored.resolve("query") { it })
    }
}
