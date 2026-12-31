package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class PermissionStartDialogTest {
    private val pair = listOf("app.a", "app.b")

    @Test fun explicitSelectionConsumesOneCompleteExpiringPairOnly() {
        val choice = ConfirmedStart()
        assertFalse(choice.accept(null, true, false))
        assertFalse(choice.accept(emptyList(), true, false))
        assertFalse(choice.accept(listOf("app.a", ""), true, false))
        assertFalse(choice.accept(pair + "app.c", true, false))
        assertFalse(choice.accept(pair, false, false))
        assertFalse(choice.accept(pair, true, true))
        assertTrue(choice.accept(pair, true, false))
        assertFalse(choice.accept(pair, true, false))
    }

    @Test fun listenerStateRestoresAfterNestedCallsAndExceptions() {
        val selected = ThreadLocal<ConfirmedStart>()
        val outer = ConfirmedStart()
        selected.during(outer) {
            assertThrows(IllegalStateException::class.java) {
                selected.during(ConfirmedStart()) { error("dialog dismissed") }
            }
            assertSame(outer, selected.get())
        }
        assertNull(selected.get())
    }
}
