package com.mi.oruviax.ui

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PageDensityTest {
    @Test fun couiKeepsSystemMetrics() {
        val system = Density(2.625f, 1.3f)
        assertSame(system, UiStyle.COUI.pageDensity(system))
    }

    @Test fun densityIsRelativeToDisplayAndIndependentOfFontPreference() {
        for (dpi in listOf(320, 420, 560)) {
            for (font in listOf(.85f, 1f, 1.3f, 2f)) {
                val system = Density(dpi / 160f, font)
                val md = UiStyle.MD3E.pageDensity(system)
                assertEquals(dpi * .95f / 160f, md.density, .00001f)
                assertEquals(font, md.fontScale, 0f)
            }
        }
    }
}
