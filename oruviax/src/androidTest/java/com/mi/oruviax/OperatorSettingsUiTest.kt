package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.scopes.AppSettingsState
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.scopes.OperatorConfig
import com.mi.oruviax.scopes.Options
import com.mi.oruviax.ui.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OperatorSettingsUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun delayedSave(style: UiStyle) {
        // Hold the write open across several taps without changing the phone's settings.
        val settings = mutableStateOf(AppSettingsState(
            options = Options().withOperator(OperatorConfig(enabled = true)),
            packages = setOf(Hosts.Telephony), connected = true, loaded = true,
        ))
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = style.kit
                CompositionLocalProvider(LocalAppearance provides Appearance(style = style)) {
                    kit.Theme(dark = false, accent = Accent.Default) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            kit.PageColumn(PaddingValues()) {
                                OperatorSettings(kit, settings.value) { change ->
                                    val before = settings.value
                                    val updated = before.options.withOperator(change(before.options.operator))
                                    settings.value = before.copy(options = updated, saving = true)
                                }
                            }
                        }
                    }
                }
            }
        }
        val master = rule.onNodeWithText(rule.activity.getString(R.string.network_identity_title))
        val region = rule.onNodeWithText(rule.activity.getString(R.string.network_identity_preserve_call_region))
        val first = rule.onNodeWithText("SIM 1")
        val second = rule.onNodeWithText("SIM 2")
        first.performScrollTo().assertIsOn().performClick()
        first.assertIsEnabled().assertIsOff()
        master.assertIsEnabled().assertIsOn()
        region.assertIsEnabled().assertIsOff().performClick()
        region.assertIsOn()
        second.performScrollTo().assertIsEnabled().assertIsOn().performClick()
        rule.runOnIdle {
            val state = settings.value
            assertTrue(state.saving)
            assertFalse(state.options.operator.sim1.enabled)
            assertFalse(state.options.operator.sim2.enabled)
            assertTrue(state.options.operator.preserveCallRegion)
            settings.value = state.copy(saving = false)
        }
        first.assertIsEnabled().assertIsOff()
        second.assertIsEnabled().assertIsOff()
        rule.runOnIdle { settings.value = settings.value.copy(packages = emptySet()) }
        master.assertIsNotEnabled()
    }

    @Test fun oruvia() = delayedSave(UiStyle.ORUVIA)
    @Test fun coui() = delayedSave(UiStyle.COUI)
    @Test fun material() = delayedSave(UiStyle.MD3E)
}
