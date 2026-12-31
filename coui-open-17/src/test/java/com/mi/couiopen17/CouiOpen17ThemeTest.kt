package com.mi.couiopen17

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.mi.uifoundation.ThemePalette
import com.mi.uifoundation.color2026.hct.Hct
import com.mi.uifoundation.color2026.scheme.SchemeCmf
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CouiOpen17ThemeTest {
    private val seed = Color(0xFF008577)

    @Test fun regularColorsKeepTransparentDarkCardsAndOpaqueLightCards() {
        val light = couiOpen17DefaultColors(false, CouiOpen17AccentPreset.Green.accent(false))
        val dark = couiOpen17DefaultColors(true, CouiOpen17AccentPreset.Blue.accent(true))
        assertEquals(Color(0xFF00BD13), light.primary)
        assertEquals(Color(0xFF00990F), light.onTertiaryContainer)
        assertEquals(Color.Black, light.onPrimary)
        assertEquals(Color(0xFFF0F1F2), light.surface)
        assertEquals(Color.White, light.surfaceContainer)
        assertEquals(Color.Black, dark.surface)
        assertEquals(Color(0x1AFFFFFF), dark.surfaceContainer)
        assertEquals(Color(0xFF262626), dark.disabledPrimarySlider)
    }

    @Test fun savedPaletteIndicesAndSpecFallbacksRemainCompatible() {
        assertEquals(
            listOf("TonalSpot", "Neutral", "Vibrant", "Expressive", "Rainbow", "FruitSalad", "Monochrome", "Fidelity", "Content"),
            CouiOpen17Theme.paletteNames,
        )
        for (dark in listOf(false, true)) {
            for (index in CouiOpen17Theme.paletteNames.indices) {
                val year2021 = couiOpen17SeedColors(seed, dark, index, 0)
                val year2025 = couiOpen17SeedColors(seed, dark, index, 1)
                if (index < 4) assertNotEquals(year2021, year2025) else assertEquals(year2021, year2025)
                assertEquals(1f, year2025.disabledOnSecondaryVariant.alpha, 0f)
                assertEquals(1f, year2025.disabledPrimary.alpha, 0f)
            }
            val cmf = SchemeCmf(Hct.fromInt(seed.toArgb()), dark, 0.0)
            assertEquals(CouiOpen17Theme.paletteNames + "CMF", CouiOpen17Theme.paletteNames2026)
            for (palette in ThemePalette.entries) {
                val colors = couiOpen17SeedColors(seed, dark, palette.ordinal, 2)
                val expected = if (palette == ThemePalette.CMF) cmf else palette.scheme(seed.toArgb(), dark, 2026)
                assertEquals(expected.primary, colors.primary.toArgb())
                assertEquals(expected.surfaceContainer, colors.surfaceContainer.toArgb())
                assertEquals(expected.onTertiaryContainer, colors.onTertiaryContainer.toArgb())
                assertNotEquals(colors.onSurface, colors.surface)
            }
        }
    }

    @Test fun preferenceRowsUseUntrimmedLineSpacing() {
        val styles = CouiOpen17Theme.textStyles
        assertEquals(16.sp, styles.headline1.fontSize)
        assertEquals(1.158f.em, styles.headline1.lineHeight)
        assertEquals(14.sp, styles.body2.fontSize)
        assertEquals(1.2245f.em, styles.body2.lineHeight)
        assertEquals(LineHeightStyle.Alignment.Top, styles.body2.lineHeightStyle?.alignment)
        assertEquals(LineHeightStyle.Trim.None, styles.body2.lineHeightStyle?.trim)
    }

    @Test fun settingsLabelsDividersAndWindowMasksUseTheirOwnDayAndNightPaints() {
        val day = couiOpen17DefaultColors(false, CouiOpen17AccentPreset.Blue.accent(false))
        val night = couiOpen17DefaultColors(true, CouiOpen17AccentPreset.Blue.accent(true))
        fun roles(c: CouiOpen17Colors) = listOf(
            c.onSurface, c.onSurfaceSecondary, c.onSurfaceVariantSummary, c.onSurfaceVariantActions,
            c.dividerLine, c.windowDimming, c.background,
        ).map { it.toArgb().toUInt() }
        assertEquals(listOf(0xe6000000u, 0x8a000000u, 0x66000000u, 0x42000000u,
            0x1f000000u, 0x33000000u, 0xffffffffu), roles(day))
        assertEquals(listOf(0xe6ffffffu, 0x8affffffu, 0x66ffffffu, 0x4dffffffu,
            0x33ffffffu, 0x99000000u, 0xff1e1e1eu), roles(night))
    }

    @Test fun savedClassicPaletteMatchesTheSharedEngineAndUnknownOptionsFallBack() {
        for (night in listOf(false, true)) {
            for (palette in ThemePalette.classic) for (spec in 0..1) {
                val scheme = palette.scheme(seed.toArgb(), night,
                    if (spec == 1 && palette.supports2025) 2025 else 2021)
                val result = couiOpen17SeedColors(seed, night, palette.ordinal, spec)
                assertEquals(scheme.primary, result.primary.toArgb())
                assertEquals(scheme.surfaceContainer, result.surfaceContainer.toArgb())
                assertEquals(scheme.onSurfaceVariant, result.onSurfaceVariantSummary.toArgb())
            }
            assertEquals(couiOpen17SeedColors(seed, night, 0, 0), couiOpen17SeedColors(seed, night, -1, -1))
            assertEquals(couiOpen17SeedColors(seed, night, ThemePalette.CMF.ordinal, 2),
                couiOpen17SeedColors(seed, night, 100, 2))
        }
    }

    @Test fun recyclerViewChoosesItsReboundAfterTheAxisIsKnown() {
        assertEquals(209.928f, verticalEdge.stiffness, .001f)
        assertEquals(270.744f, horizontalEdge.stiffness, .001f)
        assertEquals(0f, edgeDrag(200f, 0f, 0f), 0f)
        assertEquals(720f, edgeDrag(1800f, 0f, 1200f), 0f)
    }
}
