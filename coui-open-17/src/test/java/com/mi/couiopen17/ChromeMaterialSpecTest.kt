package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Test

class ChromeMaterialSpecTest {
    @Test fun toolbarPresetZeroKeepsBothFiltersAndPresetTwoAddsOnlyTheBlur() {
        val expected = listOf(
            ChromeGlass(0f, 0x66333333, ChromeBlend.ColorDodge, 0x99F5F5F5.toInt(), ChromeBlend.Luminosity),
            ChromeGlass(0f, 0xCC262626.toInt(), ChromeBlend.SrcOver, 0xB37F7F7F.toInt(), ChromeBlend.Overlay),
        )
        for ((i, value) in expected.withIndex()) {
            assertEquals(value, chromeGlass(ChromeSurface.ToolbarButton, i == 1))
            assertEquals(value.copy(radiusPx = 20f),
                chromeGlass(ChromeSurface.ToolbarButton, i == 1, CouiOpen17ToolbarMaterial.Blurred))
        }
    }

    @Test fun immersiveIsThemeIndependentAndCannotOverrideTheBottomBar() {
        val immersive = CouiOpen17ToolbarMaterial.Immersive
        for (dark in listOf(false, true)) {
            val toolbar = ChromeGlass(25f, 0x1A6E6E6E, ChromeBlend.ColorDodge, 0x24F1F1F1, ChromeBlend.Luminosity)
            assertEquals(toolbar, chromeGlass(ChromeSurface.ToolbarButton, dark, immersive))
            val bottom = if (dark) {
                ChromeGlass(25f, 0x80666666.toInt(), ChromeBlend.Overlay, 0xB3262626.toInt(), ChromeBlend.Luminosity)
            } else {
                ChromeGlass(25f, 0xB3666666.toInt(), ChromeBlend.ColorDodge, 0x99F5F5F5.toInt(), ChromeBlend.Luminosity)
            }
            assertEquals(bottom, chromeGlass(ChromeSurface.FloatingBar, dark, immersive))
            assertEquals(bottom, chromeGlass(ChromeSurface.SearchCapsule, dark, CouiOpen17ToolbarMaterial.BottomBar))
        }
    }

    @Test fun drawableAndCompositorHaveDistinctStrokeAndShadowTables() {
        assertEquals(ChromeStroke(1.9f, .6f, .1f, 1f), chromeStroke(false, true, false, false))
        assertEquals(ChromeStroke(2f, .5f, .01f, 1f, 1.15f), chromeStroke(false, false, false, true))
        assertEquals(ChromeStroke(2.5f, .28f, .01f, 0f), chromeStroke(false, true, true, true))
        assertEquals(ChromeStroke(1.8f, .8f, .1f, 0f), chromeStroke(false, false, true, false))
        assertEquals(ChromeStroke(2f, .15f, .01f, 0f), chromeStroke(true, true, true, false))
        assertEquals(ChromeStroke(2.5f, .8f, .03f, 1f), chromeStroke(true, true, false, false))
    }

    @Test fun roundToolbarButtonRoundsWhileFloatingBarTruncates() {
        val top = chromeShadow(false, false, 3f)
        assertEquals(ChromeShadow(48f, 30, -480f, 2400f, 15, 28f, 46), top)
        assertEquals(top.copy(whiteAlpha = 51), chromeShadow(false, true, 3f))
        val bottom = chromeShadow(true, false, 3f)
        assertEquals(ChromeShadow(72f, 45, -960f, 4800f, 14, 31f, 66), bottom)
        assertEquals(bottom, chromeShadow(true, true, 3f))
    }

    @Test fun searchTruncatesOnlyTheCausticLayoutOnBothCapsules() {
        for (dark in listOf(false, true)) {
            val button = chromeShadow(false, dark, 3f)
            val search = chromeShadow(false, dark, 3f, search = true)
            assertEquals(button.copy(bottomOffsetPx = 14, sdfPx = 27f), search)
            assertEquals(search.copy(elevationPx = 24f, whiteAlpha = if (dark) 25 else 23), search.atProgress(.5f))
            // At the PYB110 density the two dimension conversions coincide.
            assertEquals(chromeShadow(false, dark, 3.5f), chromeShadow(false, dark, 3.5f, search = true))
            // Ordinary LV3_A elevation still rounds a half-pixel up.
            val normal = chromeShadow(false, dark, 2.625f, caustic = false, search = true)
            assertEquals(263f, normal.elevationPx, 0f)
            assertEquals(chromeShadow(false, dark, 2.625f, caustic = false), normal)
        }
    }

    @Test fun workspaceFadesTheContactShadowAndDrawsOnlyOneLight() {
        val full = chromeShadow(true, true, 3.5f, true)
        val frame = ChromeShadowFrame(lift = .25f, visibility = .5f)
        val dim = full.atProgress(frame)
        assertEquals(full.copy(elevationPx = 21f, blackAlpha = 22, whiteAlpha = 16), dim)
        assertEquals(dim.copy(whiteAlpha = 0), full.atProgress(frame.copy(lightDrawnInContent = true)))
        assertEquals(full, full.atProgress(ChromeShadowFrame()))
    }

    @Test fun ordinaryToolbarUsesLevel3aAndChangesTheLightPositionAtNight() {
        val day = chromeShadow(false, false, 3.5f, caustic = false)
        assertEquals(ChromeShadow(350f, 34, -700f, 7000f, 0, 0f, 0, lightZ = 35000f), day)
        assertEquals(day.copy(blackAlpha = 68, lightY = -840f),
            chromeShadow(false, true, 3.5f, caustic = false))
    }

    @Test fun ordinaryFloatingBarUsesLevel3bAndChangesOnlyTheAlphaAtNight() {
        val day = chromeShadow(true, false, 3.5f, caustic = false)
        assertEquals(ChromeShadow(1225f, 40, -560f, 7000f, 0, 0f, 0, lightZ = 35000f), day)
        assertEquals(day.copy(blackAlpha = 120), chromeShadow(true, true, 3.5f, caustic = false))
    }

    @Test fun disablingCausticsSendsZeroAndReenablingUsesTheNewTheme() {
        for (floating in listOf(false, true)) {
            var color = 0
            val writes = mutableListOf<Int>()
            fun apply(dark: Boolean, caustic: Boolean) {
                val shadow = chromeShadow(floating, dark, 3.5f, caustic)
                setChromeProperty("caustic color", shadow.causticColor, read = { color }) {
                    writes += it
                    color = it
                }
            }
            apply(dark = false, caustic = true)
            apply(dark = false, caustic = false)
            apply(dark = true, caustic = false)
            apply(dark = true, caustic = true)
            val expected = if (floating) listOf(0x42FFFFFF, 0, 0x42FFFFFF) else listOf(0x2EFFFFFF, 0, 0x33FFFFFF)
            assertEquals(expected, writes)
        }
    }

    @Test fun stockAndroidGetsOnlyTheFallbackSpotAndTruncatedElevation() {
        assertEquals(ChromeFallbackShadow(0f, 0), chromeFallbackShadow(false, 3.125f))
        assertEquals(ChromeFallbackShadow(37f, 0x8A000000.toInt()), chromeFallbackShadow(true, 3.125f))
    }
}
