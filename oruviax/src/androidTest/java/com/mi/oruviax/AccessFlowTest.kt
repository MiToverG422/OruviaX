package com.mi.oruviax

import android.app.Activity
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.access.AccessController
import com.mi.oruviax.access.FrameworkState
import com.mi.oruviax.access.RootState
import com.mi.oruviax.access.deviceAccess
import com.mi.oruviax.access.activation
import com.mi.oruviax.access.runRootProbe
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.HomeContent
import com.mi.oruviax.ui.LocalAccess
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.intro.IntroPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

internal fun Activity.accessShot(name: String) {
    if (InstrumentationRegistry.getArguments().getString("accessShots") != "1") return
    check(window.decorView.isShown)
    val image = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
    testArtifact("access-$name.png").outputStream().use {
        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
    }
    image.recycle()
}

@RunWith(AndroidJUnit4::class)
class AccessFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun realAppProcessPipesReadTheActualUnprivilegedUid() = runBlocking {
        // Exercise Android's Process implementation. Neither command requests privileges.
        assertEquals(RootState.Denied, runRootProbe { ProcessBuilder("/system/bin/id", "-u").start() })
        assertEquals(RootState.Granted, runRootProbe { ProcessBuilder("/system/bin/echo", "0").start() })
    }

    @Test fun simulatedGrantAndServiceChangesStayInSyncInAllThreeStyles() {
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        try {
            val style = mutableStateOf(UiStyle.ORUVIA)
            val setup = mutableStateOf(true)
            var available = false
            lateinit var change: (Boolean) -> Unit
            val rootVersion = "30.0:MAGISK:R (30000)"
            val fake = AccessController(scope, probe = { RootState.Granted }, readVersion = { rootVersion },
                watch = { listener ->
                    change = { available = it; listener(it) }
                    change(false)
                    true
                },
                read = { if (available) FrameworkState.Connected(102, "LSPosed", "2.2.0-it", 7899) else FrameworkState.Unbound })
            rule.runOnUiThread {
                rule.activity.setContent {
                    val kit = style.value.kit
                    CompositionLocalProvider(LocalAccess provides fake,
                        LocalAppearance provides Appearance(style = style.value)) {
                        kit.Theme(dark = true, accent = Accent.Default) {
                            Column {
                                if (setup.value) IntroPermissions()
                                else HomeContent(kit, dark = true, toggleHomeCard = {}, open = {})
                            }
                        }
                    }
                }
            }
            fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
            val connected = rule.activity.getString(R.string.access_lsp_connected, 102)
            val detailed = rule.activity.getString(R.string.access_lsp_detail, "LSPosed", "2.2.0-it (7899)", 102)
            text(R.string.access_lsp_unbound).assertIsDisplayed()
            // Trigger the fake probe directly. No automated click on a real approval action.
            rule.runOnIdle { fake.verifyRoot(); fake.refreshAfterActivation() }
            for (variant in UiStyle.entries) {
                rule.runOnIdle { style.value = variant; setup.value = true; change(true) }
                text(R.string.home_status_root_granted).assertIsDisplayed()
                rule.onNodeWithText(connected).assertIsDisplayed()
                rule.runOnIdle { setup.value = false }
                rule.onNodeWithText(rootVersion).assertIsDisplayed()
                rule.onNodeWithText(detailed).assertIsDisplayed()
                if (InstrumentationRegistry.getArguments().getString("versionShots") == "1") {
                    val image = rule.onNodeWithTag("homeVersions").captureToImage().asAndroidBitmap()
                    rule.activity.testArtifact("versions-${variant.name}.png").outputStream().use {
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
                rule.onNodeWithTag("homeFramework").performClick()
                rule.onNodeWithText(rule.activity.getString(R.string.access_lsp_explain), substring = true)
                    .assertIsDisplayed()
                text(R.string.access_refresh).performClick()
                rule.runOnIdle { change(false) }
                text(R.string.access_lsp_unbound).assertIsDisplayed()
                rule.onNodeWithText(detailed).assertDoesNotExist()
                rule.onNodeWithText(rootVersion).assertIsDisplayed()
            }
            assertEquals(RootState.Unchecked, deviceAccess.snapshot.value.root)
        } finally {
            scope.cancel()
        }
    }

    @Test fun homeCanCancelVerificationAndRefreshAfterRecreationWithoutSu() {
        fun label(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        fun checkAccess() {
            val access = rule.activity.activation.access
            rule.waitUntil(5000) { access.snapshot.value.framework != FrameworkState.Checking }
            val state = access.snapshot.value
            Log.i("OruviaX-access-test", "root=${state.root}, framework=${state.framework}")
            assertNotEquals(FrameworkState.Unknown, state.framework)
            assertEquals(RootState.Unchecked, state.root)
            label(R.string.access_root_unchecked).assertIsDisplayed()
        }
        rule.onNodeWithTag("homeRoot").assertHasClickAction().assertIsDisplayed()
        checkAccess()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.activity.accessShot("home")
        rule.onNodeWithTag("homeRoot").performClick()
        label(R.string.access_verify).assertIsDisplayed()
        label(R.string.cancel).performClick()
        label(R.string.access_verify).assertDoesNotExist()
        rule.onNodeWithTag("homeFramework").assertHasClickAction().performClick()
        label(R.string.access_refresh).assertIsDisplayed()
        rule.waitForIdle()
        rule.activity.accessShot("framework")
        label(R.string.access_refresh).performClick()
        label(R.string.access_refresh).assertDoesNotExist()
        checkAccess()
        rule.activityRule.scenario.recreate()
        checkAccess()
    }
}
