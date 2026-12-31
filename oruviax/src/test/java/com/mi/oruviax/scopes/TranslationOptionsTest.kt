package com.mi.oruviax.scopes

import java.util.concurrent.locks.ReentrantReadWriteLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationOptionsTest {
    private object BrowserConfig {
        @JvmField val lock = ReentrantReadWriteLock()
        @JvmField val classes = mapOf(
            "pinned:15" to "CurrentView",
            "fixed" to "UniversalView",
            "modern:10" to "OlderView",
        )
        @JvmField val versions = mapOf(
            "modern" to listOf(10L, 5L, 8L),
            "pinned" to listOf(1L, 10L),
            "fixed" to listOf(7L),
            "broken" to listOf(1L, "unavailable"),
        )
    }

    private val resolver = TranslationVersions(BrowserConfig::class.java)

    @Test fun fallbackRequiresANewerVersionAndAnExistingMapping() {
        assertTrue(resolver.outdated("modern", 11, "OlderView"))
        assertFalse(resolver.outdated("modern", 10, "OlderView"))
        assertFalse(resolver.outdated("modern", 8, "OlderView"))
        assertFalse(resolver.outdated("modern", 0, "OlderView"))
        assertFalse(resolver.outdated("modern", 11, ""))
        assertFalse(resolver.outdated("unknown", 99, "OlderView"))
        assertFalse(resolver.outdated("broken", 99, "OlderView"))
    }

    @Test fun nativeUniversalAndExactVersionsWin() {
        assertFalse(resolver.outdated("pinned", 15, "CurrentView"))
        assertFalse(resolver.outdated("fixed", 15, "UniversalView"))
    }

    @Test fun inlineLookupRequiresTheVersionFieldReadByTheNativeRequest() {
        val incomplete = TranslationVersions(BrowserConfig::class.java, setOf("classes"))
        assertFalse(incomplete.outdated("modern", 11, "OlderView"))
        val active = TranslationVersions(BrowserConfig::class.java, setOf("classes", "versions"))
        assertTrue(active.outdated("modern", 11, "OlderView"))
    }
}
