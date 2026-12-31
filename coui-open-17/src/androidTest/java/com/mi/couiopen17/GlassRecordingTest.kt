package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlassRecordingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun pagerAndGlassShareOneChildTraversalAndReleaseTheCorrectPage() {
        val attached = mutableStateOf(true)
        val secondPage = mutableStateOf(false)
        val drawRecorded = mutableStateOf(false)
        var recordings = 0
        var traversals = 0
        lateinit var a: LayerBackdrop
        lateinit var b: LayerBackdrop

        rule.setContent {
            a = rememberLayerBackdrop { recordings++; drawContent() }
            b = rememberLayerBackdrop { recordings++; drawContent() }
            val current = if (secondPage.value) b else a
            Box(Modifier.size(96.dp)) {
                if (attached.value) {
                    Box(Modifier.matchParentSize().layerBackdrop(current, drawRecorded.value).drawBehind {
                        traversals++
                        drawRect(Color.Blue)
                    })
                }
                Box(Modifier.size(40.dp).textureBlur(current, RectangleShape, 10f))
            }
        }

        fun verifyPage(expected: LayerBackdrop, other: LayerBackdrop) {
            assertTrue(expected.source?.isAttached == true)
            assertNull(other.source)
            assertTrue(recordings > 0)
            assertEquals(recordings, traversals)
        }

        rule.runOnIdle {
            verifyPage(a, b)
            secondPage.value = true
        }
        rule.runOnIdle {
            verifyPage(b, a)
            drawRecorded.value = true
        }
        rule.runOnIdle {
            verifyPage(b, a)
            attached.value = false
        }
        rule.runOnIdle {
            assertNull(a.source)
            assertNull(b.source)
            secondPage.value = false
            attached.value = true
        }
        rule.runOnIdle { verifyPage(a, b) }
    }
}
