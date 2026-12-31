package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17SectionSlider
import com.mi.couiopen17.CouiOpen17SettingsSlider
import com.mi.couiopen17.LocalCouiOpen17SliderPainter
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.LocalThemePreview
import com.mi.oruviax.ui.coui.CouiOpen17Kit
import com.mi.oruviax.ui.coui.OruviaKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OruviaSliderTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun theDotTrackMirrorsInRtlAndDoesNotLeakIntoCoui() {
        val dark = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalThemePreview provides true) {
                    OruviaKit.Theme(dark.value, Accent.Default) {
                        check(LocalCouiOpen17SliderPainter.current != null)
                        Column(Modifier.fillMaxSize().background(OruviaKit.palette.card),
                            verticalArrangement = Arrangement.Center) {
                            for (direction in LayoutDirection.entries) {
                                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                    OruviaKit.Slider(.5f, true, Modifier.testTag(direction.name)) {}
                                }
                            }
                            CouiOpen17Kit.Theme(dark.value, Accent.Default) {
                                check(LocalCouiOpen17SliderPainter.current == null)
                            }
                        }
                    }
                }
            }
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle { dark.value = night }
            for (direction in LayoutDirection.entries) {
                val frame = rule.onNodeWithTag(direction.name).captureToImage().toPixelMap()
                // Count the individual illuminated dots, excluding the grip and both end caps.
                fun spots(start: Int): Int {
                    var lit = false
                    var total = 0
                    for (x in start until start + frame.width / 4) {
                        val color = frame[x, frame.height / 2]
                        val red = color.red - color.green > .35f
                        if (red && !lit) total++
                        lit = red
                    }
                    return total
                }
                val left = spots(frame.width / 8)
                val right = spots(frame.width * 5 / 8)
                assertTrue(if (direction == LayoutDirection.Ltr) left >= 4 && right == 0 else right >= 4 && left == 0)
            }
        }
    }

    @Test fun realSectionAndContinuousControlsKeepTouchAndAccessibility() {
        val enabled = mutableStateOf(true)
        val section = mutableStateOf(0)
        val value = mutableStateOf(.2f)
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalThemePreview provides true, LocalLayoutDirection provides LayoutDirection.Rtl) {
                    OruviaKit.Theme(true, Accent.Default) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                            CouiOpen17SectionSlider(section.value, { section.value = it },
                                Modifier.fillMaxWidth().testTag("stops"), enabled.value, 0..4, haptics = false)
                            CouiOpen17SettingsSlider(value.value, { value.value = it },
                                Modifier.fillMaxWidth().testTag("continuous"))
                        }
                    }
                }
            }
        }
        val stops = rule.onNodeWithTag("stops")
        stops.performTouchInput { click(Offset(2f, centerY)) }
        assertEquals(ProgressBarRangeInfo(4f, 0f..4f, 3),
            stops.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo])
        stops.performSemanticsAction(SemanticsActions.SetProgress) { check(it(1.82f)) }
        rule.runOnIdle {
            assertEquals(2, section.value)
            enabled.value = false
        }
        stops.assertIsNotEnabled().performTouchInput { click(Offset(2f, centerY)) }
        rule.runOnIdle { assertEquals(2, section.value) }
        val continuous = rule.onNodeWithTag("continuous")
        continuous.performTouchInput { down(center); moveTo(Offset(centerX, 1f)); up() }
        rule.runOnIdle { assertEquals(.2f, value.value, .0001f) }
        continuous.performTouchInput {
            down(Offset(width * .8f, centerY))
            moveTo(center, 120L)
            advanceEventTime(180L)
            up()
        }
        val range = continuous.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(.5f, range.current, .001f)
        assertEquals(0, range.steps)
    }
}
