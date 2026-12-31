package com.mi.oruviax

import android.window.SplashScreenView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class MaterialSegmentTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun protectionRowsKeepOneContinuousSequenceOfSegments() {
        // Model the safety group without reading or changing the device's protection settings.
        val automatic = mutableStateOf(false)
        val expanded = mutableStateOf(false)
        val style = UiStyle.MD3E
        val kit = style.kit
        fun row(name: String): Slot = { kit.Item(name, Modifier.testTag(name)) }
        val details: Slot = {
            kit.JoinedRows(listOf<Slot>(row("status"), {
                kit.GroupContent { Box(Modifier.fillMaxWidth().height(48.dp).testTag("detail")) }
            }))
        }
        val records: Slot = {
            kit.ExpandableRow(expanded = expanded.value, header = row("records"), body = details)
        }
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(
                    LocalAppearance provides Appearance(style = style),
                    LocalDensity provides style.pageDensity(LocalDensity.current),
                ) {
                    kit.Theme(false, Accent.Default) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            // A contrasting backdrop exposes a wrapper painting over the gaps.
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(Modifier.fillMaxWidth().background(Color.Black).testTag("group")) {
                                    kit.Group(null, listOf<Slot>(row("manual"), {
                                        kit.ExpandableRow(expanded = automatic.value,
                                            header = row("automatic"), body = records)
                                    }))
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }

        checkSegments("manual", "automatic")
        rule.runOnIdle { automatic.value = true }
        checkSegments("manual", "automatic", "records")
        rule.runOnIdle { expanded.value = true }
        checkSegments("manual", "automatic", "records", "status", "detail")
        rule.runOnIdle { expanded.value = false }
        checkSegments("manual", "automatic", "records")
        rule.runOnIdle { automatic.value = false }
        checkSegments("manual", "automatic")
    }

    private fun checkSegments(vararg names: String) {
        rule.waitForIdle()
        fun node(name: String) = rule.onNodeWithTag(name, useUnmergedTree = true)
        val group = node("group")
        val root = group.fetchSemanticsNode()
        val density = root.layoutInfo.density
        val gap = with(density) { 2.dp.roundToPx() }
        val inset = with(density) { 3.dp.roundToPx() }
        val rows = names.map { node(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        val image = group.captureToImage().toPixelMap()
        fun x(value: Float) = (value - root.boundsInRoot.left).roundToInt()
        fun y(value: Float) = (value - root.boundsInRoot.top).roundToInt()
        val left = x(rows.first().left)
        val right = x(rows.first().right) - 1
        for ((i, row) in rows.withIndex()) {
            val name = names[i]
            assertEquals("$name left edge", left, x(row.left))
            assertEquals("$name right edge", right, x(row.right) - 1)
            val top = y(row.top)
            val bottom = y(row.bottom) - 1
            // At 3 dp from both edges the 16 dp outer corner shows the backdrop,
            // while the 4 dp inner corner is already fully inside the card.
            for (edge in listOf(left + inset, right - inset)) {
                assertEquals("$name top corner", i == 0, image[edge, top + inset].red < .5f)
                assertEquals("$name bottom corner", i == rows.lastIndex, image[edge, bottom - inset].red < .5f)
            }
            if (i == 0) continue
            val previous = y(rows[i - 1].bottom)
            assertEquals("Gap above $name", gap, top - previous)
            for (sample in listOf(left + inset, image.width / 2, right - inset)) {
                assertTrue("Opaque gap above $name at x=$sample", image[sample, previous + gap / 2].red < .1f)
            }
        }
    }
}
