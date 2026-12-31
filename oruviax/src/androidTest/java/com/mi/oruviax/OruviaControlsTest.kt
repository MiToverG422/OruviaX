package com.mi.oruviax

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.couiopen17.CouiOpen17BottomBarAutoCollapse as Collapse
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.update.UpdateSession
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OruviaControlsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val file = "oruvia_flat_controls_test"
    private fun node(name: String) = rule.onNodeWithTag(name, useUnmergedTree = true)
    private fun tab(id: Int) = rule.onNode(
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasText(rule.activity.getString(id)))

    @After fun cleanup() {
        rule.activity.deleteSharedPreferences(file)
        rule.activity.deleteSharedPreferences("${file}_desk")
    }

    private fun shot(name: String, popup: Boolean = false) {
        if (InstrumentationRegistry.getArguments().getString("oruviaShots") != "1") return
        rule.waitForIdle()
        val image = if (popup) {
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            check(rule.activity.window.decorView.isShown)
            checkNotNull(automation.takeScreenshot())
        } else rule.onRoot().captureToImage().asAndroidBitmap()
        rule.activity.testArtifact("oruvia-$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun lightControls() = verify(Mode.Light)
    @Test fun darkControls() = verify(Mode.Dark)

    private fun assertFixedDuringDrag(handle: SemanticsNodeInteraction, content: SemanticsNodeInteraction) {
        // The outer hit box stays put even when the inner layer is pulled out of its clip.
        val initial = content.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        handle.performTouchInput {
            down(center)
            advanceEventTime(android.view.ViewConfiguration.getLongPressTimeout() + 100L)
            moveTo(center + Offset(width * .4f, -height * 2.5f))
        }
        try {
            rule.mainClock.advanceTimeBy(250)
            val dragged = content.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            check(initial == dragged) { "Bottom bar moved from $initial to $dragged" }
        } finally {
            handle.performTouchInput {
                moveTo(center)
                up()
            }
        }
    }

    @Test fun heldDragKeepsTabsInPlaceAndCancelsThePress() {
        open(Mode.Dark)
        val features = tab(R.string.tab_features)
        val home = tab(R.string.tab_home)
        assertFixedDuringDrag(features, home)
        home.assertIsSelected()
        features.performTouchInput { click() }
        features.assertIsSelected()
    }

    @Test fun compactLanguageMenuFitsLabelsAndReopensAtTheLastSelection() {
        val kit = UiStyle.ORUVIA.kit
        val options = AppLanguage.entries.map { it.nativeName.ifEmpty { "跟随系统" } }
        val selected = mutableIntStateOf(0)
        val scale = mutableFloatStateOf(1f)
        rule.runOnUiThread {
            rule.activity.setContent {
                val density = Density(LocalDensity.current.density, scale.floatValue)
                CompositionLocalProvider(LocalDensity provides density) {
                    kit.Theme(dark = true, accent = Accent.Default) {
                        kit.Dropdown("应用语言", options, selected.intValue) { selected.intValue = it }
                    }
                }
            }
        }
        val trigger = rule.onNodeWithText("应用语言")
        val menu = node("oruviaDropdownSurface")
        fun option(index: Int) = rule.onNode(hasText(options[index]) and hasAnyAncestor(isPopup()))
        trigger.performClick()
        val compact = menu.assertIsDisplayed().getUnclippedBoundsInRoot()
        val compactWidth = compact.right - compact.left
        check(compactWidth < 210.dp && compact.bottom - compact.top <= 369.dp) { "Language menu: $compact" }
        val first = option(0).assertIsSelected().getUnclippedBoundsInRoot()
        val next = option(1).getUnclippedBoundsInRoot()
        check(next.top - first.top in 39.dp..41.dp) { "Language row spacing: $first $next" }
        option(options.lastIndex).performScrollTo().assertIsDisplayed().performClick()
        menu.assertDoesNotExist()
        rule.runOnIdle {
            check(selected.intValue == options.lastIndex)
            scale.floatValue = 1.6f
        }
        trigger.performClick()
        option(options.lastIndex).assertIsDisplayed().assertIsSelected()
        val large = menu.getUnclippedBoundsInRoot()
        check(large.right - large.left in compactWidth..245.dp)
        option(2).performScrollTo().assertIsDisplayed().performClick()
        rule.runOnIdle { check(selected.intValue == 2) }
    }

    @Test fun scrollAndReopenCompactBar() {
        open(Mode.Dark, fullGrid = true)
        tab(R.string.tab_features).performTouchInput { click() }
        node("oruviaFlatSearch").assertIsDisplayed()
        node("deskPlate-Desktop").assertIsDisplayed()
        shot("grid")
        rule.onRoot().performTouchInput {
            swipe(Offset(width * .55f, height * .72f), Offset(width * .55f, height * .36f), 480L)
        }
        rule.mainClock.advanceTimeBy(850)
        node("oruviaFlatSearch").assertIsDisplayed()
        node("couiAppBarBlur").assertDoesNotExist()
        val compact = node("bottomBarFolder").assertIsDisplayed()
        shot("compact")
        val expand = rule.activity.getString(com.mi.couiopen17.R.string.coui_open_17_bottom_bar_expand)
        assertFixedDuringDrag(compact, rule.onNodeWithContentDescription(expand, useUnmergedTree = true))
        compact.performTouchInput { click() }
        tab(R.string.tab_home).assertIsDisplayed().performTouchInput { click() }
        tab(R.string.tab_home).assertIsSelected()
    }

    private fun open(mode: Mode, fullGrid: Boolean = false) {
        val activity = rule.activity
        val updates by activity.viewModels<UpdateSession>()
        val settings = AppearanceStore(activity.getSharedPreferences(file, 0))
        settings.save(Appearance(barMode = BarMode.Off))
        settings.save(settings.read(UiStyle.ORUVIA).copy(mode = mode,
            preferredCollapse = if (fullGrid) Collapse.Right else Collapse.Off))
        val desk = DeskStorage(activity, "${file}_desk", preview = fullGrid)
        desk.save(DeskLayout.initial(4, desk.tiles.map { it.name }))
        rule.runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalDeskStorage provides desk) {
                    OruviaX(activity.window, updates, settings)
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun verify(mode: Mode) {
        open(mode)
        val activity = rule.activity
        tab(R.string.tab_home).assertIsSelected()
        node("oruviaBottomBarSurface").assertIsDisplayed()
        node("standardBottomBarSurface").assertDoesNotExist()
        node("liquidBottomBarSurface").assertDoesNotExist()
        shot("$mode-home")
        tab(R.string.tab_features).performTouchInput { click() }
        tab(R.string.tab_features).assertIsSelected()
        node("deskStyleButton").assertIsDisplayed()
        node("oruviaFlatSearch").assertIsDisplayed()
        node("couiAppBarBlur").assertDoesNotExist()
        shot("$mode-features")
        val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.performClick()
        node("oruviaFlatCancel").assertIsDisplayed()
        field.performTextInput(activity.getString(R.string.display_theme))
        node("mainFeature-Display").assertIsDisplayed()
        rule.onNodeWithContentDescription(activity.getString(R.string.feature_clear), useUnmergedTree = true)
            .performTouchInput { click() }
        field.assertTextEquals("")
        rule.onNodeWithText(activity.getString(android.R.string.cancel), useUnmergedTree = true)
            .performTouchInput { click() }
        node("mainFeature-Display").performTouchInput { click() }
        val label = activity.getString(R.string.ui_style)
        rule.onNodeWithText(label).performScrollTo().performClick()
        node("oruviaDropdownSurface").assertIsDisplayed()
        rule.onNode(hasText("Oruvia UI") and hasAnyAncestor(isPopup())).assertIsSelected()
        shot("$mode-menu", popup = true)
        rule.onNode(hasText("Oruvia UI") and hasAnyAncestor(isPopup())).performClick()
        node("oruviaDropdownSurface").assertDoesNotExist()
        rule.onNodeWithContentDescription(activity.getString(R.string.back)).performClick()
        tab(R.string.tab_about).performTouchInput { click() }
        tab(R.string.tab_about).assertIsSelected()
    }
}
