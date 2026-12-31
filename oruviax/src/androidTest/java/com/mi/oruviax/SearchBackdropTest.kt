package com.mi.oruviax

import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17Effects
import com.mi.couiopen17.CouiOpen17SearchBar
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.FeaturePageLayers
import com.mi.oruviax.ui.UiStyle
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Read only the synthetic layer. No screenshots or system effect settings are needed. */
@RunWith(AndroidJUnit4::class)
class SearchBackdropTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun bothCapsulesSampleTheChangingBackgroundWithoutReadingTheEditor() {
        val dark = mutableStateOf(true)
        val blur = mutableStateOf(true)
        val color = mutableStateOf(Color.Black)
        val field = TextFieldState()
        lateinit var sample: GraphicsLayer
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    CouiOpen17Theme(dark.value, effects = CouiOpen17Effects(backgroundBlur = blur.value)) {
                        sample = rememberGraphicsLayer()
                        val size = Modifier.fillMaxWidth().height(52.dp)
                        FeaturePageLayers(UiStyle.COUI, size.drawWithContent {
                            sample.record { this@drawWithContent.drawContent() }
                            drawLayer(sample)
                        }, background = {
                            Box(size.drawBehind { drawRect(color.value) })
                        }) {
                            CouiOpen17SearchBar(field, "", "Clear", homeScroll = rememberCouiOpen17PageScroll())
                        }
                    }
                }
            }
        }
        // Eight-bit sRGB output of the .301 MIRROR + first tint + second tint chain.
        fun verify(input: Color, expected: Int) {
            rule.runOnIdle { color.value = input }
            rule.waitForIdle()
            val image = runBlocking { sample.toImageBitmap() }.toPixelMap()
            val delta = with(rule.density) { 26.dp.roundToPx() }
            val points = if (field.text.isEmpty()) listOf(image.width / 2)
                else listOf(image.width / 2, image.width - delta)
            for (x in points) {
                val actual = image[x, image.height / 2].toArgb()
                Log.i("SearchBackdrop", "dark=${dark.value} blur=${blur.value} x=$x in=${input.toArgb().toUInt().toString(16)} out=${actual.toUInt().toString(16)}")
                for (shift in intArrayOf(0, 8, 16, 24)) {
                    check(abs((actual ushr shift and 255) - (expected ushr shift and 255)) <= 2) {
                        "x=$x expected ${expected.toUInt().toString(16)}, got ${actual.toUInt().toString(16)}"
                    }
                }
            }
        }
        val green = Color(0xff669967)
        verify(Color.Black, 0xff1e1e1e.toInt())
        verify(green, 0xff333d33.toInt())
        rule.runOnIdle { field.setTextAndPlaceCursorAtEnd("q") }
        verify(Color.White, 0xff515151.toInt())
        verify(green, 0xff333d33.toInt())
        rule.runOnIdle { blur.value = false }
        verify(green, 0xff1e1e1e.toInt())
        rule.runOnIdle { dark.value = false }
        verify(green, 0xfffafafa.toInt())
        rule.runOnIdle { blur.value = true }
        verify(green, 0xffb7dcb8.toInt())
        rule.runOnIdle { field.clearText() }
        verify(Color(0xfff0f1f2), 0xfff6f6f7.toInt())
    }
}
