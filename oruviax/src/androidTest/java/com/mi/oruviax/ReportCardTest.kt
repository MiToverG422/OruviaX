package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.diagnostics.CrashPart
import com.mi.oruviax.diagnostics.CrashSection
import com.mi.oruviax.diagnostics.ReportCard
import com.mi.oruviax.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReportCardTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun couiReport() = checkCards(UiStyle.COUI)
    @Test fun oruviaReport() = checkCards(UiStyle.ORUVIA)
    @Test fun materialReport() = checkCards(UiStyle.MD3E)

    private fun checkCards(style: UiStyle) {
        val kit = style.kit
        val summary = CrashSection(CrashPart.Summary, "OruviaX\nReport: demo")
        val device = CrashSection(CrashPart.Device,
            "Device: Test Test PYB110\nAndroid: 17, API=37, patch=2026-12-01\nMemory: free=1, total=2, max=3 bytes")
        val log = CrashSection(CrashPart.Logs, (1..34).joinToString("\n") { "Line $it" })
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalAppearance provides Appearance(style = style)) {
                    kit.Theme(false, Accent.Default) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            kit.Frame("Report", back = {}, action = {}, bottom = {}) { padding ->
                                kit.PageColumn(padding) {
                                    ReportCard(kit, summary)
                                    ReportCard(kit, device)
                                    ReportCard(kit, log)
                                }
                            }
                        }
                    }
                }
            }
        }
        fun heading(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        rule.onNodeWithText("demo").assertIsDisplayed()
        rule.onNodeWithText("Test PYB110").assertIsDisplayed()
        rule.onNodeWithText("2026-12-01").assertDoesNotExist()
        heading(R.string.report_device).performClick()
        rule.onNodeWithText("Test PYB110").assertIsDisplayed()
        rule.onNodeWithText("2026-12-01").assertIsDisplayed()
        heading(R.string.report_heap).assertExists()
        heading(R.string.report_device).performClick()
        rule.onNodeWithText("2026-12-01").assertDoesNotExist()
        heading(R.string.report_log).performScrollTo().performClick()
        heading(R.string.report_previous).assertIsNotEnabled()
        heading(R.string.report_next).performScrollTo().performClick()
        rule.onNodeWithText("Line 33\nLine 34").assertIsDisplayed()
        heading(R.string.report_next).assertIsNotEnabled()
    }
}
