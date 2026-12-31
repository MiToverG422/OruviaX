package com.mi.couiopen17

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CouiOpen17DialogMaterialsTest {
    @Test fun standaloneOutlineBindsTheNativeNodeEvenWithoutBlur() {
        for (blur in listOf(false, true)) for (edge in listOf(false, true)) {
            val effects = CouiOpen17Effects(backgroundBlur = blur, outline = edge)
            assertEquals(blur || edge, effects.usesNativeButtonMaterial(inPanel = false))
            assertEquals(false, effects.usesNativeButtonMaterial(inPanel = true))
        }
    }

    @Test fun panelAndCapsuleDistancesMatchTheMapperWithoutTwoPixelFloor() {
        val dark = dialogPanelStroke(true).edgeArray(panel = true, density = 3f, w = 780f, h = 400f)
        assertArrayEquals(floatArrayOf(1.2f, 6f, 1.2f, 2.4f), dark.copyOfRange(3, 7), .0001f)
        assertArrayEquals(floatArrayOf(.21f, .18f), dark.copyOfRange(7, 9), .0001f)
        val capsule = dialogButtonStroke(primary = false, dark = false, enabled = true, native = false)
            .edgeArray(panel = false, density = 1f, w = 400f, h = 100f)
        assertArrayEquals(floatArrayOf(.75f, 3f, .75f, 1.875f), capsule.copyOfRange(3, 7), .0001f)
        assertArrayEquals(floatArrayOf(.20f, .60f, .15f, .50f), capsule.copyOfRange(9, 13), .0001f)
    }

    @Test fun materialAndDrawablePresetsKeepSeparateDisabledBranches() {
        val nativePrimary = dialogButtonStroke(primary = true, dark = true, enabled = false, native = true)
        assertEquals(DialogStroke(2.8f, .18f, .024f, .3f, .8f), nativePrimary)
        val nativeSecondary = dialogButtonStroke(primary = false, dark = false, enabled = false, native = true)
        assertEquals(DialogStroke(2.8f, .15f, .03f, .3f), nativeSecondary)
        val drawablePrimary = dialogButtonStroke(primary = true, dark = false, enabled = false, native = false)
        assertEquals(DialogStroke(2.5f, .30f, .04f), drawablePrimary)
        val drawableSecondary = dialogButtonStroke(primary = false, dark = true, enabled = false, native = false)
        assertEquals(DialogStroke(3f, .03f, .01f), drawableSecondary)
    }

    @Test fun themeBlurUsesPhysicalPixelsAndPreservesTheSeedRgb() {
        val seed = 0xFF1A8CFF.toInt()
        assertEquals(DialogButtonBlur(10f, 0xE51A8CFF.toInt(), 0x00FFFFFF), dialogButtonBlur(true, false, true, seed))
        assertEquals(DialogButtonBlur(10f, 0xE61A8CFF.toInt(), 0x19FFFFFF), dialogButtonBlur(true, true, true, seed))
        for (dark in listOf(false, true)) {
            assertEquals(DialogButtonBlur(10f, 0x4D1A8CFF, 0x19FFFFFF), dialogButtonBlur(true, dark, false, seed))
        }
        assertEquals(DialogButtonBlur(25f, 0xCCFFFFFF.toInt(), 0x00FFFFFF), dialogButtonBlur(false, false, true, seed))
    }

    @Test fun dialogSecondaryUsesPanelFillNotASecondToolbarBlur() {
        val seed = 0xFF1A8CFF.toInt()
        assertEquals(seed, dialogButtonFill(true, true, true, seed, inPanel = true, blur = true))
        assertEquals(0xA6FFFFFF.toInt(), dialogButtonFill(false, false, true, seed, inPanel = true, blur = true))
        assertEquals(0x33FFFFFF, dialogButtonFill(false, true, true, seed, inPanel = true, blur = true))
        assertEquals(0x14000000, dialogButtonFill(false, false, true, seed, inPanel = true, blur = false))
        assertEquals(0x1AFFFFFF, dialogButtonFill(false, true, false, seed, inPanel = true, blur = true))
        assertEquals(0xFF343434.toInt(), dialogButtonFill(false, true, true, seed, inPanel = false, blur = false))
    }
}
