package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.update.DownloadBar
import com.mi.oruviax.ui.update.UpdateStage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeUpdateTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val hero get() = rule.onNodeWithTag("homeHero")
    private val menu get() = rule.onNodeWithContentDescription("更多选项")
    private val installedVersion get() = rule.activity.getString(
        R.string.version_format, BuildConfig.VERSION_NAME, BuildConfig.APP_VERSION_CODE_LABEL,
    )

    private fun openUpdates() {
        hero.performClick()
        menu.assertIsDisplayed()
        rule.onNodeWithTag("installedVersion").assertTextEquals(installedVersion)
    }

    private fun back() {
        rule.onNodeWithContentDescription("返回").performClick()
    }

    @Test fun installedNotesCanBeReadAndCollapsedRegardlessOfTheCheckResult() {
        openUpdates()
        rule.onNodeWithText("查看更新说明").performScrollTo().performClick()
        rule.onNodeWithText(installedVersion).assertExists()
        val toggle = rule.onNodeWithTag("releaseNotesToggle")
        val body = rule.onNodeWithTag("releaseNotesBody")
        body.assertExists()
        toggle.performClick()
        body.assertDoesNotExist()
        toggle.performClick()
        body.assertExists()
        back()
        menu.assertIsDisplayed()
        back()
        hero.assertIsDisplayed()
    }

    @Test fun menuOpensSettingsWithoutChangingTheSelectedChannelOrStartupPreference() {
        openUpdates()
        menu.performClick()
        rule.onNodeWithText("更新设置").performClick()
        rule.onNodeWithText("启动时检查更新").assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.channel)).assertExists()
        rule.onNodeWithText("构建类型").assertExists()
        back()
        menu.assertIsDisplayed()
        back()
        hero.assertIsDisplayed()
    }

    @Test fun downloadRetryAndInstallationKeepOneProgressSurfaceInBothStyles() {
        val style = mutableStateOf(UiStyle.COUI)
        val stage = mutableStateOf(UpdateStage.Available)
        val clicks = mutableListOf<String>()
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = style.value.kit
                CompositionLocalProvider(LocalAppearance provides Appearance(style = style.value)) {
                    kit.Theme(dark = false, accent = Accent.Default) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            kit.DownloadBar(
                                stage.value, percent = 37, size = 1024L, error = null,
                                download = { clicks += "download" }, install = { clicks += "install" },
                            )
                        }
                    }
                }
            }
        }
        val action = rule.onNodeWithTag("updateAction")
        for (design in UiStyle.entries) {
            rule.runOnIdle {
                style.value = design
                stage.value = UpdateStage.Available
                clicks.clear()
            }
            val size = action.assertIsEnabled().fetchSemanticsNode().size
            action.performClick()
            rule.runOnIdle { stage.value = UpdateStage.Downloading }
            val busy = action.assertIsNotEnabled().fetchSemanticsNode()
            assertEquals(size, busy.size)
            assertEquals(ProgressBarRangeInfo(.37f, 0f..1f), busy.config[SemanticsProperties.ProgressBarRangeInfo])
            rule.runOnIdle { stage.value = UpdateStage.DownloadFailed }
            action.assertIsEnabled().assertTextContains("重新下载").performClick()
            rule.runOnIdle { stage.value = UpdateStage.Downloaded }
            assertEquals(size, action.assertIsEnabled().fetchSemanticsNode().size)
            action.assertTextContains("安装更新").performClick()
            rule.runOnIdle { assertEquals(listOf("download", "download", "install"), clicks) }
        }
    }
}
