package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CouiOpen17DialogNativeMaterialTest {
    @Test fun bothButtonVariantsStartFromACleanProbe() {
        val history = mutableListOf<String>()
        assertTrue(verifyDialogButtonVariants { primary, cleanup ->
            val kind = if (primary) "primary" else "secondary"
            history.add(kind)
            cleanup.register { history.add("clear $kind") }
        })
        assertEquals(listOf("primary", "clear primary", "secondary", "clear secondary"), history)
    }

    @Test fun failedUndoStillReleasesTheBlurAndRejectsTheWholeProbe() {
        val history = mutableListOf<String>()
        assertFalse(verifyDialogButtonVariants { primary, cleanup ->
            assertTrue(primary)
            cleanup.register { history.add("blur") }
            cleanup.register { history.add("corner") }
            cleanup.register { history.add("edge"); throw SecurityException() }
            cleanup.register { history.add("shadow") }
        })
        assertEquals(listOf("shadow", "edge", "corner", "blur"), history)
    }

    @Test fun partiallyAppliedSecondaryMaterialIsClearedBeforeFallback() {
        val history = mutableListOf<String>()
        val decision = selectCouiOpen17Renderer(RenderRequest.Validate, { OplusVersion(40, 12) }) { capability ->
            capability != RenderCapability.BUTTON || verifyDialogButtonVariants { primary, cleanup ->
                cleanup.register { history.add(if (primary) "primary" else "secondary") }
                if (!primary) {
                    cleanup.register { history.add("corner") }
                    throw NoSuchMethodError()
                }
            }
        }
        assertFalse(decision.native)
        assertEquals(RenderCapability.BUTTON, decision.capability)
        assertEquals(listOf("primary", "corner", "secondary"), history)
    }
}
