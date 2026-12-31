package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17DatePicker
import com.mi.couiopen17.CouiOpen17NumberPicker
import com.mi.couiopen17.CouiOpen17Theme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PickerInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val number = mutableStateOf(9)
    private val changes = mutableListOf<Int>()
    private val date = mutableStateOf(LocalDate.of(2024, 2, 29))

    private fun show() {
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true) {
                    Column(Modifier.fillMaxSize().systemBarsPadding()) {
                        CouiOpen17NumberPicker(number.value, 0..9, {
                            changes.add(it)
                            number.value = it
                        }, Modifier.testTag("wheel"))
                        CouiOpen17DatePicker(date.value, { date.value = it },
                            minDate = LocalDate.of(2023, 1, 1), maxDate = LocalDate.of(2025, 3, 8))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun tapWrapsAndTouchFlingSettlesInsideTheRange() {
        show()
        val wheel = rule.onNodeWithTag("wheel")
        wheel.performTouchInput { click(Offset(center.x, height * .85f)) }
        rule.runOnIdle { assertEquals(listOf(0), changes) }
        wheel.performTouchInput { swipeUp() }
        rule.runOnIdle {
            assertTrue(changes.size > 1)
            changes.zipWithNext().forEach { (before, after) -> assertEquals((before + 1) % 10, after) }
        }
        val next = (number.value + 3) % 10
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(next.toFloat())) }
        rule.runOnIdle { assertEquals(next, number.value) }
    }

    @Test fun changingLeapYearUpdatesTheDayAndTheMaximumMonth() {
        show()
        fun select(range: ClosedFloatingPointRange<Float>, value: Float) {
            rule.onNode(SemanticsMatcher("picker range $range") {
                it.config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }?.range == range
            }).performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(value)) }
        }
        select(2023f..2025f, 2025f)
        rule.runOnIdle { assertEquals(LocalDate.of(2025, 2, 28), date.value) }
        select(1f..3f, 3f)
        rule.runOnIdle { assertEquals(LocalDate.of(2025, 3, 8), date.value) }
        select(1f..8f, 1f)
        rule.runOnIdle { assertEquals(LocalDate.of(2025, 3, 1), date.value) }
    }
}
