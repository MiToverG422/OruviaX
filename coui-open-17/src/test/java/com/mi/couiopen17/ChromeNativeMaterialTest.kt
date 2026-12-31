package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Test

class ChromeNativeMaterialTest {
    @Test fun switchingThemesDoesNotResendAnUnchangedFloatingBarColor() {
        val color = 0x42FFFFFF
        setChromeProperty("caustic color", color, read = { color }) {
            error("setters can reject unchanged values")
        }
    }

    @Test fun shadowClippingIsCheckedOnInstallAndRestore() {
        var clipping = false
        val writes = mutableListOf<Boolean>()
        fun apply(value: Boolean) = setChromeProperty("shadow clipping", value, read = { clipping }) {
            writes += it
            clipping = it
        }
        apply(true)
        apply(false)
        apply(false)
        assertEquals(listOf(true, false), writes)
    }

    @Test(expected = IllegalStateException::class)
    fun setterWithNoEffectRejectsTheMaterial() {
        setChromeProperty("caustic color", 0x42FFFFFF, read = { 0 }) { }
    }
}
