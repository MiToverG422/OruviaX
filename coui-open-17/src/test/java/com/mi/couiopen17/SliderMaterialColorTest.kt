package com.mi.couiopen17

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class SliderMaterialColorTest {
    @Test fun disabledProgressKeepsTheAccentAndResolvesNightExceptions() {
        val orange = CouiOpen17AccentPreset.Orange
        val yellow = CouiOpen17AccentPreset.Yellow
        assertEquals(Color(0x4DFF7700), disabledSliderProgress(orange.accent(false).primary, false))
        assertEquals(Color(0x66F08222), disabledSliderProgress(orange.accent(true).primary, true))
        assertEquals(Color(0x66E5A100), disabledSliderProgress(yellow.accent(true).primary, true))
        assertEquals(Color(0x4D1A8CFF), disabledSliderProgress(CouiOpen17AccentPreset.Blue.accent(true).primary, true))
    }
}
