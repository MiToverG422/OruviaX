package com.mi.couiopen17

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class StandardTabLayoutTest {
    @Test fun windowWidthSelectsTheHorizontalLayoutInBothOrientations() {
        for (landscape in listOf(false, true)) {
            val wide = StandardTabLayout.resolve(600.dp, landscape, smallScreen = false, adaptive = true)
            assertEquals(StandardTabLayout.Wide, wide)
            assertEquals(44.dp, wide.inset)
            assertEquals(14.dp, wide.labelSize)
        }
        val portrait = StandardTabLayout.resolve(599.dp, landscape = false, smallScreen = false, adaptive = true)
        assertEquals(StandardTabLayout.Compact, portrait)
        assertEquals(12.dp, portrait.inset)
        val landscape = StandardTabLayout.resolve(599.dp, landscape = true, smallScreen = false, adaptive = true)
        assertEquals(StandardTabLayout.Landscape, landscape)
        assertEquals(44.dp, landscape.inset)
        assertEquals(10.dp, landscape.labelSize)
    }

    @Test fun smallScreensAndPreviewsRemainCompact() {
        assertEquals(StandardTabLayout.Compact,
            StandardTabLayout.resolve(480.dp, landscape = true, smallScreen = true, adaptive = true))
        assertEquals(StandardTabLayout.Compact,
            StandardTabLayout.resolve(840.dp, landscape = true, smallScreen = false, adaptive = false))
    }
}
