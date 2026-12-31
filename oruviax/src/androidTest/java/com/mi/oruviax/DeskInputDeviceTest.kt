package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.DeskEditor
import com.mi.oruviax.ui.DeskMetrics
import com.mi.oruviax.ui.deskHoldTimeout
import com.mi.oruviax.ui.deskInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real input modifier without persisting a layout or opening any external activities. */
@RunWith(AndroidJUnit4::class)
class DeskInputDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val desk = DeskEditor(listOf("Display"), null, mutableStateOf(null))
    private var hold = 0L
    private var blankHold = 0L
    private var scale = 1f
    private val start get() = Offset(39f, 40f) * scale
    private val surface get() = rule.onNodeWithTag("input")

    @Before fun prepare() {
        rule.runOnUiThread {
            rule.activity.setContent {
                scale = LocalDensity.current.density
                blankHold = LocalViewConfiguration.current.longPressTimeoutMillis
                hold = deskHoldTimeout(blankHold)
                val grid = androidx.compose.runtime.remember(scale) {
                    DeskMetrics(4, Size(78f * scale, 94f * scale), 56f * scale, 12f * scale, false)
                }
                Box(Modifier.fillMaxSize().padding(top = 80.dp)) {
                    Box(Modifier.fillMaxSize().testTag("input").onGloballyPositioned {
                        desk.root = it
                        grid.grid = it
                        desk.attach(grid)
                    }.deskInput(desk, true, LocalHapticFeedback.current, 0f, null))
                }
            }
        }
        rule.waitForIdle()
    }

    private fun beginBlankHold() {
        val blank = start + Offset(78f * scale, 0f)
        surface.performTouchInput {
            down(0, blank)
            advanceEventTime(blankHold + 10L)
            moveTo(0, blank + Offset(0f, 1f))
        }
        rule.runOnIdle { assertTrue(desk.multiple) }
    }

    @Test fun cancelledBlankHoldRestoresNormalInput() {
        beginBlankHold()
        surface.performTouchInput { cancel() }
        rule.runOnIdle {
            assertFalse(desk.editing)
            assertTrue(desk.selected.isEmpty())
        }
        surface.performTouchInput {
            down(start)
            advanceEventTime(hold + 10L)
            moveTo(start + Offset(1f, 0f))
            up()
        }
        rule.runOnIdle { assertEquals("Display", desk.focus) }
    }

    @Test fun secondPointerInterruptsOnlyProvisionalBlankSelection() {
        for (firstUp in 0..1) {
            beginBlankHold()
            surface.performTouchInput {
                down(1, start)
                up(firstUp)
                up(1 - firstUp)
            }
            rule.runOnIdle {
                assertFalse(desk.editing)
                assertTrue(desk.selected.isEmpty())
                assertNull(desk.drag)
            }
        }
    }

    @Test fun cancelledBlankHoldKeepsExistingSelection() {
        beginBlankHold()
        surface.performTouchInput { up() }
        rule.runOnIdle {
            assertTrue(desk.multiple)
            desk.toggle("Display")
        }
        beginBlankHold()
        surface.performTouchInput { cancel() }
        rule.runOnIdle {
            assertTrue(desk.multiple)
            assertEquals(listOf("Display"), desk.selected)
        }
    }

    @Test fun swipeInsideTheCellCancelsTheTimerBeforeTheHold() {
        val point = start + Offset(2f, 15f) * scale
        surface.performTouchInput {
            down(start)
            moveTo(point, delayMillis = hold / 2)
            moveTo(point + Offset(1f, 0f), delayMillis = hold)
            up()
        }
        rule.runOnIdle {
            assertFalse(desk.editing)
            assertNull(desk.drag)
        }
    }

    @Test fun cancelledPreDragCannotReopenTheShortcut() {
        rule.mainClock.autoAdvance = false
        try {
            surface.performTouchInput {
                down(start)
                moveTo(start + Offset(1f, 0f), delayMillis = hold + 1)
            }
            rule.runOnIdle { assertEquals("Display", desk.preDrag) }
            surface.performTouchInput { cancel() }
            rule.mainClock.advanceTimeBy(500)
            rule.runOnIdle {
                assertNull(desk.preDrag)
                assertNull(desk.focus)
                assertFalse(desk.editing)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun firstMoveAcrossTheHoldDeadlineCountsTowardTheDrag() {
        val shift = Offset(21f * scale, 0f)
        surface.performTouchInput {
            down(start)
            moveTo(start + shift, delayMillis = hold + 1L)
        }
        try {
            rule.runOnIdle {
                assertNull(desk.focus)
                assertEquals(start + shift + desk.origin, desk.drag?.pointer)
                assertTrue((checkNotNull(desk.drag).center - desk.origin - start - shift).getDistance() < 1f)
            }
        } finally {
            surface.performTouchInput { cancel() }
        }
    }

    @Test fun minorMovementAfterHoldLeavesTheShortcutFocused() {
        surface.performTouchInput {
            down(start)
            advanceEventTime(hold + 10L)
            moveTo(start + Offset(1f, 0f))
            moveTo(start + Offset(10f * scale, 0f))
            up()
        }
        rule.runOnIdle {
            assertEquals("Display", desk.focus)
            assertNull(desk.drag)
        }
    }

    @Test fun secondaryPointerCanFinishTheSameDragWithoutAbortingIt() {
        surface.performTouchInput {
            down(0, start)
            advanceEventTime(hold + 10L)
            moveTo(0, start + Offset(1f, 0f))
            moveTo(0, start + Offset(32f * scale, 0f))
            down(1, start + Offset(78f * scale, 0f))
            up(0)
            moveTo(1, start + Offset(156f * scale, 0f))
            up(1)
        }
        rule.runOnIdle {
            assertEquals(2, desk.item("Display")?.x)
            assertNull(desk.focus)
        }
    }

    @Test fun releaseAndCancellationNeverReopenTheResizeMenu() {
        for (cancelled in listOf(true, false)) {
            rule.runOnIdle { desk.hold("Display") }
            surface.performTouchInput {
                val handle = start + Offset(22f, 28f) * scale
                down(handle)
                moveTo(handle + Offset(78f * scale, 0f))
                if (cancelled) cancel() else up()
            }
            rule.runOnIdle {
                assertNull(desk.focus)
                assertNull(desk.preview)
                assertNull(desk.resize)
                assertEquals(if (cancelled) 1 else 2, desk.item("Display")?.w)
            }
        }
    }
}
