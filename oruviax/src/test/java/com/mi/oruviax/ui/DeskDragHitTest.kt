package com.mi.oruviax.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskDragHitTest {
    private val grid = DeskMetrics(4, Size(100f, 120f), 60f, 20f, false, labelReach = 36f)
    private val head = DeskItem("A", 0, 0)
    private val drag = DeskDrag(listOf(head), listOf(grid.plate(head)), grid.plate(head).center, null)

    @Test fun repeatedMoveAndFrameReuseHitsAndMisses() {
        val icons = DeskLayout.initial(4, List(39) { "tile-$it" }).items
        var reads = 0
        val layout = DeskLayout(4, object : AbstractList<DeskItem>() {
            override val size get() = icons.size
            override fun get(index: Int): DeskItem {
                reads++
                return icons[index]
            }
        })
        val point = grid.plate(icons.last()).center
        for (position in listOf(point, point + Offset(40f, 0f))) {
            reads = 0
            val expected = if (position == point) icons.last() else null
            assertEquals(expected, drag.targetAt(grid, layout, Offset.Zero, position))
            assertTrue(reads > 0)
            reads = 0
            assertEquals(expected, drag.targetAt(grid, layout, Offset.Zero, position))
            assertEquals(0, reads)
        }
    }

    @Test fun stationaryPointerTracksScrollingPreviewAndGridDirection() {
        val layout = DeskLayout.initial(4, listOf("A", "B", "C", "D", "E", "F", "G"))
        val point = Offset(150f, 50f)
        val scrolled = Offset(0f, -120f)
        assertEquals("B", drag.targetAt(grid, layout, Offset.Zero, point)?.id)
        assertEquals("F", drag.targetAt(grid, layout, scrolled, point)?.id)
        val preview = DeskLayout.initial(4, listOf("A", "F", "C", "D", "E", "B", "G"))
        assertEquals("B", drag.targetAt(grid, preview, scrolled, point)?.id)
        val rtl = DeskMetrics(4, grid.cell, 60f, 20f, true)
        assertEquals("G", drag.targetAt(rtl, preview, scrolled, point)?.id)
    }

    @Test fun unchangedPlacementStillChecksVisibilityAndRelease() {
        val desk = DeskEditor(listOf("A", "B"), null, mutableStateOf(null)).apply { attach(grid) }
        val moving = checkNotNull(desk.startDrag("A", grid.plate(head).center))
        moving.pointer = Offset(350f, 50f)
        desk.viewportBottom = 300f
        desk.updateDrag(moving, 0)
        assertEquals(head.copy(x = 3), moving.dropHint)
        desk.viewportBottom = 30f
        desk.updateDrag(moving, 10)
        assertNull(moving.dropHint)
        desk.viewportBottom = 300f
        desk.updateDrag(moving, 20)
        assertEquals(head.copy(x = 3), moving.dropHint)
        moving.pointer = Offset(110f, 50f)
        desk.updateDrag(moving, 30)
        assertNull(moving.dropHint)
        desk.updateDrag(moving, 40, release = true)
        desk.finishDrag(moving, true)
        assertEquals(head.copy(x = 1), desk.item("A"))
    }

    @Test fun cellLocalAnchorIncludesCaptionButNeverBleedsIntoAnotherCell() {
        for (w in 1..2) for (h in 1..2) {
            val item = DeskItem("B", 1, 4, w, h)
            val region = grid.touchRegion(item)
            assertEquals(grid.touchBounds(item), region.translate(grid.cellBounds(item).topLeft))
            val layout = DeskLayout(4, listOf(item))
            val cell = grid.cellBounds(item)
            assertEquals(item, grid.hit(Offset(cell.center.x, cell.bottom - 1f), layout))
            assertNull(grid.hit(Offset(cell.center.x, cell.bottom), layout))
        }
    }
}
