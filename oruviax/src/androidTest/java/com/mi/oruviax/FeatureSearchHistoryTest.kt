package com.mi.oruviax

import android.graphics.Bitmap
import android.view.View
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.update.UpdateSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeatureSearchHistoryTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val deskFile = "test_search_history_desk"
    private val appearanceFile = "test_search_history_appearance"
    private val catalogue = FeatureTile.previews.map { it.name }
    private val shortcuts = FeatureTile.shortcuts.map { it.name }
    // Neither saved arrangement can be mistaken for a fresh, default layout.
    private val preview = DeskLayout.initial(4, catalogue.take(1) + catalogue.drop(1).reversed())
    private val original = DeskLayout(4, listOf(DeskItem("folder:1", 0, 0, 2, 2, members = shortcuts)))
    private lateinit var storage: DeskStorage

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
    private fun field() = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    private fun cancel() = rule.onNodeWithText(rule.activity.getString(android.R.string.cancel), useUnmergedTree = true)
    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private fun title(feature: ONextBoxFeature) = rule.activity.getString(feature.title)
    private fun bounds(tag: String) = node(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    @Before fun prepare() {
        val activity = rule.activity
        cleanup()
        DeskStorage(activity, deskFile).save(original)
        storage = DeskStorage(activity, deskFile, preview = true)
        storage.save(preview)
    }

    private fun openSearch() {
        val activity = rule.activity
        val updates by activity.viewModels<UpdateSession>()
        val store = AppearanceStore(activity.getSharedPreferences(appearanceFile, 0))
        rule.runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalDeskStorage provides storage) {
                    OruviaX(activity.window, updates, store)
                }
            }
        }
        rule.onNodeWithContentDescription(activity.getString(R.string.tab_features)).performClick()
        node("deskPlate-Desktop").assertIsDisplayed()
        field().performClick()
        assertEmptyEditor()
    }

    @After fun cleanup() {
        rule.activity.deleteSharedPreferences(deskFile)
        rule.activity.deleteSharedPreferences(appearanceFile)
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("historyShots") != "1") return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        rule.activity.testArtifact("search-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun assertEmptyEditor() {
        field().assertIsDisplayed().assertTextEquals("")
        cancel().assertIsDisplayed()
        node("standardBottomBarSurface").assertIsDisplayed()
        node("deskStyleButton").assertDoesNotExist()
        rule.onAllNodes(SemanticsMatcher("catalogue entry or result") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("mainFeature-") == true
        }, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText(rule.activity.getString(R.string.feature_search_empty)).assertDoesNotExist()
    }

    private fun assertNoHistory() {
        node("featureSearchHistory").assertDoesNotExist()
        node("featureHistoryTitle").assertDoesNotExist()
        node("featureHistoryClear").assertDoesNotExist()
        node("featureHistoryChip-0").assertDoesNotExist()
        node("featureHistoryExpand").assertDoesNotExist()
        node("featureHistoryRemove").assertDoesNotExist()
    }

    private fun chip(index: Int, value: String) = node("featureHistoryChip-$index")
        .assertIsDisplayed().assert(hasText(value) or hasAnyDescendant(hasText(value)))

    private fun clearInput() {
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.feature_clear), useUnmergedTree = true)
            .performTouchInput { click() }
        assertEmptyEditor()
    }

    @Test fun freshSearchIsBlankAndTypingAloneDoesNotCreateHistory() {
        openSearch()
        assertNoHistory()
        field().performTextInput(title(ONextBoxFeature.Camera))
        node("mainFeature-Camera").assertIsDisplayed()
        clearInput()
        assertNoHistory()
        cancel().performTouchInput { click() }
        node("deskStyleButton").assertIsDisplayed()
        node("deskPlate-Desktop").assertIsDisplayed()
    }

    @Test fun folderAnimationSearchOpensIconSettingsAndKeepsTheQuery() {
        val setting = rule.activity.getString(R.string.launcher_folder_dissolve)
        openSearch()
        field().performTextInput(setting)
        val result = node("mainFeature-Desktop")
        result.assertIsDisplayed().assert(hasAnyDescendant(hasText(setting)))
        result.performTouchInput { click() }
        rule.onNodeWithText(rule.activity.getString(R.string.desktop_category_icons)).assertIsDisplayed()
        rule.onNodeWithText(setting).performScrollTo().assertIsDisplayed()
        back()
        field().assertTextEquals(setting)
        result.assertIsDisplayed()
        assertEquals(listOf(setting), savedHistory())
    }

    @Test fun submissionAndResultClickSurviveReturnAndAnyInputHidesHistory() {
        val camera = title(ONextBoxFeature.Camera)
        val desktop = title(ONextBoxFeature.Desktop)
        openSearch()
        field().performTextInput(camera)
        field().performImeAction()
        // C17 keeps even a single result on screen until it is explicitly selected.
        node("featurePreview-Camera").assertDoesNotExist()
        assertEquals(listOf(camera), savedHistory())
        field().assertTextEquals(camera)
        node("mainFeature-Camera").assertIsDisplayed()
        assertNoHistory()
        capture("results")
        field().performClick()
        clearInput()
        chip(0, camera)
        for (text in listOf(" ", "?", "x", desktop)) {
            field().performTextReplacement(text)
            field().assertTextEquals(text)
            assertNoHistory()
            if (text == "?") rule.onNodeWithText(rule.activity.getString(R.string.feature_search_empty)).assertIsDisplayed()
        }
        node("mainFeature-Desktop").performTouchInput { click() }
        node("featurePreview-Desktop").assertIsDisplayed()
        back()
        field().assertTextEquals(desktop)
        assertNoHistory()
        // The result page has dropped keyboard focus. Clear should still show the history.
        clearInput()
        chip(0, desktop)
        assertEquals(listOf(desktop, camera), savedHistory())
        chip(1, camera).performTouchInput { click() }
        field().assertTextEquals(camera)
        assertNoHistory()
        node("mainFeature-Camera").assertIsDisplayed()
        node("featurePreview-Camera").assertDoesNotExist()
    }

    private fun savedHistory() = DeskStorage(rule.activity, deskFile, preview = true).searchHistory

    @Test fun longUnmatchedSubmissionRecallsTheFullWordAndCanDeleteTheLastChip() {
        val term = "12345678901234567890"
        openSearch()
        field().performTextInput(term)
        field().performImeAction()
        assertNoHistory()
        assertEquals(listOf(term), savedHistory())
        clearInput()
        chip(0, "1234567890123...").performTouchInput { click() }
        field().assertTextEquals(term)
        assertNoHistory()
        clearInput()
        node("featureHistoryChip-0").performTouchInput { longClick() }
        node("featureHistoryRemove").performTouchInput { click() }
        assertEmptyEditor()
        assertNoHistory()
        assertTrue(savedHistory().isEmpty())
    }

    @Test fun savedHistoryStartsCollapsedAndExpandsBeyondTwoRows() {
        val terms = listOf(
            ONextBoxFeature.Desktop, ONextBoxFeature.Camera, ONextBoxFeature.Settings,
            ONextBoxFeature.SoftwareUpdate, ONextBoxFeature.Battery, ONextBoxFeature.FileManager,
            ONextBoxFeature.SystemUi, ONextBoxFeature.Gallery, ONextBoxFeature.SecurityPermission,
            ONextBoxFeature.GameAssistant, ONextBoxFeature.TrafficManagement, ONextBoxFeature.PhoneManager,
            ONextBoxFeature.ThemeStore, ONextBoxFeature.Browser, ONextBoxFeature.OShare,
        ).map(::title)
        terms.asReversed().forEach(storage::recordSearch)
        storage = DeskStorage(rule.activity, deskFile, preview = true)
        openSearch()
        chip(0, terms.first())
        checkSpacing()
        assertEquals(2, chipRows())
        node("featureHistoryExpand").assertIsDisplayed().performTouchInput { click() }
        assertTrue("Expanding should reveal another row", chipRows() > 2)
        capture("history-expanded")
        node("featureHistoryCollapse").assertIsDisplayed().performTouchInput { click() }
        assertEquals(2, chipRows())
        node("featureHistoryExpand").assertIsDisplayed()
        capture("history")
    }

    @Test fun collapsingFromFortyEntriesReturnsToTheHeader() {
        repeat(40) { storage.recordSearch("history-item-$it") }
        openSearch()
        val top = bounds("featureHistoryTitle").top
        node("featureHistoryExpand").performTouchInput { click() }
        node("featureHistoryCollapse").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        assertEquals(2, chipRows())
        assertEquals(top, bounds("featureHistoryTitle").top, 1f)
        assertEquals(40, savedHistory().size)
    }

    @Test fun quickEditsReverseThePanelFadeWithoutLeavingStaleResults() {
        val camera = title(ONextBoxFeature.Camera)
        storage.recordSearch(camera)
        openSearch()
        rule.mainClock.autoAdvance = false
        try {
            repeat(2) {
                for (text in listOf(camera, "?", "", camera, "")) {
                    field().performTextReplacement(text)
                    rule.mainClock.advanceTimeBy(48)
                }
            }
            rule.mainClock.advanceTimeBy(500)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        assertEmptyEditor()
        chip(0, camera).performTouchInput { click() }
        node("mainFeature-Camera").assertIsDisplayed()
        assertNoHistory()
    }

    @Test fun longPressKeepsTheLabelVisibleThroughoutBothDirections() {
        val term = "系统桌面"
        storage.recordSearch(term)
        openSearch()
        val target = chip(0, term)
        val label = rule.onNode(hasText(term) and hasAnyAncestor(hasTestTag("featureHistoryChip-0")),
            useUnmergedTree = true)
        fun checkLabel() {
            val layouts = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
            val layout = layouts.single()
            assertTrue("History label ellipsized at ${rule.mainClock.currentTime} ms, width=${layout.size.width}",
                !layout.isLineEllipsized(0))
        }
        checkLabel()
        rule.mainClock.autoAdvance = false
        try {
            // Include an interrupted open and close, as well as both complete transitions.
            for (frames in listOf(5, 4, 34, 34)) {
                target.performSemanticsAction(SemanticsActions.OnLongClick)
                repeat(frames) {
                    rule.mainClock.advanceTimeByFrame()
                    checkLabel()
                }
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("featureHistoryRemove").assertDoesNotExist()
        assertEquals(listOf(term), savedHistory())
    }

    @Test fun longPressDeletesOneAndClearPreservesBothLayouts() {
        val camera = title(ONextBoxFeature.Camera)
        val desktop = title(ONextBoxFeature.Desktop)
        storage.recordSearch(camera)
        storage.recordSearch(desktop)
        openSearch()
        chip(0, desktop).performTouchInput { longClick() }
        node("featureHistoryRemove").assertIsDisplayed().performTouchInput { click() }
        assertEmptyEditor()
        chip(0, camera)
        node("featureHistoryChip-1").assertDoesNotExist()
        assertEquals(listOf(camera), savedHistory())
        clearHistory()
        assertTrue(savedHistory().isEmpty())
        capture("empty")
        cancel().performTouchInput { click() }
        node("deskPlate-Desktop").assertIsDisplayed()
        field().performClick()
        assertEmptyEditor()
        assertNoHistory()
    }

    private fun chipRows(): Int = rule.onAllNodes(SemanticsMatcher("history chips") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("featureHistoryChip-") == true
    }, useUnmergedTree = true).fetchSemanticsNodes()
        .filter { it.layoutInfo.isPlaced && !it.boundsInRoot.isEmpty }
        .map { it.positionInRoot.y }.distinct().size

    private fun checkSpacing() {
        val panel = bounds("featureSearchHistory")
        val title = bounds("featureHistoryTitle")
        val clear = bounds("featureHistoryClear")
        val first = bounds("featureHistoryChip-0")
        val rtl = rule.activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        fun distance(name: String, dp: Int, px: Float) =
            assertEquals(name, with(rule.density) { dp.dp.toPx() }, px, 1.5f)
        distance("Title inset", 24, if (rtl) panel.right - title.right else title.left - panel.left)
        distance("Title row", 32, title.height)
        distance("Clear icon width", 18, clear.width)
        distance("Clear icon height", 18, clear.height)
        distance("Clear icon inset", 20, if (rtl) clear.left - panel.left else panel.right - clear.right)
        distance("Gap below title", 12, first.top - title.bottom)
    }

    private fun clearHistory() {
        val icon = bounds("featureHistoryClear")
        // Tap just outside the 18 dp glyph, inside the enlarged touch target.
        val offset = with(rule.density) { 12.dp.toPx() }
        rule.onRoot().performTouchInput { click(icon.center + Offset(0f, offset)) }
        assertEmptyEditor()
        assertNoHistory()
        val activity = rule.activity
        assertEquals(preview, DeskStorage(activity, deskFile, preview = true).load(4, catalogue))
        assertEquals(original, DeskStorage(activity, deskFile).load(4, shortcuts))
    }
}
