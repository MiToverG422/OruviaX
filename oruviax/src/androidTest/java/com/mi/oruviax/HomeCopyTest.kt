package com.mi.oruviax

import android.os.Build
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.access.AccessController
import com.mi.oruviax.access.FrameworkState
import com.mi.oruviax.access.RootState
import com.mi.oruviax.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeCopyTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val writes = mutableListOf<Pair<String, String>>()
    private val clipboard = object : Clipboard {
        override suspend fun getClipEntry(): ClipEntry? = error("Copy must never read the clipboard")
        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            val clip = checkNotNull(clipEntry).clipData
            writes += clip.description.label.toString() to clip.getItemAt(0).text.toString()
        }
    }
    private var live = true
    private val access = AccessController(scope, probe = { RootState.Granted }, watch = { it(true); true },
        read = { if (live) FrameworkState.Connected(102, "LSPosed", "2.2.0-it", 7899) else FrameworkState.Unbound },
        readVersion = { "30.0:MAGISK:R (30000)" })

    @After fun clean() = scope.cancel()

    private fun open(style: UiStyle) {
        rule.runOnUiThread {
            access.refreshAfterActivation()
            rule.activity.setContent {
                CompositionLocalProvider(LocalClipboard provides clipboard, LocalAccess provides access,
                    LocalAppearance provides Appearance(style = style)) {
                    style.kit.Theme(dark = true, accent = Accent.Default) {
                        Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState())) {
                            HomeContent(style.kit, dark = true, toggleHomeCard = {}, open = {})
                        }
                    }
                }
            }
        }
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun prompt(id: Int) = rule.onNodeWithText(
        rule.activity.getString(R.string.home_copy_title, rule.activity.getString(id)))
    private fun confirm(id: Int, value: String) {
        val before = writes.size
        prompt(id).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.home_copy_action)).performClick()
        prompt(id).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(before + 1, writes.size)
            assertEquals(rule.activity.getString(id) to value, writes.last())
        }
    }

    @Test fun allDeviceRowsExposeAccessibleCopyAndUseTheirFullValue() {
        open(UiStyle.COUI)
        for (id in listOf(R.string.home_info_region, R.string.home_info_android_api, R.string.info_device_model,
            R.string.home_info_system_version, R.string.home_info_system_architecture,
            R.string.home_info_system_fingerprint, R.string.home_info_kernel_version)) {
            val row = text(id).performScrollTo()
            // The region row has a decorative flag after the title and the value.
            val texts = row.fetchSemanticsNode().config[SemanticsProperties.Text]
            assertEquals(rule.activity.getString(id), texts.first().text)
            val value = texts[1].text
            if (id == R.string.home_info_system_fingerprint) assertEquals(Build.FINGERPRINT, value)
            row.performSemanticsAction(SemanticsActions.OnLongClick)
            confirm(id, value)
        }
        assertEquals(7, writes.size)
    }

    @Test fun oruviaLongPress() = checkGestures(UiStyle.ORUVIA)
    @Test fun couiLongPress() = checkGestures(UiStyle.COUI)
    @Test fun materialLongPress() = checkGestures(UiStyle.MD3E)

    private fun checkGestures(style: UiStyle) {
        open(style)
        val model = R.string.info_device_model
        text(model).performScrollTo().performTouchInput { click() }
        prompt(model).assertDoesNotExist()
        text(model).performTouchInput { longClick() }
        prompt(model).assertIsDisplayed()
        assertTrue(writes.isEmpty())
        text(R.string.cancel).performClick()
        prompt(model).assertDoesNotExist()
        assertTrue(writes.isEmpty())
        text(model).performTouchInput { longClick() }
        confirm(model, Build.MODEL)
        rule.onNodeWithTag("homeRoot").performScrollTo().performTouchInput { longClick() }
        text(R.string.access_root_check).assertDoesNotExist()
        confirm(R.string.home_info_root, "30.0:MAGISK:R (30000)")
        rule.onNodeWithTag("homeFramework").performTouchInput { longClick() }
        text(R.string.access_refresh).assertDoesNotExist()
        prompt(R.string.home_status_lsp).assertIsDisplayed()
        rule.runOnIdle { live = false; access.refreshFramework() }
        val expected = rule.activity.getString(R.string.access_lsp_detail, "LSPosed", "2.2.0-it (7899)", 102)
        rule.onNodeWithText(expected).assertIsDisplayed()
        confirm(R.string.home_status_lsp, expected)
        text(R.string.access_lsp_unbound).assertIsDisplayed()
    }
}
