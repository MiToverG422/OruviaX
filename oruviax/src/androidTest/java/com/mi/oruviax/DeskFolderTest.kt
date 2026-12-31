package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.DeskDepth
import com.mi.oruviax.ui.DeskDrag
import com.mi.oruviax.ui.DeskEditor
import com.mi.oruviax.ui.DeskFolderPreview
import com.mi.oruviax.ui.DeskFolderMotion
import com.mi.oruviax.ui.DeskItem
import com.mi.oruviax.ui.DeskOpenFolder
import com.mi.oruviax.ui.DeskStyle
import com.mi.oruviax.ui.LocalDeskDepth
import com.mi.oruviax.ui.LocalDeskStyle
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** These tests use a private composition. No saved grid, network or live navigation. */
@RunWith(AndroidJUnit4::class)
class DeskFolderTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val item = mutableStateOf(DeskItem("folder:1", 0, 0,
        members = listOf("Display", "Update", "AppSettings"), title = "Tools"))
    private val editing = mutableStateOf(false)
    private val dragging = mutableStateOf(false)
    private val renameOnOpen = mutableStateOf(false)
    private val style = mutableStateOf(DeskStyle())
    private val open = mutableStateOf(false)
    private val launches = mutableListOf<String>()
    private val names = mutableListOf<String>()
    private var bounds = Rect.Zero
    private var dismissals = 0
    private lateinit var motion: DeskFolderMotion

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
    private fun preview(name: String) = node("folderPreview-$name").fetchSemanticsNode().boundsInRoot

    @Composable
    private fun StubIcon(name: String, modifier: Modifier) {
        Box(modifier.testTag("live-$name").background(Color.Blue).clickable { launches += name })
    }

    private fun show(compact: Boolean = false, desk: DeskEditor? = null) {
        val depth = desk?.let { DeskDepth().apply { editor = it } }
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(
                    LocalPalette provides Palette(Color.Blue, Color.White, Color.Gray, Color.Black,
                        RoundedCornerShape(16.dp), Color.White),
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalDeskStyle provides style.value,
                    LocalDeskDepth provides depth,
                ) {
                    val folder = item.value
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (!open.value) {
                            DeskFolderPreview(folder, Modifier.testTag("preview").size(
                                if (folder.w == 1) 54.dp else 140.dp,
                                if (folder.h == 1) 54.dp else 158.dp,
                            ), editing.value, onOpen = { open.value = true },
                                onSlot = if (desk == null) null else { id, slot -> desk.previewChildren[id] = slot }
                            ) { id, modifier ->
                                StubIcon(id, modifier)
                            }
                            if (desk?.drag != null) {
                                DeskFolderPreview(folder, Modifier.size(140.dp, 158.dp).testTag("carried"),
                                    editing = true, onOpen = null) { _, _ -> }
                            }
                        } else {
                            val timeline = remember(folder.id) { DeskFolderMotion().also { motion = it } }
                            DeskOpenFolder(
                                folder, if (compact) Modifier.size(260.dp, 220.dp) else Modifier.fillMaxSize(),
                                editing = editing.value, onDismiss = { dismissals++; open.value = false },
                                onRename = { names += it; item.value = item.value.copy(title = it) },
                                onBounds = { bounds = it }, sourceBounds = Rect(60f, 320f, 240f, 500f),
                                motion = timeline, dragging = dragging.value, renameOnOpen = renameOnOpen.value,
                            ) { id, modifier -> StubIcon(id, modifier) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun smallPreviewOpensTheFolderAndOutsideTapClosesAfterTheReturnAnimation() {
        show()
        node("live-Display").assertDoesNotExist()
        node("preview").performTouchInput { click() }
        node("folderPanel").assertIsDisplayed()
        assertTrue(bounds.contains(node("folderItem-Display").fetchSemanticsNode().boundsInRoot.center))
        node("live-Update").performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("Update"), launches) }
        rule.mainClock.autoAdvance = false
        try {
            rule.onRoot().performTouchInput { click(Offset(4f, center.y)) }
            rule.mainClock.advanceTimeBy(32)
            node("folderPanel").assertExists()
            rule.mainClock.advanceTimeBy(1200)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("preview").assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test fun clearNameHasNoPressedEffectAndKeepsEditorFocus() {
        open.value = true
        show()
        node("folderTitle").performClick()
        val field = node("folderRename").assertIsFocused()
        field.performTextReplacement("Draft")
        val clear = node("folderClear").assertHasClickAction()
            .assertContentDescriptionEquals(rule.activity.getString(R.string.feature_clear))
        val before = clear.captureToImage().asAndroidBitmap()
        clear.performTouchInput { down(center) }
        try {
            rule.mainClock.advanceTimeBy(180)
            field.assertTextEquals("Draft")
            assertTrue("Clear button changed on press", before.sameAs(clear.captureToImage().asAndroidBitmap()))
        } finally {
            clear.performTouchInput { up() }
        }
        field.assertTextEquals("").assertIsFocused()
        rule.runOnIdle { assertTrue(names.isEmpty()) }
    }

    @Test fun renameWhileEditingCommitsOnceAndKeepsTheOldNameWhenCleared() {
        open.value = true
        editing.value = true
        show()
        fun edit(name: String) {
            node("folderTitle").performClick()
            node("folderRename").performTextReplacement(name)
        }
        edit("  日用  ")
        node("folderRename").performImeAction()
        rule.onNodeWithText("日用").assertIsDisplayed()
        edit("   ")
        node("folderRename").performImeAction()
        rule.onNodeWithText("日用").assertIsDisplayed()
        edit("discard")
        node("folderClear").performClick()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("日用").assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf("日用"), names) }
        edit("出行")
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("出行").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf("日用", "出行"), names)
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        node("preview").assertIsDisplayed()
    }

    @Test fun extendedPreviewsRespectTheirAxesAndChangeTheFirstTileOnlyForHighlight() {
        item.value = item.value.copy(w = 2)
        show()
        assertTrue(preview("Display").right <= preview("Update").left)
        node("live-Display").performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(listOf("Display"), launches)
            item.value = item.value.copy(w = 1, h = 2)
        }
        assertTrue(preview("Display").bottom <= preview("Update").top)
        rule.runOnIdle { item.value = item.value.copy(w = 2) }
        val nine = preview("Display")
        assertTrue(preview("Update").right <= preview("AppSettings").left)
        rule.runOnIdle { item.value = item.value.copy(style = 1) }
        assertTrue(preview("Display").width > nine.width)
        assertTrue(preview("Display").bottom <= preview("AppSettings").top)
        rule.runOnIdle { item.value = item.value.copy(style = 2) }
        assertTrue(preview("Display").width > preview("Update").width * 1.8f)
        assertTrue(preview("Display").right <= preview("Update").left)
    }

    @Test fun fourGridOverflowCanSwipeToTheNextPageAndLaunchTheStackedItem() {
        item.value = item.value.copy(w = 2, h = 2, style = 1, members = item.value.members + listOf("A", "B"))
        show()
        node("live-Display").assertIsDisplayed()
        node("preview").performTouchInput { swipeLeft() }
        node("live-A").assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(listOf("A"), launches)
            assertTrue(!open.value)
        }
    }

    @Test fun movingAnOverflowFolderKeepsTheVisiblePage() {
        val folder = item.value.copy(w = 2, h = 2, style = 1,
            members = listOf("A", "B", "C", "Display", "Update"))
        item.value = folder
        val desk = DeskEditor(folder.members, null, mutableStateOf(null))
        show(desk = desk)
        node("preview").performTouchInput { swipeLeft() }
        node("live-Display").assertIsDisplayed()
        rule.runOnIdle { desk.drag = DeskDrag(listOf(folder), listOf(Rect.Zero), Offset.Zero, null) }
        val carried = hasAnyAncestor(hasTestTag("carried"))
        rule.onNode(carried and hasTestTag("folderPreview-Display"), true).assertIsDisplayed()
        rule.onNode(carried and hasTestTag("folderPreview-A"), true).assertDoesNotExist()
        rule.runOnIdle { desk.drag = null }
        node("live-Display").assertIsDisplayed()
    }

    @Test fun changingBigFolderStyleReturnsToFirstPageBeforeReflow() {
        item.value = item.value.copy(w = 2, h = 2, style = 1,
            members = item.value.members + ('A'..'J').map { it.toString() })
        show()
        node("preview").performTouchInput { swipeLeft() }
        node("live-A").assertIsDisplayed()
        rule.runOnIdle { item.value = item.value.copy(style = 2) }
        node("live-Display").assertIsDisplayed()
        assertTrue(preview("Display").width > preview("Update").width * 1.8f)
        node("live-Update").performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("Update"), launches) }
    }

    @Test fun compactOpenFolderPagesWithoutLosingOrDuplicatingChildren() {
        open.value = true
        show(compact = true)
        node("folderItem-Display").assertIsDisplayed().performTouchInput { swipeLeft(endX = 0f) }
        node("folderItem-AppSettings").assertIsDisplayed()
        node("live-AppSettings").performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("AppSettings"), launches) }
    }

    @Test fun movingAcrossSlotsKeepsTheOriginalChildAsTheLaunchTarget() {
        open.value = true
        show()
        val oldTarget = node("live-AppSettings").fetchSemanticsNode().boundsInRoot.center
        rule.runOnIdle { item.value = item.value.copy(members = item.value.members.reversed()) }
        val newTarget = node("live-Display").fetchSemanticsNode().boundsInRoot.center
        assertTrue((newTarget - oldTarget).getDistance() < 1f)
        rule.onRoot().performTouchInput { click(oldTarget) }
        rule.runOnIdle { assertEquals(listOf("Display"), launches) }
    }

    @Test fun openFolderUsesLiveIconAndLabelSettingsWithoutHidingTheTitle() {
        open.value = true
        show()
        val icon = node("live-Display")
        val label = node("folderLabel-Display")
        fun labelSize(): Float {
            val layouts = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
            return layouts.single().layoutInput.style.fontSize.value
        }
        val before = labelSize()
        val initialWidth = icon.fetchSemanticsNode().boundsInRoot.width
        rule.runOnIdle { style.value = DeskStyle(iconSize = 0, fontIndex = 4) }
        assertEquals(initialWidth * 40 / 56, icon.fetchSemanticsNode().boundsInRoot.width, 1f)
        assertTrue(labelSize() > before)
        rule.runOnIdle { style.value = style.value.copy(hideLabels = true) }
        label.assertDoesNotExist()
        node("folderTitle").assertIsDisplayed()
        icon.performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("Display"), launches) }
    }

    @Test fun dragOutlineAndKeyboardFollowTheActiveInteraction() {
        open.value = true
        show()
        node("folderDropOutline").assertDoesNotExist()
        rule.runOnIdle { dragging.value = true }
        node("folderDropOutline").assertIsDisplayed()
        rule.runOnIdle { dragging.value = false }
        node("folderDropOutline").assertDoesNotExist()
        node("folderTitle").performClick()
        node("folderRename").performTextReplacement("收纳")
        node("live-Update").performTouchInput { click() }
        node("folderRename").assertDoesNotExist()
        node("folderPanel").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf("收纳"), names)
            assertTrue(launches.isEmpty())
        }
    }

    @Test fun menuRenameConsumesItsInitialRequestOnlyOnce() {
        open.value = true
        renameOnOpen.value = true
        show()
        node("folderRename").assertIsFocused().performTextReplacement("工具箱")
        node("folderRename").performImeAction()
        rule.onNodeWithText("工具箱").assertIsDisplayed()
        rule.runOnIdle { style.value = style.value.copy(hideLabels = true) }
        node("folderRename").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("工具箱"), names) }
    }

    @Test fun interruptedOpeningDrivesBlurAndScaleBackToRestBeforeDismissal() {
        show()
        rule.mainClock.autoAdvance = false
        try {
            node("preview").performClick()
            rule.mainClock.advanceTimeBy(96)
            rule.runOnUiThread {
                assertTrue(motion.workspace.value > 0f)
                assertTrue(motion.scale.value > motion.workspace.value)
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            rule.mainClock.advanceTimeBy(100)
            rule.runOnUiThread {
                assertTrue(motion.closing)
                assertTrue(motion.workspace.value > 0f)
            }
            rule.mainClock.advanceTimeBy(1200)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("preview").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(1, dismissals)
            assertEquals(0f, motion.scale.value, 0f)
            assertEquals(0f, motion.workspace.value, 0f)
        }
    }
}
