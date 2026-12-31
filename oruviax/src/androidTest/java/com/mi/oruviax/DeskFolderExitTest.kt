package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.DeskEditor
import com.mi.oruviax.ui.DeskFolderMotion
import com.mi.oruviax.ui.DeskOpenFolder
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.Palette
import com.mi.oruviax.ui.rememberDeskFolderPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskFolderExitTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val editor = DeskEditor(listOf("Display", "Update"), null, mutableStateOf(null)).apply {
        commit(layout.merge(listOf("Update"), "Display"))
        openFolder(layout.items.single().id)
    }
    private val folder = editor.layout.items.single()
    private lateinit var motion: DeskFolderMotion

    private fun dragOut() {
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(
                    LocalPalette provides Palette(Color.Blue, Color.White, Color.Gray, Color.Black,
                        RoundedCornerShape(16.dp), Color.White),
                ) {
                    val panel = rememberDeskFolderPanel(editor)
                    if (panel != null) {
                        val timeline = remember(panel.id) { DeskFolderMotion().also { motion = it } }
                        DeskOpenFolder(panel, Modifier.fillMaxSize(), editing = false,
                            desk = editor, motion = timeline, onDismiss = { editor.folder = null },
                            onRename = {}, onBounds = { editor.folderBounds = it },
                        ) { _, size -> Box(size) }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            editor.exitingFolder = folder
            editor.folder = null
        }
        rule.mainClock.advanceTimeBy(96)
        rule.runOnUiThread {
            assertNull(editor.activeFolder)
            assertEquals(folder, editor.exitingFolder)
            assertTrue(motion.detached)
            assertTrue(motion.scale.value > 0f && motion.scale.value < 1f)
            assertTrue(motion.workspace.value > motion.scale.value)
        }
    }

    @Test fun releasingLastChildKeepsPanelUntilBlurReturns() {
        try {
            dragOut()
            rule.runOnUiThread { editor.commit(editor.layout.dissolve(folder.id)) }
            rule.mainClock.advanceTimeBy(360)
            rule.runOnUiThread {
                assertEquals(0f, motion.scale.value, .001f)
                assertTrue(motion.workspace.value > 0f)
            }
            rule.mainClock.advanceTimeBy(800)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithTag("folderPanel", useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle { assertNull(editor.exitingFolder) }
    }

    @Test fun cancellingDuringExitDoesNotDismissTheRestoredFolder() {
        try {
            dragOut()
            rule.runOnUiThread { editor.folder = folder.id }
            rule.mainClock.advanceTimeBy(1300)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithTag("folderPanel", useUnmergedTree = true).assertExists()
        rule.runOnIdle {
            assertNull(editor.exitingFolder)
            assertEquals(folder, editor.activeFolder)
            assertEquals(1f, motion.workspace.value, .001f)
            assertEquals(1f, motion.fade.value, .001f)
        }
    }
}
