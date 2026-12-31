package com.mi.oruviax

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeveloperPageTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun item(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private fun open() {
        rule.onNodeWithTag("mainPages").performTouchInput { swipeLeft() }
        rule.onNodeWithTag("main-About").assertIsDisplayed()
        item(R.string.app_settings).scrollAboveBar(rule).performClick()
        rule.onNodeWithText("重播开场动画").assertDoesNotExist()
        item(R.string.setting_hide_module_icon).performScrollTo().assertIsEnabled()
        item(R.string.dev_options).performScrollTo().performClick()
    }

    @Test fun setupAndTestCrashAreBehindConfirmation() {
        open()
        item(R.string.dev_activate).performClick()
        item(R.string.dev_activate_confirm).assertIsDisplayed()
        item(android.R.string.cancel).performClick()
        item(R.string.crash_test).performScrollTo().performClick()
        item(R.string.crash_test_confirm).assertIsDisplayed()
        item(android.R.string.cancel).performClick()
        item(R.string.dev_fps).performScrollTo().assertIsDisplayed()
    }

    @Test fun toolsAreReachableWithoutChangingAnyPreferences() {
        open()
        for (title in listOf(R.string.dev_cache, R.string.dev_hooks, R.string.dev_permissions,
            R.string.dev_bundle, R.string.dev_details, R.string.config_sync, R.string.config_snapshots,
            R.string.dev_timings, R.string.dev_trace)) {
            item(title).performScrollTo().performClick()
            item(title).assertIsDisplayed()
            if (title != R.string.dev_bundle && title != R.string.dev_trace) {
                rule.onNodeWithContentDescription(rule.activity.getString(R.string.dev_refresh)).assertIsDisplayed()
            }
            back()
            item(R.string.dev_options).assertExists()
        }
    }
}
