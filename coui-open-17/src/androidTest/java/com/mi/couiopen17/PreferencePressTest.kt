package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PreferencePressTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val card get() = rule.onNodeWithTag("card")
    private val row get() = rule.onNodeWithText("B")
    private val night = mutableStateOf(false)
    private val effects = mutableStateOf(CouiOpen17Effects())

    private fun show(dark: Boolean, middle: CouiOpen17Slot) {
        night.value = dark
        rule.setContent {
            CouiOpen17Theme(
                dark = night.value,
                options = CouiOpen17Options(overrideColor = Color.Blue),
                effects = effects.value,
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Box(Modifier.testTag("card")) {
                        CouiOpen17Group(null, listOf<CouiOpen17Slot>(
                            { CouiOpen17Item("A") },
                            middle,
                            { CouiOpen17Item("C") },
                            { CouiOpen17Item("D", Modifier.testTag("last")) },
                        ))
                    }
                }
            }
        }
    }

    // Sample the flat center column, avoiding both text and the trailing control.
    // The line above B lies on B's first pixel. The line below it lies on C's.
    private inner class Samples {
        private val origin = card.fetchSemanticsNode().boundsInRoot.topLeft
        private val bounds = row.fetchSemanticsNode().boundsInRoot
        private val x = (bounds.center.x - origin.x).roundToInt()
        private val y = (bounds.center.y - origin.y).roundToInt()
        private val above = (bounds.top - origin.y).roundToInt()
        private val below = (bounds.bottom - origin.y).roundToInt()
        private val other = (rule.onNodeWithTag("last").fetchSemanticsNode().boundsInRoot.top - origin.y).roundToInt()
        private val initial = frame()
        private val background = initial[x, y].red
        private val line = initial[x, other].red

        init {
            assertTrue("The unrelated divider must be visible", kotlin.math.abs(line - background) > .07f)
            assertRestored(initial)
        }

        fun frame() = card.captureToImage().toPixelMap()

        fun assertHeld(image: PixelMap, dark: Boolean) {
            val expected = if (dark) background + (1f - background) * .2f else background * (1f - 31f / 255)
            assertEquals("Only one background mask", expected, image[x, y].red, .012f)
            assertEquals("Upper divider fades", image[x, y].red, image[x, above].red, .012f)
            assertEquals("Lower divider fades", background, image[x, below].red, .012f)
            assertEquals("Unrelated divider stays", line, image[x, other].red, .012f)
        }

        fun assertRestored(image: PixelMap) {
            assertEquals("Row background", background, image[x, y].red, .012f)
            for (edge in listOf(above, below, other)) {
                assertEquals("Divider at y = $edge", line, image[x, edge].red, .012f)
            }
        }

        fun at(image: PixelMap, point: Offset) =
            image[(point.x - origin.x).roundToInt(), (point.y - origin.y).roundToInt()]
    }

    @Test fun middleRowTintsOnlyBackgroundAndRestoresBothLinesOnDragOutAndRelease() {
        var clicks = 0
        show(dark = false) {
            CouiOpen17Item("B", onClick = { clicks++ }, trailing = {
                Box(Modifier.size(18.dp).background(Color.Green).testTag("swatch"))
            })
        }
        val samples = Samples()
        val swatch = rule.onNodeWithTag("swatch", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        row.performTouchInput { down(center) }
        try {
            val held = samples.frame()
            samples.assertHeld(held, dark = false)
            assertEquals("Opaque foreground stays green", 1f, samples.at(held, swatch).green, .01f)
            row.performTouchInput { moveTo(Offset(centerX, -height / 2f)) }
            samples.assertRestored(samples.frame())
        } finally {
            row.performTouchInput { up() }
        }
        samples.assertRestored(samples.frame())
        assertEquals(0, clicks)
        row.performTouchInput { down(center) }
        try {
            samples.assertHeld(samples.frame(), dark = false)
        } finally {
            row.performTouchInput { up() }
        }
        samples.assertRestored(samples.frame())
        assertEquals(1, clicks)
    }

    @Test fun horizontalExitKeepsBothDividersHiddenWithoutKeepingTheClick() {
        var clicks = 0
        show(dark = false) { CouiOpen17Item("B", onClick = { clicks++ }) }
        val samples = Samples()
        row.performTouchInput { down(center) }
        try {
            row.performTouchInput { moveTo(Offset(width + 40.dp.toPx(), centerY)) }
            samples.assertHeld(samples.frame(), dark = false)
        } finally {
            row.performTouchInput { up() }
        }
        samples.assertRestored(samples.frame())
        assertEquals(0, clicks)
    }

    @Test fun secondPointerDoesNotEndTheRowsVisualHold() {
        show(dark = true) { CouiOpen17Item("B", onClick = {}) }
        val samples = Samples()
        row.performTouchInput { down(0, center) }
        try {
            row.performTouchInput { down(1, center + Offset(6.dp.toPx(), 0f)) }
            samples.assertHeld(samples.frame(), dark = true)
            row.performTouchInput { up(0) }
            samples.assertHeld(samples.frame(), dark = true)
        } finally {
            row.performTouchInput { cancel() }
        }
        samples.assertRestored(samples.frame())
    }

    @Test fun disablingAHeldRowRestoresBothLinesWithoutDeliveringThePendingClick() {
        val enabled = mutableStateOf(true)
        var clicks = 0
        show(dark = false) { CouiOpen17Item("B", Modifier.testTag("target"), enabled = enabled.value, onClick = { clicks++ }) }
        val samples = Samples()
        val target = rule.onNodeWithTag("target")
        target.performTouchInput { down(center) }
        try {
            samples.assertHeld(samples.frame(), dark = false)
            rule.runOnIdle { enabled.value = false }
            samples.assertRestored(samples.frame())
        } finally {
            target.performTouchInput { up() }
        }
        target.performTouchInput { down(center) }
        try {
            samples.assertRestored(samples.frame())
        } finally {
            target.performTouchInput { up() }
        }
        rule.runOnIdle { assertEquals(0, clicks) }
    }

    @Test fun immediateUpShowsPartialPulseAndNewDownRevokesPendingExit() {
        lateinit var press: PreferencePress
        rule.setContent { press = PreferencePress(rememberCoroutineScope()) }
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                press.pointerDown(true)
                press.pointerDown(false)
            }
            rule.mainClock.advanceTimeBy(144)
            rule.runOnUiThread { assertTrue("Minimum visible pulse", press.progress in .68f..0.9f) }
            rule.mainClock.advanceTimeBy(112)
            rule.runOnUiThread { assertTrue("Already reversing before full opacity", press.progress < .5f) }
            rule.mainClock.advanceTimeBy(650)
            rule.runOnUiThread {
                assertEquals(0f, press.progress, .001f)
                press.pointerDown(true)
                press.pointerDown(false)
            }
            rule.mainClock.advanceTimeBy(48)
            rule.runOnUiThread { press.pointerDown(true) }
            rule.mainClock.advanceTimeBy(600)
            rule.runOnUiThread {
                assertEquals(1f, press.progress, .001f)
                press.pointerDown(false)
            }
            rule.mainClock.advanceTimeBy(600)
            rule.runOnUiThread { assertEquals(0f, press.progress, .001f) }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun changingThemeAndEffectsDuringPressKeepsTheMaskAndCancelRestoresNewColors() {
        var clicks = 0
        show(dark = true) { CouiOpen17Item("B", onClick = { clicks++ }) }
        val dark = Samples()
        rule.runOnIdle { night.value = false }
        val light = Samples()
        row.performTouchInput { down(center) }
        try {
            light.assertHeld(light.frame(), dark = false)
            rule.runOnIdle { night.value = true }
            dark.assertHeld(dark.frame(), dark = true)
            rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = false, outline = false) }
            dark.assertHeld(dark.frame(), dark = true)
        } finally {
            row.performTouchInput { cancel() }
        }
        dark.assertRestored(dark.frame())
        assertEquals(0, clicks)
    }

    @Test fun switchKeepsItsRowHeldDuringDragAndCancelRestoresThumbWithoutToggling() {
        var changes = 0
        show(dark = true) {
            CouiOpen17SwitchPreference("B", checked = true) { changes++ }
        }
        val samples = Samples()
        val bounds = row.fetchSemanticsNode().boundsInRoot
        // The checked thumb is 16 dp of row padding plus 12 dp inside the track.
        val thumb = Offset(bounds.right - with(rule.density) { 28.dp.toPx() }, bounds.center.y)
        row.performTouchInput { down(Offset(width - 28.dp.toPx(), centerY)) }
        try {
            samples.assertHeld(samples.frame(), dark = true)
            row.performTouchInput { moveBy(Offset(-32.dp.toPx(), 0f)) }
            val dragged = samples.frame()
            samples.assertHeld(dragged, dark = true)
            assertTrue("Thumb moved left", samples.at(dragged, thumb).red < .8f)
        } finally {
            row.performTouchInput { cancel() }
        }
        val restored = samples.frame()
        samples.assertRestored(restored)
        assertEquals("Thumb returned", 1f, samples.at(restored, thumb).red, .01f)
        row.assertIsOn()
        assertEquals(0, changes)
    }
}
