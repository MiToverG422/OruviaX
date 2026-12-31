package com.mi.couiopen17

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DropdownAnchorTest {
    private fun DropdownAnchor.active(
        focused: Boolean = true,
        down: Boolean = false,
        hovered: Boolean = false,
        key: Boolean = false,
    ) = showHover(focused, down, hovered, key)

    @Test fun pointerHandsOffToPopupWithoutChangingMaskTarget() {
        assertFalse(DropdownAnchor.Collapsed.active())
        assertTrue(DropdownAnchor.Collapsed.active(down = true))
        assertTrue(DropdownAnchor.Expanded.active())
        assertTrue(DropdownAnchor.Expanded.active(focused = false))
        assertFalse(DropdownAnchor.Collapsed.active(focused = false))
        assertFalse(DropdownAnchor.Collapsed.active())
    }

    @Test fun cancellationLosingFocusAndDisablingClearTransientFeedback() {
        assertTrue(DropdownAnchor.Collapsed.active(down = true))
        assertFalse(DropdownAnchor.Collapsed.active(down = false))
        assertFalse(DropdownAnchor.Collapsed.active(focused = false, down = true))
        assertFalse(DropdownAnchor.Disabled.active(down = true, hovered = true, key = true))
        assertFalse(DropdownAnchor.Disabled.active(focused = false))
    }

    @Test fun mouseAndKeyboardUseTheSameHoverTarget() {
        assertTrue(DropdownAnchor.Collapsed.active(hovered = true))
        assertTrue(DropdownAnchor.Collapsed.active(key = true))
        assertTrue(DropdownAnchor.Expanded.active(hovered = true, key = true))
        assertFalse(DropdownAnchor.Collapsed.active(focused = false, hovered = true, key = true))
    }
}
