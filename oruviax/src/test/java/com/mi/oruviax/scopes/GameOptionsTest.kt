package com.mi.oruviax.scopes

import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

class GameOptionsTest {
    @Test fun persistedSkinsKeepTheirOrderAndUnknownNamesUseTheDefault() {
        val key = Option.GameSkin.key
        val saved = listOf("default", "gungod-comp", "gungod-snipe", "genshin-hutao",
            "genshin-xiangling", "genshin-keqing", "genshin-shenlilinghua", "naruto")
        saved.forEachIndexed { index, name ->
            assertEquals(index, Options.read(mapOf(key to name))[Option.GameSkin])
            assertEquals(index, Options.read(mapOf(key to index))[Option.GameSkin])
        }
        assertEquals(0, Options.read(mapOf(key to "unknown"))[Option.GameSkin])
        assertEquals(0, Options.read(mapOf(key to 8))[Option.GameSkin])
        assertFalse(Options.read(mapOf(key to 1)).on(Option.GameSkins))
    }

    @Test fun bookmarkCapacityAppliesOnlyToTheGuardForTheSelectedList() {
        val list = mutableListOf<String>()
        val read = BookmarkRead(list)
        assertEquals(9, read.size(list, 9))
        assertEquals(9, read.size(mutableListOf<String>(), 9))
        assertEquals(7, read.size(list, 9))
        assertEquals(10, read.size(list, 10))
        assertEquals(10, read.size(list, 10))
        val small = BookmarkRead(list)
        assertEquals(5, small.size(list, 5))
        assertEquals(5, small.size(list, 5))
    }

    private class Config(@JvmField var values: Set<String>)
    private val packages = Config::class.java.getDeclaredField("values")

    @Test fun musicCardViewIsScopedReentrantAndRestoresTheSharedSetOnError() {
        val original = setOf("player")
        val config = Config(original)
        var active = true
        val reader = GameMusicRead(packages) { active }
        val failure = runCatching {
            reader.read(config) {
                assertTrue("other" in config.values)
                assertFalse("" in config.values)
                assertEquals(original.toList(), config.values.toList())
                val otherThread = FutureTask { "other" in config.values }
                Thread(otherThread).start()
                assertFalse(otherThread.get())
                reader.read(config) { assertTrue("other" in config.values) }
                assertTrue("other" in config.values)
                active = false
                assertFalse("other" in config.values)
                assertTrue("player" in config.values)
                error("cancelled")
            }
        }
        assertEquals("cancelled", failure.exceptionOrNull()?.message)
        assertSame(original, config.values)
    }

    @Test fun musicCardDoesNotOverwriteAHostRefresh() {
        val config = Config(setOf("first"))
        val replacement = setOf("replacement")
        GameMusicRead(packages) { true }.read(config) {
            assertTrue("other" in config.values)
            config.values = replacement
        }
        assertSame(replacement, config.values)
    }

    @Test fun displayAcceptsBothToolbarOrdersAndRejectsUnknownValues() {
        assertEquals(0, gameToolbarValue(listOf(TEXT, INT, TEXT, TEXT, BOOL)))
        assertEquals(1, gameToolbarValue(listOf(INT, TEXT, TEXT, TEXT, BOOL)))
        assertNull(gameToolbarValue(listOf(INT, INT, TEXT, TEXT, BOOL)))
        assertNull(gameToolbarValue(listOf(TEXT, INT, BOOL)))
        assertEquals("37", gameCelsius(37.8f))
        assertEquals("0", gameCelsius(0f))
        assertEquals("100", gameCelsius(100f))
        listOf(-1f, 101f, Float.NaN, Float.POSITIVE_INFINITY).forEach { assertEquals("--", gameCelsius(it)) }
    }

    @Test fun developerSelectionsUseNativeNumericTypesOnlyWhereRequired() {
        assertTrue(gameIntegerChoice("feel_adjust_v2_idle_fade_delay_sec_key"))
        assertTrue(gameIntegerChoice("assistant_tool_style_mock_key"))
        assertFalse(gameIntegerChoice("theme_key"))
    }
}
