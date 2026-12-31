package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Test

class WindowMaterialProfileTest {
    @Test fun windowControlsGateTheRimAndTouchIndependentlyWithoutChangingStandaloneButtons() {
        val states = listOf(false, true)
        for (blur in states) for (outline in states) for (light in states) {
            val effects = CouiOpen17Effects(backgroundBlur = blur, outline = outline, spotlight = light)
            val popup = effects.forPopup()
            assertEquals(blur && outline, popup.outline)
            assertEquals(blur && light, popup.spotlight)
            assertEquals(blur && light, effects.buttonSpotlight(inPanel = true))
            assertEquals(light, effects.buttonSpotlight(inPanel = false))
        }
    }

    @Test fun windowRadiusSelectsThePhysicalSamplingGridBeforeSubtraction() {
        val cases = listOf(
            Triple(0, 4, 0), Triple(1, 4, 1), Triple(80, 4, 80),
            Triple(81, 8, 71), Triple(250, 8, 240),
            Triple(251, 16, 225), Triple(320, 16, 294),
        )
        for ((radius, step, adjusted) in cases) {
            val kernel = WindowKawase(radius)
            assertEquals(step, kernel.step)
            assertEquals(step, kernel.reduction * kernel.captureDivisor)
            assertEquals(adjusted, kernel.adjusted)
            assertEquals(minOf(10, (adjusted + 8) / 9), kernel.passes)
        }
        assertEquals(0, WindowKawase(0).supportPx)
        assertEquals(80f / 9 / 9 / 4, WindowKawase(80).offset(1), .0001f)
        assertEquals(225f / 9 / 10 / 16, WindowKawase(251).offset(1), .0001f)
    }

    @Test fun menuAndPanelUseTheEighthResolutionSequence() {
        val menu = WindowKawase(MaterialContour.Menu.blurPx)
        val panel = WindowKawase(MaterialContour.Panel.blurPx)
        assertEquals(150, menu.adjusted)
        assertEquals(190, panel.adjusted)
        assertEquals(10, menu.passes)
        assertEquals(10, panel.passes)
        for (i in 1..9) {
            assertEquals(5f * i / 24f, menu.offset(i), .0001f)
            assertEquals(19f * i / 72f, panel.offset(i), .0001f)
        }
    }

    @Test fun menuOnlyUsesReducedShapeWithExplicitLevel() {
        for (level in listOf(null, -1, 1, 2)) assertEquals(MaterialContour.Menu, menuContourForLevel(level))
        for (level in listOf(0, 3)) assertEquals(MaterialContour.ReducedMenu, menuContourForLevel(level))
    }

    @Test fun nativeAndBuiltinReadTheSameWindowPresets() {
        for (dark in listOf(true, false)) {
            assertEquals(4, windowMaterial(MaterialContour.Menu, dark, false).mode)
            assertEquals(if (dark) 2 else 3, windowMaterial(MaterialContour.Menu, dark, true).mode)
            assertEquals(windowMaterial(MaterialContour.Panel, dark, false),
                windowMaterial(MaterialContour.Panel, dark, true))
        }
    }
}
