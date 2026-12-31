package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Size
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskStyleTest {
    @Test fun factoryProfileUsesTheC17PhoneDefaultsRegardlessOfLiveSettings() {
        val factory = deskFactoryProfile("OnePlus", 37, "25825", 1)
        assertEquals(4, factory.columns)
        assertEquals(80, factory.iconSize)
        assertEquals(0, factory.corner)
        assertEquals(1, factory.fontIndex)
        assertEquals(false, factory.hideLabels)
        assertEquals(false, factory.folderBlur)
        assertEquals(false, factory.folderLight)
        assertEquals(factory, deskFactoryProfile("realme", 37, null, 2))
        assertEquals(factory, deskFactoryProfile("oppo", 36, "25602", 1))
        assertEquals(DeskStyle(), deskFactoryProfile("OnePlus", 36, null, 1))
        assertEquals(DeskStyle(), deskFactoryProfile("oppo", 37, null, 1))
        assertEquals(factory, deskFactoryProfile("oppo", 37, null, 2))
        assertEquals(listOf(56f, 56f, 50f), (3..5).map { factory.copy(columns = it).iconDp })
    }

    @Test fun uxIconConfigUsesShapeThemeAndTwelveBitRadius() {
        fun config(code: Int, theme: Int = 2, shape: Int = 0) = (code.toLong() shl 48) or
            (theme.toLong() shl 4) or (shape.toLong() shl 12)
        assertEquals(0, deskSystemCorner(8470019472097312L))
        assertEquals(1, deskSystemCorner(config(292, 6)))
        assertEquals(1, deskSystemCorner(config(292) or (1L shl 61)))
        assertEquals(2, deskSystemCorner(config(75, 3)))
        assertEquals(0, deskSystemCorner(config(75, shape = 2)))
        assertEquals(0, deskSystemCorner(config(292, 1)))
        assertEquals(0, deskSystemCorner(null))
        assertEquals(0, deskSystemCorner(-1L))
    }

    @Test fun storedStylesAlwaysHaveOneOfTheThreeConcreteCorners() {
        assertEquals(0, DeskCodec.style("""{"iconSize":50}""").corner)
        for (index in 0..2) {
            assertEquals(index, DeskCodec.style("""{"corner":$index}""").corner)
        }
    }

    // OnePlus 16 portrait. Supply a fixed line box to keep these tests independent of host fonts.
    private val density = 3.5f
    private fun phone(
        style: DeskStyle = DeskStyle(), textHeight: Int = 50, chinese: Boolean = true, rtl: Boolean = false,
    ): DeskMetrics {
        val margin = (deskMarginDp(style.columns, style.hideLabels) * density).roundToInt()
        return deskGeometry(style.columns, 1272 - 2 * margin, density, style, textHeight,
            if (chinese) 4 else 14, rtl, chinese)
    }

    @Test fun portraitProfilesUseWholePixelsAndTwoCellInsets() {
        // Launcher CellLayoutParam and SizeSpacingConfig. 3 columns leave an odd pixel
        // after rounding the inset. 5 columns hit the minimum horizontal inset of 6 dp.
        fun check(columns: Int, cell: Size, side: Float, top: Float, large: Size) {
            val grid = phone(DeskStyle(columns))
            assertEquals(cell, grid.cell)
            assertEquals(top, grid.top, 0f)
            assertEquals(Size(side, side), grid.plate(DeskItem("a", 0, 0)).size)
            assertEquals(Size(large.width, side), grid.plate(DeskItem("a", 0, 0, 2, 1)).size)
            assertEquals(Size(side, large.height), grid.plate(DeskItem("a", 0, 0, 1, 2)).size)
            assertEquals(large, grid.plate(DeskItem("a", 0, 0, 2, 2)).size)
        }
        check(3, Size(354f, 389f), 196f, 69f, Size(584f, 585f))
        check(4, Size(290f, 318f), 196f, 34f, Size(514f, 514f))
        check(5, Size(240f, 271f), 175f, 25f, Size(438f, 446f))
    }

    @Test fun twoByTwoMirrorsItsWholeSpanAndKeepsTheSameVerticalAnchor() {
        val item = DeskItem("a", 0, 1, 2, 2)
        val left = phone().plate(item)
        val right = phone(rtl = true).plate(item)
        assertEquals(33f, left.left, 0f)
        assertEquals(33f, 1160f - right.right, 0f)
        assertEquals(352f, left.top, 0f)
        assertEquals(left.top, right.top, 0f)
        assertEquals(left.size, right.size)
    }

    @Test fun fiveColumnsAccountForLanguageAndLargerText() {
        val style = DeskStyle(columns = 5)
        val latin = phone(style, chinese = false)
        assertEquals(268f, latin.cell.height, 0f)
        assertEquals(17f, latin.top, 0f)
        val large = phone(style.copy(fontIndex = 4), textHeight = 68)
        assertEquals(289f, large.cell.height, 0f)
        assertEquals(25f, large.top, 0f)
        assertTrue(large.top + large.side + 4f + 68f <= large.cell.height)
    }

    @Test fun hiddenLabelsRemoveBothTextAndGapAndCenterTheIcon() {
        val four = phone(DeskStyle(hideLabels = true), textHeight = 92)
        assertEquals(Size(290f, 290f), four.cell)
        assertEquals(47f, four.top, 0f)
        val style = DeskStyle(columns = 5, hideLabels = true)
        val five = phone(style)
        assertEquals(Size(233f, 233f), five.cell)
        assertEquals(29f, five.top, 0f)
        assertEquals(Size(408f, 408f), five.plate(DeskItem("a", 0, 0, 2, 2)).size)
        val other = phone(style.copy(fontIndex = 4), textHeight = 92, chinese = false)
        assertEquals(five.cell, other.cell)
        assertEquals(five.top, other.top, 0f)
    }

    @Test fun nameStopsAreDistinctAndUseTheC17ReferenceDensity() {
        for (columns in 3..5) {
            val steps = (0..4).map { DeskStyle(columns, fontIndex = it) }
            val expected = if (columns == 5) listOf(10, 11, 12, 13, 15) else listOf(11, 12, 13, 14, 16)
            assertEquals(expected, steps.map { it.nameDp })
            for (scale in listOf(1f, 1.5f, 2f, 2.625f, 3f, 3.325f, 3.5f, 4f)) {
                val sizes = steps.map { it.namePx(scale) }
                assertTrue("columns=$columns density=$scale sizes=$sizes", sizes.zipWithNext().all { (a, b) -> a < b })
                assertEquals((12 * scale).roundToInt() - if (columns == 5) 3 else 0, sizes[1])
            }
        }
    }

    @Test fun labelScaleUsesTheFiveColumnPixelCorrectionBeforeScaling() {
        fun sizes(columns: Int) = (0..4).map { DeskStyle(columns, fontIndex = it).namePx(density) }
        assertEquals(listOf(38, 42, 45, 49, 56), sizes(4))
        assertEquals(sizes(4), sizes(3))
        assertEquals(listOf(35, 39, 42, 45, 52), sizes(5))
    }

    @Test fun iconSizeSliderInterpolatesBetweenTheThreeStopsOfEachProfile() {
        fun sizes(columns: Int, hidden: Boolean = false) = listOf(0, 40, 80, 90, 100).map {
            DeskStyle(columns, iconSize = it, hideLabels = hidden).iconDp
        }
        assertEquals(listOf(48f, 52f, 56f, 58f, 60f), sizes(3))
        assertEquals(listOf(40f, 48f, 56f, 58f, 60f), sizes(4))
        assertEquals(sizes(3), sizes(4, hidden = true))
        assertEquals(listOf(44f, 47f, 50f, 53f, 56f), sizes(5))
        assertEquals(sizes(5), sizes(5, hidden = true))
        assertEquals(164f, phone(DeskStyle(5, iconSize = 40)).side, 0f)
    }

    @Test fun radiusScalesWithTheIconAndTheExpandedPlate() {
        val style = DeskStyle()
        assertEquals(20f, style.radiusFor(2, 1), .001f)
        assertEquals(20f, style.radiusFor(1, 2), .001f)
        assertEquals(28f, style.radiusFor(2, 2), .001f)
        assertEquals(25f, style.copy(columns = 5).radiusFor(2, 2), .001f)
        assertEquals(30f, style.copy(iconSize = 100, corner = 2).radiusDp, .001f)
    }

    @Test fun columnsShrinkAtTheAvailableWidthWithoutOverridingThePreference() {
        assertEquals(3, deskColumns(400f, 3))
        assertEquals(5, deskColumns(330f, 5, hidden = true))
        assertEquals(4, deskColumns(329.9f, 5, hidden = true))
        assertEquals(5, deskColumns(320f, 5))
        assertEquals(4, deskColumns(319.9f, 5))
        assertEquals(4, deskColumns(272f, 5))
        assertEquals(3, deskColumns(271.9f, 5))
        assertEquals(3, deskColumns(240f, 4))
        assertEquals(2, deskColumns(239.9f, 4))
        assertEquals(2, deskColumns(Float.NaN, 4))
        val narrow = deskGeometry(2, 364, density, DeskStyle(iconSize = 100), 50, 4, false)
        assertEquals(168f, narrow.side, 0f)
        assertEquals(350f, narrow.w2, 0f)
    }

    @Test fun aTransientZeroWidthStillAllowsResizeToClampThePlate() {
        for (width in listOf(-112, 0, 1)) {
            val grid = deskGeometry(2, width, density, DeskStyle(), 50, 4, false)
            assertTrue(grid.side > 0 && grid.side <= grid.cell.width)
            assertTrue(grid.w2 >= grid.side && grid.w2 <= 2 * grid.cell.width)
        }
    }

    @Test fun invalidPreferencesAreNormalisedBeforeTheyReachTheLayout() {
        assertEquals(40f, DeskStyle(iconSize = Int.MIN_VALUE).iconDp, 0f)
        assertEquals(60f, DeskStyle(iconSize = Int.MAX_VALUE).iconDp, 0f)
        assertEquals(DeskStyle(), DeskCodec.style("broken"))
        assertEquals(DeskStyle(iconSize = 100, fontIndex = 4, hideLabels = true),
            DeskStyle(9, Int.MAX_VALUE, -1, 9, true).normalised())
        assertEquals(DeskStyle(iconSize = 0, corner = 2, fontIndex = 0),
            DeskCodec.style("""{"columns":-1,"iconSize":-8,"corner":8,"fontIndex":-1}"""))
        assertEquals(DeskStyle(columns = 5), DeskCodec.style("""{"columns":5,"future":1}"""))
    }

    @Test fun legacySettingsDefaultToAllEffectsAndNewFlagsCanBeMixed() {
        assertEquals(DeskStyle(columns = 3, hideLabels = true),
            DeskCodec.style("""{"columns":3,"hideLabels":true}"""))
        val custom = DeskStyle(corner = 2, folderBlur = false, iconGlow = false)
        assertEquals(custom, DeskCodec.style(kotlinx.serialization.json.Json.encodeToString(DeskStyle.serializer(), custom)))
    }
}
