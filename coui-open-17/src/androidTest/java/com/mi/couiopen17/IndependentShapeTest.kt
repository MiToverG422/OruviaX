package com.mi.couiopen17

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.uifoundation.SmoothCornerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class IndependentShapeTest {
    @Test fun pressedCardsAndPageCornersStayInsideTheBox() {
        val density = Density(1f)
        val capsuleLimit = 2f * 20f * 1.2819f
        for (height in listOf(2f, 40f, 51.27f, capsuleLimit, 51.28f, 53f, 56f, 64f, 120f)) {
            val size = Size(240f, height)
            for (leftOnly in listOf(true, false)) {
                val shape = SmoothCornerShape(20.dp, leftOnly = leftOnly, blendToCircle = true)
                val result = shape.createOutline(size, LayoutDirection.Rtl, density)
                if (height <= capsuleLimit && !leftOnly) {
                    val round = (result as Outline.Rounded).roundRect
                    assertEquals(height / 2, round.topLeftCornerRadius.x, .001f)
                    continue
                }
                val outline = (result as Outline.Generic).path.asAndroidPath()
                val samples = outline.approximate(.03f)
                var topRight = false
                var bottomRight = false
                for (i in samples.indices step 3) {
                    val x = samples[i+1]
                    val y = samples[i+2]
                    assertTrue(x in -.01f..240.01f && y in -.01f..(height + .01f))
                    if (abs(x - size.width) < .001f) {
                        if (y == 0f) topRight = true
                        if (y == height) bottomRight = true
                    }
                }
                assertEquals(leftOnly, topRight)
                assertEquals(leftOnly, bottomRight)
            }
        }
    }

    @Test fun customSymbolsAreVisibleAndOnlyTheBackArrowMirrors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icons = listOf(R.drawable.coui_open_17_back,
            R.drawable.coui_open_17_folder, R.drawable.coui_open_17_theme)
        for (id in icons) {
            val icon = requireNotNull(context.getDrawable(id)).mutate()
            assertEquals(id == R.drawable.coui_open_17_back, icon.isAutoMirrored)
            icon.setBounds(0, 0, 96, 96)
            val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            for (direction in listOf(View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL)) {
                bitmap.eraseColor(0)
                icon.layoutDirection = direction
                icon.draw(canvas)
                var count = 0
                var start = 0
                var end = 0
                for (y in 0..95) for (x in 0..95) {
                    if ((bitmap.getPixel(x, y) ushr 24) < 128) continue
                    count++
                    if (x < 48) start++ else end++
                    assertTrue(x in 1..94 && y in 1..94)
                }
                assertTrue(count in 250..4000)
                if (id == R.drawable.coui_open_17_back) {
                    assertEquals(direction == View.LAYOUT_DIRECTION_LTR, start > end)
                }
            }
        }
    }
}
