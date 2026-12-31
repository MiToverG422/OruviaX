package com.mi.oruviax

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.BarMode
import com.mi.oruviax.ui.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DisplayThemeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var fixture: GalleryFixture
    private val store get() = fixture.store

    @Before fun openSettings() {
        fixture = rule.openGallery()
        rule.onNodeWithContentDescription("显示与主题").performClick()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.appearance_preview)).assertExists()
    }

    private val verticalScroll = hasScrollAction() and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun row(label: String) = rule.onNodeWithText(label).performScrollTo().apply {
        // Reverse scrolling may put a row underneath the expanded toolbar. Leave room below
        // the row as well, so opening the material seed picker keeps its swatches reachable.
        val viewport = onAncestors().filterToOne(verticalScroll)
        val bounds = viewport.fetchSemanticsNode().boundsInRoot
        val y = fetchSemanticsNode().boundsInRoot.center.y
        if (y < bounds.top + bounds.height / 4 || y > bounds.bottom - bounds.height / 4) {
            viewport.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
                check(scroll(0f, y - bounds.center.y))
            }
        }
        assertIsDisplayed()
    }

    private fun menuItem(option: String) = rule.onNode(hasText(option) and hasAnyAncestor(isPopup()))

    private fun selectOption(option: String) {
        val item = menuItem(option)
        // COUI disables scrolling when all items fit. The ten-palette menu may need it.
        if (item.onAncestors().filter(verticalScroll).fetchSemanticsNodes().isNotEmpty()) {
            item.performScrollTo()
        }
        item.assertIsDisplayed().performClick()
        rule.waitForIdle()
    }

    private fun choose(label: String, option: String) {
        row(label).performClick()
        selectOption(option)
    }

    @Test fun onlyCouiHasTheFeatureBackgroundGroup() {
        val heading = rule.activity.getString(R.string.feature_page)
        val label = rule.activity.getString(R.string.feature_background)
        val choices = rule.activity.resources.getStringArray(R.array.feature_backgrounds)
        row(label).assert(hasText(choices[1]))
        choose(label, choices[0])
        for (style in listOf("Oruvia UI", "MD3E")) {
            choose("界面样式", style)
            rule.onNodeWithText(heading).assertDoesNotExist()
            rule.onNodeWithText(label).assertDoesNotExist()
            assertTrue(!store.read().showsFeatureBackground)
        }
        choose("界面样式", "COUI 17")
        row(label).assert(hasText(choices[0]))
        choose(label, choices[1])
        assertTrue(store.read().showsFeatureBackground)
    }

    @Test fun previewShowsOnlyHomeHeadingAndWordmarkInEveryStyle() {
        val description = rule.activity.getString(R.string.appearance_preview)
        val preview = rule.onNodeWithContentDescription(description)
        val text = hasAnyAncestor(hasContentDescription(description)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
        val heading = rule.activity.getString(R.string.tab_home)
        val brand = rule.activity.getString(R.string.app_name)
        for (style in listOf("COUI 17", "Oruvia UI", "MD3E")) {
            if (style != "COUI 17") choose("界面样式", style)
            preview.performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            val labels = rule.onAllNodes(text, useUnmergedTree = true).fetchSemanticsNodes()
                .flatMap { it.config[SemanticsProperties.Text] }.map { it.text }
            assertEquals(style, listOf(heading, brand), labels)
            if (InstrumentationRegistry.getArguments().getString("appearanceShots") == "1") {
                val image = rule.onRoot().captureToImage().asAndroidBitmap()
                rule.activity.testArtifact("appearance-${store.read().style.name}.png").outputStream().use {
                    assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        }
    }

    @Test fun oruviaIsFirstAndSelectableInEveryStyle() {
        for (next in listOf("Oruvia UI", "MD3E", "Oruvia UI", "COUI 17")) {
            row("界面样式").performClick()
            val oruvia = menuItem("Oruvia UI").assertIsDisplayed().assertIsEnabled()
            val coui = menuItem("COUI 17").assertIsEnabled()
            val material = menuItem("MD3E").assertIsEnabled()
            assertTrue(oruvia.fetchSemanticsNode().boundsInRoot.top < coui.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(coui.fetchSemanticsNode().boundsInRoot.top < material.fetchSemanticsNode().boundsInRoot.top)
            selectOption(next)
            row("界面样式").assert(hasText(next))
            if (next == "Oruvia UI") {
                rule.onNodeWithText("主题色调").assertDoesNotExist()
                rule.onNodeWithText("自定义主题色").assertDoesNotExist()
                row("主题模式").performClick()
                menuItem("莫奈浅色").assertDoesNotExist()
                selectOption("浅色模式")
            }
        }
    }

    @Test fun oruviaKeepsCouiGlassAndCollapseSettingsSeparate() {
        rule.onNode(hasText("底栏") and hasClickAction()).performScrollTo().performClick()
        selectOption("LiquidGlass")
        choose("底栏自动收起", "收起到左边")
        val original = store.read(UiStyle.COUI)
        choose("界面样式", "Oruvia UI")
        rule.onNode(hasText("底栏") and hasClickAction()).assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.visual_blur)).assertDoesNotExist()
        row("底栏无字").assertIsEnabled().performClick()
        row("底栏自动收起").performClick()
        rule.onNodeWithTag("oruviaDropdownSurface", useUnmergedTree = true).assertIsDisplayed()
        selectOption("收起到右边")
        val flat = store.read()
        assertTrue(flat.hideLabels && flat.barVisible && flat.floatingBar)
        assertTrue(flat.collapse != original.collapse)
        choose("界面样式", "COUI 17")
        row("底栏自动收起").assert(hasText("收起到左边"))
        row("底栏无字").assertIsOff()
        row(rule.activity.getString(R.string.visual_blur)).assertIsDisplayed()
        assertEquals(original, store.read())
        choose("界面样式", "Oruvia UI")
        assertEquals(flat, store.read())
    }

    @Test fun classicIconIsSharedAcrossAllStylesAndSurvivesRecreation() {
        val label = rule.activity.getString(R.string.classic_icon_style)
        row(label).assertIsOff().performClick().assertIsOn()
        choose("界面样式", "MD3E")
        row(label).assertIsOn()
        fixture.recreate()
        row(label).assertIsOn().performClick().assertIsOff()
        choose("界面样式", "COUI 17")
        row(label).assertIsOff()
    }

    @Test fun switchStylesInsideSettingsAndRestoreEachPalette() {
        choose("主题模式", "莫奈浅色")
        choose("主题种子色", "紫色")
        choose("颜色规范", "SPEC_2026")
        row("调色板风格").assertIsEnabled().assert(hasText("CMF"))
        choose("调色板风格", "Vibrant")
        row("调色板风格").assert(hasText("Vibrant"))
        choose("界面样式", "MD3E")
        val spec = row("颜色规范").assert(hasText("SPEC_2026"))
        val palette = row("调色盘").assertIsEnabled().assert(hasText("CMF"))
        assertTrue(palette.fetchSemanticsNode().positionInRoot.y > spec.fetchSemanticsNode().positionInRoot.y)
        choose("调色盘", "Expressive")
        row("调色盘").assert(hasText("Expressive"))
        row("动态取色").assertIsOn().performClick()
        rule.onNodeWithContentDescription("主题颜色 #00BCD4").performClick()
        row("悬浮底栏").assertIsOff().performClick()
        row("显示开关图标").assertIsOff().performClick().assertIsOn()
        rule.waitForIdle()
        fixture.recreate()
        row("显示开关图标").assertIsOn()
        row("悬浮底栏").assertIsOn()
        row("动态取色").assertIsOff()
        rule.onNodeWithContentDescription("主题颜色 #00BCD4").assertIsSelected()
        row("调色盘").assert(hasText("Expressive"))
        choose("界面样式", "COUI 17")
        rule.onNodeWithText("紫色").assertExists()
        rule.onNodeWithText("莫奈浅色").assertExists()
        row("调色板风格").assertIsEnabled().assert(hasText("Vibrant"))
        choose("界面样式", "MD3E")
        row("调色盘").assertIsEnabled().assert(hasText("Expressive"))
        row("动态取色").assertIsOff()
        rule.onNodeWithContentDescription("主题颜色 #00BCD4").assertIsSelected()
    }

    @Test fun materialColorSpecsKeepIndependentPalettesAndOfferAllChoicesIn2026() {
        choose("界面样式", "MD3E")
        choose("颜色规范", "SPEC_2021")
        choose("调色盘", "Rainbow")
        row("调色盘").assert(hasText("Rainbow"))
        choose("颜色规范", "SPEC_2025")
        row("调色盘").assert(hasText("TonalSpot"))
        choose("颜色规范", "SPEC_2021")
        row("调色盘").assert(hasText("Rainbow"))
        choose("颜色规范", "SPEC_2026")
        row("调色盘").assertIsEnabled().assert(hasText("CMF")).performClick()
        val palettes = listOf("TonalSpot", "Neutral", "Vibrant", "Expressive", "Rainbow",
            "FruitSalad", "Monochrome", "Fidelity", "Content", "CMF")
        for (name in palettes) menuItem(name).assertIsEnabled().assertHasClickAction()
        selectOption("Content")
        row("调色盘").assert(hasText("Content"))
        choose("调色盘", "CMF")
        row("调色盘").assert(hasText("CMF"))
    }

    @Test fun couiCornersSurviveStyleChangesAndHiddenBarStaysNavigable() {
        row("更平滑的圆角").assertIsOff().performClick()
        choose("界面样式", "MD3E")
        rule.onNodeWithText("更平滑的圆角").assertDoesNotExist()
        choose("界面样式", "COUI 17")
        row("更平滑的圆角").assertIsOn()
        row("主页滑动切换").assertIsOn().performClick()
        val bar = rule.onNode(hasText("底栏") and hasClickAction())
        bar.performScrollTo().performClick()
        rule.onNodeWithText("LiquidGlass").performClick()
        assertEquals(BarMode.LiquidGlass, store.read().barMode)
        choose("底栏自动收起", "收起到左边")
        bar.performScrollTo().performClick()
        rule.onNodeWithText("普通底栏").performClick()
        assertEquals(BarMode.Standard, store.read().barMode)
        bar.performScrollTo().performClick()
        rule.onNode(hasText("关闭") and isSelectable()).performClick()
        row("主页滑动切换").assertIsOn().assertIsNotEnabled()
        row("底栏无字").assertIsNotEnabled()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("hero").performTouchInput { swipeRight() }
        rule.waitUntil(timeoutMillis = 6500) { store.read().style == UiStyle.MD3E }
    }

    @Test fun couiSwitchStandardBarAndDialogRetainIndependentInput() {
        rule.onNode(hasText("底栏") and hasClickAction()).performScrollTo().performClick()
        rule.onNodeWithText("普通底栏").performClick()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("COUI 17", substring = true).assertIsDisplayed()
        val stars = rule.onNodeWithText("显示星点").scrollAboveBar(rule)
        stars.assertIsOn().performTouchInput { click(Offset(width - 36.dp.toPx(), centerY)) }
        stars.assertIsOff()
        val details = rule.onNodeWithText("组件信息").scrollAboveBar(rule)
        val barTop = rule.onNodeWithText("MD3E").fetchSemanticsNode().boundsInRoot.top
        assertTrue("The standard bar must not intercept the action",
            details.fetchSemanticsNode().boundsInRoot.bottom <= barTop + 1f)
        details.performClick()
        rule.onNodeWithText("关闭").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitUntil(timeoutMillis = 5000) {
            rule.onAllNodesWithText("关闭").fetchSemanticsNodes().isEmpty()
        }
        stars.assertIsOff()
        rule.onNodeWithText("MD3E").performClick()
        rule.waitUntil(timeoutMillis = 5000) { store.read().style == UiStyle.MD3E }
        stars.assertIsOff().performClick().assertIsOn()
    }

    @Test fun subpageSwipeRespectsTheToggleAndReturnsToLiveGlassBar() {
        rule.onNode(hasText("底栏") and hasClickAction()).performScrollTo().performClick()
        rule.onNodeWithText("LiquidGlass").performClick()
        row("附页滑动返回").assertIsOn().performClick()
        val preview = rule.onNodeWithContentDescription(rule.activity.getString(R.string.appearance_preview))
        preview.performScrollTo().performTouchInput { swipeRight() }
        row("附页滑动返回").assertIsOff().performClick()
        preview.performScrollTo().performTouchInput { swipeRight() }
        rule.onNodeWithTag("liquidBottomBarSurface").assertIsDisplayed()
        rule.onNodeWithContentDescription("显示与主题").assertIsDisplayed()
    }

    @Test fun predictiveBackIsSharedAndIndependentOfSubpageSwiping() {
        val label = rule.activity.getString(R.string.predictive_back_gesture)
        val subSwipe = rule.activity.getString(R.string.sub_swipe)
        row(label).assertIsOn().performClick()
        row(subSwipe).assertIsOn()
        choose("界面样式", "MD3E")
        row(label).assertIsOff().performClick()
        row(subSwipe).assertIsOn().performClick()
        choose("界面样式", "COUI 17")
        row(subSwipe).assertIsOff()
        row(label).assertIsOn().assertIsEnabled().performClick()
        row(subSwipe).performClick()
        for (style in UiStyle.entries) {
            val settings = store.read(style)
            check(!settings.predictiveBack && settings.subSwipe)
        }
        // An in-page swipe must still be able to commit the navigation without a preview.
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.appearance_preview))
            .performScrollTo().performTouchInput { swipeRight() }
        rule.onNodeWithContentDescription("显示与主题").assertIsDisplayed()
    }
}
