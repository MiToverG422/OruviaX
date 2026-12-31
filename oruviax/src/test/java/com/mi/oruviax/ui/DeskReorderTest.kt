package com.mi.oruviax.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskReorderTest {
    private val grid = DeskMetrics(4, Size(100f, 100f), 60f, 10f, false)
    private val desk = DeskEditor(listOf("A", "B", "C"), null, mutableStateOf(null)).apply {
        attach(grid)
    }

    private fun drag() = checkNotNull(desk.startDrag("A", grid.plate(checkNotNull(desk.item("A"))).center))

    private fun DeskDrag.move(x: Float, t: Long, up: Boolean = false) {
        pointer = Offset(x, 40f)
        desk.updateDrag(this, t, release = up)
    }

    @Test fun occupiedCellWaitsAndRemembersDirectionThenVacatedCentreIsSafe() {
        val drag = drag()
        drag.move(110f, 100)
        drag.move(190f, 499)
        assertNull(desk.preview)
        drag.move(190f, 500)
        assertEquals(DeskItem("B", 2, 0), desk.candidate.items.single { it.id == "B" })
        drag.move(150f, 520, true)
        assertNull(drag.hover)
        desk.finishDrag(drag, true)
        assertEquals(DeskItem("A", 1, 0), desk.item("A"))
        assertEquals(DeskItem("C", 3, 0), desk.item("C"))
    }

    @Test fun targetTracksTemporaryPositionWhenAMovedNeighbourReceivesTheDrop() {
        val drag = drag()
        drag.move(110f, 100)
        drag.move(110f, 500)
        drag.move(250f, 550, true)
        assertEquals("B", drag.hover)
        desk.finishDrag(drag, true)
        val folder = desk.layout.items.single { it.folder }
        assertEquals(2, folder.x)
        assertEquals(listOf("B", "A"), folder.members)
        assertEquals(DeskItem("C", 3, 0), desk.item("C"))
    }

    @Test fun anEmptyCellWinsImmediatelyAndQuickReleaseFlushesPendingReorder() {
        val drag = drag()
        drag.move(110f, 0)
        drag.move(350f, 10)
        assertEquals(DeskItem("A", 3, 0), desk.candidate.items.single { it.id == "A" })
        drag.move(110f, 20)
        drag.move(110f, 30, true)
        desk.finishDrag(drag, true)
        assertEquals(DeskItem("A", 1, 0), desk.item("A"))
        assertEquals(DeskItem("B", 2, 0), desk.item("B"))
    }

    @Test fun onlyTheBatchHeadCanOutlineAnAvailableUnclampedCell() {
        desk.viewportBottom = 300f
        desk.multiple = true
        desk.selected = desk.ids
        val drag = drag()
        drag.move(150f, 0) // B is a hidden follower, but its source is still occupied.
        assertNull(drag.dropHint)
        drag.move(350f, 100)
        assertEquals(DeskItem("A", 3, 0), drag.dropHint)
        drag.pointer = Offset(350f, 340f)
        desk.updateDrag(drag, 200)
        assertNull(drag.dropHint)
        drag.pointer = Offset(350f, 240f)
        desk.updateDrag(drag, 300)
        assertEquals(DeskItem("A", 3, 2), drag.dropHint)
        desk.finishDrag(drag, false)
        assertNull(drag.dropHint)
    }

    @Test fun outlineHidesWhileHoveringAndDuringAReorder() {
        desk.viewportBottom = 300f
        val drag = drag()
        drag.move(350f, 0)
        assertEquals(DeskItem("A", 3, 0), drag.dropHint)
        drag.move(150f, 50)
        assertEquals("B", drag.hover)
        assertNull(drag.dropHint)
        drag.move(110f, 100)
        assertNull(drag.dropHint)
        drag.move(110f, 500)
        assertNull(drag.dropHint)
    }

    @Test fun expandedIconUsesItsWholeRectangleAndSmallEdgeAllowance() {
        desk.commit(desk.layout.resize("B", 2, 1))
        val drag = drag()
        drag.move(121f, 100)
        assertEquals("B", drag.hover)
        drag.move(281f, 110)
        assertNull(drag.hover)
        drag.move(280.5f, 120, true)
        assertEquals("B", drag.hover)
        desk.finishDrag(drag, true)
        assertEquals(listOf("B", "A"), desk.layout.items.single { it.folder }.members)
    }

    @Test fun folderReorderUsesVelocityAndCancelsStaleAlarms() {
        val alarm = DeskReorderAlarm()
        val point = Offset(150f, 40f)
        val later = Offset(300f, 40f)
        alarm.schedule(1 to 0, point, 0, false, true) { DeskDirection(1, 0) }
        assertFalse(alarm.due(point, 99, false))
        assertTrue(alarm.due(point, 100, false))
        alarm.schedule(2 to 0, later, 200, false, true) { DeskDirection(1, 0) }
        assertFalse(alarm.due(later, 499, false))
        assertTrue(alarm.due(later, 500, false))
        alarm.schedule(0 to 1, later, 510, false, true) { DeskDirection(0, 1) }
        alarm.cancel()
        assertFalse(alarm.due(later, 1000, true))
    }

    @Test fun batchPushesAWholeChainAndLeadingNeighbourMovesFirst() {
        val original = DeskLayout.initial(4, listOf("A", "B", "C", "D"))
        val next = original.move(listOf("C", "D"), 0, 0, DeskDirection(1, 0))!!
        assertEquals(listOf("C", "D", "A", "B"), next.items.map { it.id })
        val responses = deskReorderResponses(original, next, setOf("C", "D"))
        assertEquals(.34f, responses.getValue("B"), .0001f)
        assertEquals(.38f, responses.getValue("A"), .0001f)
        assertNull(responses["C"])
    }

    @Test fun motionSamplesExcludeZeroesPerAxisAndDoNotLeakAfterPointerChange() {
        val motion = DeskMotionSamples()
        motion.add(Offset.Zero, 0)
        motion.add(Offset(10f, 0f), 10)
        motion.add(Offset(10f, -40f), 20)
        motion.add(Offset(30f, -40f), 30)
        motion.add(Offset(50f, -10f), 32)
        assertEquals(Offset(1500f, -4000f), motion.velocity(Offset.Zero))
        repeat(5) { motion.add(Offset(50f, -10f), 42L + it * 10L) }
        assertEquals(Offset.Zero, motion.velocity(Offset(99f, 0f)))
        motion.reset()
        assertEquals(Offset(12f, 7f), motion.velocity(Offset(12f, 7f)))
    }

    @Test fun folderDropIsNormalizedAndEndsAtSixHundredMilliseconds() {
        assertEquals(0f, deskFolderDropProgress(0f), 0f)
        assertTrue(deskFolderDropProgress(.3f) in 0.90f..0.92f)
        assertEquals(1f, deskFolderDropProgress(.6f), 0f)
        assertEquals(1f, deskFolderDropProgress(1f), 0f)
    }

    @Test fun folderIconAlphaSettlesIndependentlyFromDropBounds() {
        assertEquals(0f, deskFolderIconProgress(0f), 0f)
        assertEquals(.49911307f, deskFolderIconProgress(.08f), .000001f)
        assertEquals(.98639915f, deskFolderIconProgress(.3f), .000001f)
        assertTrue(deskFolderIconProgress(.455f) < 1f)
        assertEquals(1f, deskFolderIconProgress(.46f), 0f)
        assertTrue(deskFolderDropProgress(.46f) < 1f)
    }
}
