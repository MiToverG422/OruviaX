package com.mi.oruviax.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskSystemLayoutTest {
    private fun read(
        config: Long? = null,
        system: Map<String, String> = emptyMap(),
        secure: Map<String, String> = emptyMap(),
    ) = deskSystemLayout(config, system::get, secure::get)

    @Test fun c17PortraitIncludesTheCurrentLauncherValues() {
        val style = read(
            config = 21136393450291232L,
            system = mapOf(
                "layout_cellcount_x" to "4", "customize_uxicon_font" to "1,1",
                "system_material_blur_enable" to "1", "system_material_stroke_enable" to "1",
            ),
            secure = mapOf("layout_icon_size" to "60.0"),
        )
        assertEquals(DeskStyle(iconSize = 100, corner = 2), style)
        assertEquals(60f, style.iconDp, 0f)
    }

    @Test fun hiddenLabelsKeepTheirSizeAndMaterialSwitchesAreIndependent() {
        val system = mapOf("customize_uxicon_font" to "0,3", "system_material_stroke_enable" to "1")
        val style = read(
            system = system,
            secure = mapOf("launcher_layout_parameter" to """{"layout_cellcount_x":5,"layout_cellcount_y":7}"""),
        )
        assertEquals(5, style.columns)
        assertEquals(3, style.fontIndex)
        assertTrue(style.hideLabels)
        assertFalse(style.folderBlur)
        assertTrue(style.folderLight)
        val blurOnly = read(system = mapOf("system_material_blur_enable" to "1"))
        assertTrue(blurOnly.folderBlur)
        assertFalse(blurOnly.folderLight)
    }

    @Test fun careModeUsesItsOwnTitleSettingAndDefault() {
        val care = mapOf("system_layout_care_mode_states" to "1")
        val normal = mapOf("layout_cellcount_x" to "3", "customize_uxicon_font" to "0,0")
        assertEquals(4, read(secure = care).fontIndex)
        val fonts = normal + ("customize_uxicon_font_simple" to "1,2")
        val simple = read(system = fonts, secure = care)
        assertFalse(simple.hideLabels)
        assertEquals(2, simple.fontIndex)
        assertTrue(read(system = fonts).hideLabels)
        assertEquals(0, read(system = fonts).fontIndex)
    }

    @Test fun launcherDpRoundTripsAcrossAllPhoneProfiles() {
        for (columns in 3..5) for (hidden in listOf(true, false)) {
            val profile = DeskStyle(columns = columns, hideLabels = hidden)
            val system = mapOf(
                "layout_cellcount_x" to columns.toString(),
                "customize_uxicon_font" to if (hidden) "0,1" else "1,1",
            )
            for (size in profile.minIcon..profile.maxIcon) {
                val style = read(system = system, secure = mapOf("layout_icon_size" to "$size.0"))
                assertEquals(size.toFloat(), style.iconDp, 0f)
                assertTrue(style.iconSize in 0..100)
            }
        }
    }

    @Test fun recoverExactProgressFromPackedUxWhenSecureIsMissingOrRounded() {
        val config = (292L shl 48) or (5140L shl 16) or (2L shl 4)
        val style = read(config)
        assertEquals(1, style.corner)
        assertEquals(57, style.iconSize)
        assertEquals(57, read(config, secure = mapOf("layout_icon_size" to "51.0")).iconSize)
        assertEquals(60f, read(config, secure = mapOf("layout_icon_size" to "60.0")).iconDp, 0f)
        val material = (5000L shl 32) or (5600L shl 16) or (1L shl 4)
        assertEquals(50, read(material).iconSize)
    }

    @Test fun absentOrDamagedSettingsCannotLeakInvalidValuesIntoControls() {
        assertEquals(DeskStyle(), read())
        val style = read(
            config = -1L,
            system = mapOf("layout_cellcount_x" to "99", "customize_uxicon_font" to "x,99"),
            secure = mapOf("launcher_layout_parameter" to "{", "layout_icon_size" to "NaN"),
        )
        assertEquals(DeskStyle(folderBlur = false, folderLight = false), style)
    }
}
