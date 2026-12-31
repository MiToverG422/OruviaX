package com.mi.couiopen17

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndependentControlMotionTest {
    @Test fun recyclerViewAppliesGainPerMoveAndTruncatesTowardZero() {
        assertEquals(40f, edgeDrag(100f, 0f, 1200f), 0f)
        assertEquals(-30f, edgeDrag(-100f, -300f, 1200f), 0f)
        assertEquals(0f, edgeDrag(-2f, -300f, 1200f), 0f)
        assertEquals(0f, edgeDrag(100f, 1200f, 1200f), 0f)
        assertEquals(100f, reverseTravel(40f, 0f, 1200f), .001f)
        assertEquals(1000f, reverseTravel(300f, 300f, 1200f), .001f)
    }

    @Test fun reverseGestureReturnsOnlySurplusToTheScrollable() {
        assertEquals(-40f, edgeRemainder(60f, -100f), 0f)
        assertEquals(0f, edgeRemainder(60f, -25f), 0f)
        assertEquals(60f, edgeRemainder(-40f, 100f), 0f)
        assertEquals(30f, edgeRemainder(20f, 30f), 0f)
        assertEquals(1200f, verticalEdge.listVelocity(0f, 1200f), 0f)
        assertEquals(0f, verticalEdge.listVelocity(-15f, -1200f), 0f)
        assertEquals(0f, verticalEdge.listVelocity(15f, -50f), 0f)
        assertTrue(verticalEdge.listVelocity(15f, -1200f) in -1199f..-1f)
    }

    @Test fun edgeImpulseIsSymmetricAndProgressivelyLimitedOnSmallWindows() {
        assertEquals(0f, verticalEdge.launchSpeed(5500f, 0f), 0f)
        val fast = verticalEdge.launchSpeed(60000f, 1000f)
        assertEquals(-fast, verticalEdge.launchSpeed(-60000f, 1000f), .001f)
        assertTrue(fast in 1f..59999f)
        assertTrue(verticalEdge.launchSpeed(60000f, 2000f) > fast)
        assertEquals(5f, verticalEdge.launchSpeed(5f, 1000f), .001f)
    }

    @Test fun cancellingOnePointerNeverClearsAnUnrelatedInteraction() {
        val state = ControlContacts()
        val focus = FocusInteraction.Focus()
        val hover = HoverInteraction.Enter()
        val a = PressInteraction.Press(Offset.Zero)
        val b = PressInteraction.Press(Offset.Zero)
        state.update(focus)
        state.update(hover)
        state.update(a)
        state.update(b)
        state.update(PressInteraction.Cancel(a))
        assertTrue(state.pressed)
        state.update(HoverInteraction.Exit(hover))
        assertFalse(state.hovered)
        assertTrue(state.pressed)
        state.update(PressInteraction.Release(b))
        assertFalse(state.pressed)
        assertTrue(state.focused)
        state.update(FocusInteraction.Unfocus(focus))
        assertFalse(state.focused)
    }

    @Test fun stateMaskColorsAndResponseAreThemeSpecific() {
        assertEquals(Color(0x1F000000), couiOpen17PressColor(false))
        assertEquals(Color(0x33FFFFFF), couiOpen17PressColor(true))
        assertEquals(Color(0x14000000), couiOpen17HoverColor(false))
        assertEquals(Color(0x26FFFFFF), couiOpen17HoverColor(true))
        assertEquals(Color(0x330000FF), couiOpen17FocusColor(Color.Blue, true))
        assertEquals(438.649f, stateMaskSpring.stiffness, .001f)
        assertEquals(1f, stateMaskSpring.dampingRatio, 0f)
    }
}
