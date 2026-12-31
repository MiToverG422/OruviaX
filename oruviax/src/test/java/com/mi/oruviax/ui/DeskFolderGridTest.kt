package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskFolderGridTest {
    private val area = Rect(30f, 200f, 330f, 440f)
    private val page = DeskFolderGrid("folder", area, 3, 2, false, 3)

    @Test fun previewDotsNeverDisplaceIconsAndShortLastPagesUseFullSlots() {
        val members = List(39) { "child$it" }
        val density = Density(3.5f)
        for (rtl in listOf(false, true)) for ((w, h) in listOf(2 to 2, 2 to 1, 1 to 2)) {
            val plate = Rect(0f, 0f, if (w == 2) 514f else 196f, if (h == 2) 514f else 196f)
            val full = DeskItem("folder:1", 0, 0, w, h, members)
            val short = full.copy(members = members.take(3))
            fun slot(item: DeskItem, rank: Int, first: Int = 0) =
                item.memberBounds(rank, DeskStyle(), density, plate, rtl, first)
            assertEquals(slot(short, 0), slot(full, 0))
            assertEquals(slot(short, 2), slot(full, 2, 36))
            if (w != h) assertTrue(slot(full, 2).width < slot(full, 2, 36).width / 2)
            if (w == 2 && h == 2) {
                val hero = full.copy(style = 2)
                assertTrue(slot(hero, 0).width > slot(hero, 0, 12).width * 1.8f)
                assertEquals(slot(full, 0), slot(hero, 0, 12))
            }
        }
    }

    @Test fun lastIconUsesFirstLogicalCellAcrossFolderShapesAndDesktopProfiles() {
        val density = Density(3.5f)
        val progress = Animatable(0f)
        val shapes = listOf(1 to 1, 1 to 2, 2 to 1, 2 to 2)
        for (rtl in listOf(false, true)) for (columns in 3..5) for (corner in 0..2) {
            val style = DeskStyle(columns, iconSize = 100, corner = corner, hideLabels = columns == 5)
            val grid = deskGeometry(columns, 1099, density.density, style, 42, 9, rtl)
            for ((w, h) in shapes) for (pattern in 0..if (w * h == 4) 2 else 0) {
                val source = DeskItem("folder:1", 1, 2, w, h, listOf("A"), style = pattern)
                val target = DeskLayout(columns, listOf(source)).resolveLastItems().items.single()
                val motion = grid.lastItemChange(source, target, style, density, progress)
                val home = grid.localPlate(source)
                val slot = source.memberBounds(0, style, density, home, rtl)
                assertEquals(slot.translate(-home.topLeft), motion.from)
                assertEquals(grid.side, motion.to.width)
                assertEquals(grid.side, motion.to.height)
                assertEquals(0f, motion.to.top)
                val col = if (rtl) columns - 2 else 1
                val center = (col + .5f) * grid.cell.width
                assertEquals(center, home.left.roundToInt() + motion.to.center.x, .5f)
                assertTrue(!motion.from.isEmpty && motion.from.width == motion.from.height)
            }
        }
    }

    @Test fun excludesHeaderUsesLogicalPageAndClampsLastEmptyCell() {
        assertEquals(0, page.nearestRank(Offset(129f, 220f), 16))
        assertEquals(1, page.nearestRank(Offset(131f, 220f), 16))
        assertEquals(11, page.copy(page = 1).nearestRank(Offset(320f, 430f), 16))
        assertEquals(15, page.copy(page = 2).nearestRank(Offset(320f, 430f), 16))
        assertEquals(2, page.copy(rtl = true).nearestRank(Offset(50f, 220f), 16))
        assertEquals(-1, page.nearestRank(area.center, 0))
    }

    @Test fun hintUsesFortyFivePercentOfCellAndStopsAtBounds() {
        val middle = page.copy(page = 1)
        assertEquals(0, middle.edgeDirection(Offset(285f, 270f)))
        assertEquals(1, middle.edgeDirection(Offset(286f, 270f)))
        assertEquals(-1, middle.copy(rtl = true).edgeDirection(Offset(286f, 270f)))
        assertEquals(0, middle.edgeDirection(Offset(286f, 180f)))
        assertEquals(0, page.edgeDirection(Offset(60f, 290f)))
        assertEquals(0, page.copy(page = 2).edgeDirection(Offset(320f, 290f)))
    }

    private val desktop = DeskMetrics(4, Size(100f, 100f), 60f, 10f, false)
    private val editor = DeskEditor(listOf("A", "B", "C"), null, mutableStateOf(null)).apply {
        attach(desktop)
        commit(layout.merge(listOf("B"), "A"))
    }
    private val folder = editor.layout.items.single { it.folder }

    private fun openWithThirdIcon(): DeskDrag {
        val drag = checkNotNull(editor.startDrag("C", desktop.plate(checkNotNull(editor.item("C"))).center))
        drag.pointer = desktop.plate(folder).center
        editor.updateDrag(drag, 0)
        editor.updateDrag(drag, 800)
        assertEquals(folder.id, editor.folder)
        editor.folderBounds = area
        editor.folderGrid = page.copy(folderId = folder.id, pages = 1)
        drag.pointer = Offset(45f, 240f)
        editor.updateDrag(drag, 1100)
        return drag
    }

    @Test fun externalItemCanLandBeforeFirstIconWithoutCommittingEarly() {
        val drag = openWithThirdIcon()
        editor.updateDrag(drag, 1299)
        assertEquals(listOf("A", "B", "C"), editor.candidate.items.single().members)
        editor.updateDrag(drag, 1300)
        assertEquals(listOf("C", "A", "B"), editor.candidate.items.single().members)
        assertEquals(folder, editor.activeFolder)
        editor.finishDrag(drag, true)
        assertEquals(listOf("C", "A", "B"), editor.activeFolder?.members)
    }

    @Test fun dragOutKeepsPanelAndDropsTemporaryFolderOrder() {
        val drag = openWithThirdIcon()
        editor.updateDrag(drag, 1300)
        drag.pointer = Offset(350f, 150f)
        editor.updateDrag(drag, 1400)
        editor.updateDrag(drag, 1599)
        assertEquals(folder, editor.activeFolder)
        editor.updateDrag(drag, 1600)
        assertNull(editor.activeFolder)
        assertEquals(folder, editor.exitingFolder)
        assertEquals(folder, editor.candidate.items.single { it.folder })
    }

    @Test fun landingBoundsExcludeLabelsRespectPageAndMirrorWithRtl() {
        val panel = page.copy(page = 1, iconTop = 14f, iconSide = 56f)
        assertEquals(Rect(52f, 214f, 108f, 270f), panel.iconBounds(6))
        assertEquals(Rect(252f, 334f, 308f, 390f), panel.copy(rtl = true).iconBounds(9))
        assertNull(panel.iconBounds(5))
        assertNull(panel.iconBounds(12))
        assertNull(panel.copy(turning = true).iconBounds(6))
    }
}
