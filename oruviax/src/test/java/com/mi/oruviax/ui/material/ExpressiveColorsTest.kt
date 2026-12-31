package com.mi.oruviax.ui.material

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.mi.oruviax.ui.Accent
import com.mi.uifoundation.ThemePalette
import com.mi.uifoundation.color2026.dynamiccolor.ColorSpec.SpecVersion
import com.mi.uifoundation.color2026.hct.Hct
import com.mi.uifoundation.color2026.scheme.SchemeCmf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveColorsTest {
    @Test fun accentRegeneratesSurfacesAndSelectionColorsInBothModes() {
        for (dark in listOf(false, true)) {
            val seed = Accent.Mint.tone
            val expected = SchemeCmf(Hct.fromInt(seed.toArgb()), dark, 0.0)
            val colors = expressiveColors(seed, dark)
            assertEquals(expected.surfaceContainer, colors.surfaceContainer.toArgb())
            assertEquals(expected.surfaceBright, colors.surfaceBright.toArgb())
            assertEquals(expected.onPrimary, colors.onPrimary.toArgb())
            assertEquals(expected.secondaryContainer, colors.secondaryContainer.toArgb())
            val other = expressiveColors(Accent.Violet.tone, dark)
            assertNotEquals(other.secondaryContainer, colors.secondaryContainer)
            assertNotEquals(other.primary, colors.primary)
        }
    }

    @Test fun paletteChoicesKeepTheirRoleVersionAndChangeRealColors() {
        val seed = Color(0xFF7851B9)
        for ((year, count) in mapOf(2021 to 9, 2025 to 4, 2026 to 10)) {
            val palettes = ThemePalette.choices(year)
            assertEquals(count, palettes.size)
            for (dark in listOf(false, true)) {
                val colors = palettes.map { palette ->
                    val scheme = palette.scheme(seed.toArgb(), dark, year)
                    assertEquals(SpecVersion.valueOf("SPEC_$year"), scheme.specVersion)
                    val result = expressiveColors(seed, dark, year, palette)
                    assertEquals(scheme.primary, result.primary.toArgb())
                    assertEquals(scheme.tertiaryContainer, result.tertiaryContainer.toArgb())
                    listOf(result.primary, result.secondary, result.tertiary, result.surfaceContainer,
                        result.primaryContainer, result.secondaryContainer, result.tertiaryContainer)
                }
                assertEquals("$year dark=$dark", count, colors.distinct().size)
            }
        }
    }

    @Test fun bothModesHaveReadableTextOnCardsAndButtons() {
        val seeds = Accent.entries.filter { it != Accent.Default }.map { it.tone } +
            listOf(Color.Black, Color.White, Color(0xff2196f3))
        for (dark in listOf(false, true)) for (seed in seeds) for (palette in ThemePalette.entries) {
            val c = expressiveColors(seed, dark, palette = palette)
            for ((text, surface) in listOf(
                c.onSurface to c.surfaceContainer, c.onSurface to c.surfaceBright,
                c.onPrimary to c.primary, c.onSecondaryContainer to c.secondaryContainer,
            )) {
                val a = text.luminance()
                val b = surface.luminance()
                val contrast = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
                assertTrue("$palette seed=$seed dark=$dark contrast=$contrast", contrast >= 4.5f)
            }
        }
    }
}
