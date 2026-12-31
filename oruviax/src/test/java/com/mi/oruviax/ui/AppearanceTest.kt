package com.mi.oruviax.ui

import com.mi.couiopen17.CouiOpen17BottomBarAutoCollapse as Collapse
import com.mi.couiopen17.CouiOpen17AccentPreset
import com.mi.uifoundation.ThemePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun stylePickerListsOnlyAvailableRenderersAsSelectable() {
        assertEquals(
            listOf(InterfaceChoice.Oruvia, InterfaceChoice.Coui, InterfaceChoice.Material),
            InterfaceChoice.entries.toList(),
        )
        assertEquals(listOf(UiStyle.ORUVIA, UiStyle.COUI, UiStyle.MD3E), InterfaceChoice.entries.map { it.style })
        assertEquals(UiStyle.entries.toSet(), InterfaceChoice.entries.map { it.style }.toSet())
    }

    @Test fun freshInstallUsesCouiOpen17AndTheOriginalStyleDefaults() {
        val a = Appearance()
        assertEquals(UiStyle.COUI, a.style)
        assertEquals(Mode.System, a.mode)
        assertEquals(Accent.Default, a.accent)
        assertEquals(CouiOpen17AccentPreset.System, a.couiAccent)
        assertFalse(a.classicIcon)
        assertTrue(a.homeClassicCard)
        assertFalse(a.smoother)
        assertFalse(a.couiMonet)
        assertTrue(a.materialDynamic && a.materialHaptics)
        assertEquals(2026, a.materialSpec)
        assertEquals(ThemePalette.CMF, a.activeMaterialPalette)
        assertNull(a.materialSeed)
        assertFalse(a.materialFloating || a.materialSwitchIcons)
        assertEquals(BarMode.Coui, a.barMode)
        assertEquals(Collapse.Off, a.collapse)
        assertFalse(a.hideLabels)
        assertTrue(a.showsFeatureBackground && a.mainSwipe && a.subSwipe && a.predictiveBack && a.switchHaptics)
    }

    @Test fun onlyCouiRendersTheSavedFeatureBackground() {
        val coui = Appearance(style = UiStyle.COUI, flowBackground = true)
        for (style in UiStyle.entries) {
            val shown = coui.copy(style = style)
            assertEquals(style == UiStyle.COUI, shown.supportsFeatureBackground)
            assertEquals(style == UiStyle.COUI, shown.showsFeatureBackground)
            assertFalse(shown.copy(flowBackground = false).showsFeatureBackground)
            assertTrue(shown.copy(style = UiStyle.COUI).showsFeatureBackground)
        }
    }

    @Test fun selectingAPaletteDoesNotCoverThePageOrOverwriteOlderSpecs() {
        val defaults = Appearance(style = UiStyle.MD3E, couiSpec = 2, couiPalette = 6,
            materialPalette = ThemePalette.Rainbow)
        assertEquals(ThemePalette.CMF.ordinal, defaults.activeCouiPalette)
        val custom = defaults.copy(materialPalette2026 = ThemePalette.Expressive, couiPalette2026 = ThemePalette.Neutral)
        assertFalse(custom.needsTransitionFrom(defaults))
        assertEquals(ThemePalette.Expressive, custom.activeMaterialPalette)
        assertEquals(ThemePalette.Neutral.ordinal, custom.activeCouiPalette)
        val legacy = custom.copy(materialSpec = 2021, couiSpec = 0)
        assertTrue(legacy.needsTransitionFrom(custom))
        assertEquals(ThemePalette.Rainbow, legacy.activeMaterialPalette)
        assertEquals(6, legacy.activeCouiPalette)
    }

    @Test fun floatingContentFollowsOnlyTheActiveBarStyle() {
        for (mode in BarMode.entries) {
            val coui = Appearance(barMode = mode, materialFloating = true)
            assertEquals(mode == BarMode.Coui || mode == BarMode.LiquidGlass, coui.floatingBar)
            val material = coui.copy(style = UiStyle.MD3E)
            assertTrue(material.floatingBar)
            assertFalse(material.copy(materialFloating = false).floatingBar)
        }
    }

    @Test fun brightnessAndDynamicColorOnlyChangeForTheSelectedStyle() {
        val original = Appearance(materialDynamic = false, materialSeed = 0xFF009688L)
        val material = original.copy(style = UiStyle.MD3E, couiMonet = true)
        for ((index, mode) in listOf(Mode.System, Mode.Light, Mode.Dark).withIndex()) {
            val couiDynamic = original.withMode(index + 3)
            assertEquals(original.copy(mode = mode, couiMonet = true), couiDynamic)
            assertTrue(couiDynamic.monet)
            assertEquals(original.copy(mode = mode), couiDynamic.withMode(index))
            assertEquals(material.copy(mode = mode), material.withMode(index))
        }
    }

    @Test fun restrictedPalettesKeepTheSavedSpecForTheReturnTrip() {
        val coui = Appearance(couiPalette = 3, couiSpec = 1)
        for (palette in 4..8) {
            val c = coui.copy(couiPalette = palette)
            assertEquals(listOf(0, 2), c.supportedCouiSpecs())
            assertEquals(coui, c.copy(couiPalette = 3))
        }
        for (palette in 0..3) {
            assertEquals(listOf(0, 1, 2), coui.copy(couiPalette = palette).supportedCouiSpecs())
        }
    }

    @Test fun onlyHiddenCouiNavigationForcesSwipingWithoutChangingThePreference() {
        val hidden = Appearance(mainSwipe = false, barMode = BarMode.Off)
        assertFalse(hidden.barVisible)
        assertTrue(hidden.canSwipe)
        assertFalse(hidden.copy(barMode = BarMode.Coui).canSwipe)
        val material = hidden.copy(style = UiStyle.MD3E)
        assertTrue(material.barVisible)
        assertFalse(material.canSwipe)
    }

    @Test fun oruviaAlwaysHasItsOwnFloatingBarRegardlessOfStoredCouiBar() {
        for (mode in BarMode.entries) {
            val flat = Appearance(style = UiStyle.ORUVIA, barMode = mode, mainSwipe = false)
            assertTrue(flat.barVisible)
            assertTrue(flat.floatingBar)
            assertFalse(flat.usesCouiGlassBar)
            assertFalse(flat.canSwipe)
            for (direction in Collapse.entries) {
                assertEquals(direction, flat.copy(preferredCollapse = direction).collapse)
            }
        }
    }

    @Test fun collapseChoicesRespectTheBarAndPreserveThePreferredEdge() {
        val floating = listOf(Collapse.Left, Collapse.Right, Collapse.Bottom, Collapse.Off)
        assertEquals(floating, BarMode.Coui.choices)
        assertEquals(floating, BarMode.LiquidGlass.choices)
        assertEquals(listOf(Collapse.Bottom, Collapse.Off), BarMode.Standard.choices)
        assertEquals(listOf(Collapse.Off), BarMode.Off.choices)
        for (edge in floating) {
            val standard = Appearance(barMode = BarMode.Standard, preferredCollapse = edge)
            assertEquals(if (edge == Collapse.Bottom) edge else Collapse.Off, standard.collapse)
            val hidden = standard.copy(barMode = BarMode.Off)
            assertEquals(Collapse.Off, hidden.collapse)
            assertEquals(edge, hidden.copy(barMode = BarMode.LiquidGlass).collapse)
        }
    }
}
