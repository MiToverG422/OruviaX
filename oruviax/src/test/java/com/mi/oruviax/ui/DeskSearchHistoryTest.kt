package com.mi.oruviax.ui

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskSearchHistoryTest {
    private var saved: String? = null
    private fun load() = DeskSearchHistory(saved) { saved = it }

    @Test fun newestFirstTrimsTheEdgesAndPromotesOnlyExactMatches() {
        val history = load()
        history.record(" \t\n　")
        assertNull(saved)
        history.record("  WiFi ")
        history.record("wifi")
        history.record("Wi  Fi")
        history.record("Wi Fi")
        history.record("\tWiFi\n")
        history.record("WiFi")
        val expected = listOf("WiFi", "Wi Fi", "Wi  Fi", "wifi")
        assertEquals(expected, history.entries)
        assertEquals(expected, load().entries)
    }

    @Test fun fullHistoryPromotesWithoutEvictingThenDropsOnlyTheOldest() {
        val history = load()
        (1..40).forEach { history.record("词$it") }
        history.record("词1")
        assertEquals(listOf("词1") + (40 downTo 2).map { "词$it" }, history.entries)
        history.record("词41")
        assertEquals(listOf("词41", "词1") + (40 downTo 3).map { "词$it" }, load().entries)
    }

    @Test fun fullUnicodeTermsSurviveReloadAndDeletionRemovesTheKeyWhenEmpty() {
        val term = "桌面📱 \"A\" / \\ 1234567890"
        val history = load()
        history.record(term)
        history.record("相机")
        history.remove("不存在")
        history.remove(" 相机 ")
        assertEquals(listOf(term), load().entries)
        history.remove(term)
        assertTrue(history.entries.isEmpty())
        assertNull(saved)
        history.record("系统")
        history.record("电池")
        history.clear()
        assertTrue(history.entries.isEmpty())
        assertTrue(load().entries.isEmpty())
        assertNull(saved)
    }

    @Test fun malformedDataLeavesSearchUsableAndValidMixedEntriesAreKeptInOrder() {
        for (raw in listOf(null, "", "not JSON", "null", "{}", "[\"truncated\"")) {
            saved = raw
            val history = load()
            assertTrue(history.entries.isEmpty())
            history.record("相机")
            assertEquals(listOf("相机"), load().entries)
        }
        saved = """[" 相机 ",42,null,{},false," ","电池","相机",["桌面"],"42"]"""
        assertEquals(listOf("相机", "电池", "42"), load().entries)
    }

    @Test fun restoreLimitsUniqueTermsAfterCleaning() {
        val words = (1..52).map { "词$it" }
        saved = Json.encodeToString(listOf(" ", "词1 ", "词1") + words)
        assertEquals(words.take(40), load().entries)
    }
}
