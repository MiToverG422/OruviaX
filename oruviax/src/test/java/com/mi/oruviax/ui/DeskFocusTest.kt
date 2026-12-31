package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class DeskFocusTest {
    @Test fun singleColumnFolderAndTallTileStayAtOriginalSize() {
        val tile = DeskItem("Display", 0, 0)
        val folder = DeskItem("folder:1", 0, 0, members = listOf("Display", "Update"))
        assertEquals(1f + 21f / 196f, deskFocusScale(tile, 196f, 3.5f, 1f), .0001f)
        assertEquals(1f, deskFocusScale(tile.copy(h = 2), 196f, 3.5f, 1f), 0f)
        assertEquals(1f, deskFocusScale(folder, 196f, 3.5f, 1f), 0f)
        assertEquals(1.01f, deskFocusScale(folder.copy(w = 2), 514f, 3.5f, .5f), .0001f)
    }

    @Test fun menuPrefersLogicalStartAndClampsAtSafeEdges() {
        val rect = Rect(300f, 100f, 356f, 156f)
        assertEquals(300, deskMenuLeft(rect, 216, 16, 650, false, false))
        assertEquals(140, deskMenuLeft(rect, 216, 16, 650, false, true))
        assertEquals(220, deskMenuLeft(rect, 216, 16, 650, true, true))
        assertEquals(16, deskMenuLeft(rect, 216, 16, 232, true, false))
    }

    @Test fun shortcutMotionUsesTheAlignedPlateEdgeAndPreservesTheMiddleSlot() {
        val plate = Rect(300f, 100f, 356f, 156f)
        assertEquals(Offset(0f, 8f), deskMenuPathOrigin(plate, 300, 92, 216, true))
        assertEquals(Offset(216f, -8f), deskMenuPathOrigin(plate, 140, 164, 216, false))
        assertEquals(Offset(108f, 8f), deskMenuPathOrigin(plate, 220, 92, 216, true))
    }

    @Test fun shortcutInsetsApplyOnceEachOnEitherSideOfTheRestingPlate() {
        val first = deskMenuVertical(Rect(89f, 778f, 285f, 974f), 220, 2440, 616, 3.5f)
        val lower = deskMenuVertical(Rect(89f, 1415f, 603f, 1611f), 220, 2440, 616, 3.5f)
        assertEquals(DeskMenuVertical(false, 1002, 1410), first)
        assertEquals(DeskMenuVertical(true, 1387, 1139), lower)
        // 560 dpi: the popup's own gap is 28 px. Its edge stays 56 px from the unscaled icon.
        assertEquals(56, first.anchorY + 28 - 974)
        assertEquals(56, 1415 - (lower.anchorY - 28))
        val fractional = deskMenuVertical(Rect(80f, 400f, 230f, 550f), 100, 1600, 475, 2.7f)
        assertEquals(DeskMenuVertical(false, 571, 1007), fractional)
    }

    @Test fun liftChangesTheVisibleGapByHalfTheVerticalGrowth() {
        val app = DeskItem("Display", 0, 0)
        val folder = DeskItem("folder:1", 0, 0, members = listOf("Display", "Update"))
        fun gap(item: DeskItem): Float {
            val width = if (item.w == 1) 196f else 514f
            val height = if (item.h == 1) 196f else 514f
            val scale = deskFocusScale(item, width, 3.5f, 1f)
            val plate = Rect(0f, 800f, width, 800f + height)
            val position = deskMenuVertical(plate, 220, 2440, 616, 3.5f)
            return position.anchorY + 28 - plate.bottom - (scale - 1f) * height * .5f
        }
        assertEquals(45.5f, gap(app), .01f)
        assertEquals(52f, gap(app.copy(w = 2)), .01f)
        assertEquals(56f, gap(app.copy(h = 2)), .01f)
        assertEquals(45.5f, gap(app.copy(w = 2, h = 2)), .01f)
        assertEquals(56f, gap(folder), .01f)
        assertEquals(50.86f, gap(folder.copy(w = 2, h = 2)), .01f)
    }

    @Test fun folderUsesPageRowAndNarrowWindowsKeepBothInsetsWhenScrolling() {
        val plate = Rect(32f, 400f, 88f, 456f)
        assertEquals(DeskMenuVertical(false, 464, 264), deskMenuVertical(plate, 32, 736, 176, 1f, folderRow = 1))
        assertEquals(DeskMenuVertical(true, 392, 352), deskMenuVertical(plate, 32, 736, 176, 1f, folderRow = 2))
        assertEquals(DeskMenuVertical(false, 464, 264), deskMenuVertical(plate, 290, 736, 176, 1f, folderRow = 2))
        assertEquals(DeskMenuVertical(true, 392, 94), deskMenuVertical(plate, 290, 530, 176, 1f))
    }
}
