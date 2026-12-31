package com.mi.oruviax.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskGestureStateTest {
    private val grid = DeskMetrics(4, Size(100f, 100f), 60f, 10f, false)
    private val desk = DeskEditor(listOf("A", "B", "C"), null, mutableStateOf(null)).apply {
        attach(grid)
        commit(layout.merge(listOf("B"), "A"))
    }
    private val folder = desk.layout.items.single { it.folder }
    private val panel = Rect(30f, 100f, 370f, 200f)
    private val left = Rect(70f, 120f, 130f, 180f)
    private val right = Rect(170f, 120f, 230f, 180f)

    // An attached, root-level child only needs its bounds for a hit test.
    private fun child(bounds: Rect): LayoutCoordinates {
        val type = LayoutCoordinates::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            when (method.name) {
                "isAttached" -> true
                "getParentLayoutCoordinates", "getParentCoordinates" -> null
                "localBoundingBoxOf" -> bounds
                else -> error("Unexpected coordinate query: ${method.name}")
            }
        } as LayoutCoordinates
    }

    private fun dragFromFolder(): DeskDrag {
        desk.openFolder(folder.id)
        desk.folderBounds = panel
        desk.children["A"] = child(left)
        desk.children["B"] = child(right)
        desk.hold("A")
        return checkNotNull(desk.startDrag("A", left.center))
    }

    private fun namedFolder(span: Int = 1): DeskLayout {
        val named = desk.layout.rename(folder.id, "Tools").style(folder.id, 2)
        desk.commit(checkNotNull(named.resize(folder.id, span, span)))
        return desk.layout
    }

    private fun assertSourcePreview(before: DeskLayout) {
        assertNull(desk.activeFolder)
        assertEquals(before, desk.layout)
        val source = before.items.single { it.id == folder.id }
        val held = desk.candidate.items.single { it.id == folder.id }
        assertTrue(held.folder)
        assertEquals(listOf("B"), held.members)
        assertEquals(source.x to source.y, held.x to held.y)
        assertEquals(source.w to source.h, held.w to held.h)
        assertEquals(source.title, held.title)
        assertEquals(source.style, held.style)
        assertEquals(desk.ids.sorted(), desk.candidate.items.flatMap { it.members }.sorted())
    }

    private fun dragToVacantRow(before: DeskLayout): DeskDrag {
        val drag = dragFromFolder()
        drag.pointer = Offset(250f, 240f)
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 300)
        assertSourcePreview(before)
        return drag
    }

    @Test fun resetDiscardsPendingDragAndRebuildsTheCurrentGrid() {
        val original = namedFolder(2)
        val drag = dragToVacantRow(original)
        val before = desk.gestureId
        desk.resetLayout()
        desk.finishDrag(drag, accepted = true)
        assertTrue(desk.gestureId > before)
        assertNull(desk.drag)
        assertNull(desk.folder)
        assertNull(desk.exitingFolder)
        assertNull(desk.preview)
        assertTrue(!desk.editing && desk.selected.isEmpty())
        assertEquals(DeskLayout.initial(grid.columns, desk.ids), desk.candidate)
    }

    @Test fun stationaryDragKeepsTheLastChildInItsFolderUntilRelease() {
        val before = namedFolder()
        val drag = dragToVacantRow(before)
        desk.updateDrag(drag, 1500)
        assertSourcePreview(before)
        assertEquals(DeskItem("A", 2, 2), desk.candidate.items.single { it.id == "A" })
        desk.updateDrag(drag, 1516, release = true)
        desk.finishDrag(drag, true)
        assertNull(desk.preview)
        assertNull(desk.item(folder.id))
        assertEquals(DeskItem("B", 0, 0), desk.item("B"))
        assertEquals(DeskItem("A", 2, 2), desk.item("A"))
        assertEquals(listOf(grid.plate(checkNotNull(desk.item("A")))), drag.destination)
    }

    @Test fun quickReleaseBeforeTheExitTimerCommitsOnlyTheFinalLayout() {
        val before = namedFolder(span = 2)
        val drag = dragFromFolder()
        drag.pointer = Offset(250f, 240f)
        desk.updateDrag(drag, 100)
        assertEquals(before, desk.candidate)
        desk.updateDrag(drag, 116, release = true)
        desk.finishDrag(drag, true)
        assertEquals(listOf("B"), desk.exitingFolder?.members)
        assertEquals(before.move(listOf("A"), 2, 2), desk.layout)
        assertEquals(desk.layout, DeskCodec.decode(DeskCodec.encode(desk.layout), grid.columns, desk.ids))
    }

    @Test fun repeatedlyCrossingTheFarCornerKeepsTheLargeSourcePlate() {
        val before = namedFolder(span = 2)
        val source = before.items.single { it.folder }
        val drag = dragToVacantRow(before)
        repeat(3) { pass ->
            val time = 400L + pass * 200L
            drag.pointer = grid.plate(source).bottomRight - Offset(8f, 8f)
            desk.updateDrag(drag, time)
            assertEquals(source.id, drag.hover)
            assertTrue(desk.candidate.items.single { it.id == source.id }.folder)
            assertEquals(before, desk.layout)
            drag.pointer = Offset(250f, 240f)
            desk.updateDrag(drag, time + 100)
            assertNull(drag.hover)
            assertSourcePreview(before)
        }
        desk.updateDrag(drag, 1100, release = true)
        desk.finishDrag(drag, true)
        assertNull(desk.item(source.id))
        assertEquals(DeskItem("B", 0, 0), desk.item("B"))
        assertEquals(DeskItem("A", 2, 2), desk.item("A"))
    }

    @Test fun returningToSmallSourceRestartsItsAlarmWithoutRecreatingTheFolder() {
        val before = namedFolder()
        val drag = dragToVacantRow(before)
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 400)
        desk.updateDrag(drag, 1350)
        assertEquals(.5f, drag.sourcePlateAlpha, .001f)
        assertNull(desk.folder)
        drag.pointer = Offset(250f, 240f)
        desk.updateDrag(drag, 1400)
        assertSourcePreview(before)
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 1500)
        assertEquals(1f, drag.sourcePlateAlpha, 0f)
        desk.updateDrag(drag, 2899)
        assertNull(desk.folder)
        desk.updateDrag(drag, 2900)
        assertEquals(folder.id, desk.folder)
        desk.finishDrag(drag, true)
        assertEquals(before, desk.layout)
        assertNull(desk.replacing)
    }

    @Test fun movingFromAnEmptyCellToAnotherAppCreatesADistinctFolder() {
        val before = namedFolder()
        val drag = dragToVacantRow(before)
        drag.pointer = grid.plate(checkNotNull(desk.item("C"))).center
        desk.updateDrag(drag, 400)
        assertEquals("C", drag.hover)
        assertSourcePreview(before)
        desk.updateDrag(drag, 416, release = true)
        desk.finishDrag(drag, true)
        val created = desk.layout.items.single { it.folder }
        assertTrue(created.id != folder.id)
        assertEquals(listOf("C", "A"), created.members)
        assertEquals(DeskItem("B", 0, 0), desk.item("B"))
        assertEquals(desk.ids.sorted(), desk.layout.items.flatMap { it.members }.sorted())
    }

    @Test fun cancellingExtractionRestoresTheLargeFolderAndIgnoresLateUp() {
        val before = namedFolder(span = 2)
        val drag = dragToVacantRow(before)
        desk.cancelGesture()
        assertNull(desk.preview)
        assertEquals(before.items.single { it.folder }, desk.activeFolder)
        assertTrue(drag.returning)
        assertEquals(listOf(left), drag.destination)
        desk.updateDrag(drag, 400, release = true)
        desk.finishDrag(drag, true)
        assertEquals(before, desk.layout)
    }

    private fun checkBatchExtraction(before: DeskLayout) {
        desk.multi()
        desk.toggle("C")
        val drag = dragToVacantRow(before)
        assertEquals(listOf("A", "C"), drag.ids)
        desk.updateDrag(drag, 500, release = true)
        desk.finishDrag(drag, true)
        assertEquals(listOf(DeskItem("B", 0, 0), DeskItem("A", 2, 2), DeskItem("C", 3, 2)),
            desk.layout.items)
        assertTrue(desk.selected.isEmpty())
    }

    @Test fun extractingOneChildWithADesktopIconKeepsTheSourceUntilRelease() {
        checkBatchExtraction(namedFolder())
    }

    @Test fun extractingTwoOfThreeChildrenKeepsTheSourceUntilRelease() {
        desk.commit(desk.layout.merge(listOf("C"), folder.id))
        checkBatchExtraction(namedFolder(span = 2))
    }

    private fun hoverFolder(): DeskDrag {
        val drag = checkNotNull(desk.startDrag("C", grid.plate(checkNotNull(desk.item("C"))).center))
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 899)
        assertNull(desk.folder)
        desk.updateDrag(drag, 900)
        assertEquals(folder.id, desk.folder)
        desk.folderBounds = panel
        return drag
    }

    @Test fun releaseAwayFromAutoOpenedFolderDuringAnimationUsesGrid() {
        val drag = hoverFolder()
        drag.pointer = Offset(350f, 240f)
        desk.updateDrag(drag, 950, release = true)
        desk.finishDrag(drag, accepted = true)
        assertNull(desk.folder)
        assertEquals(folder, desk.item(folder.id))
        assertEquals(DeskItem("C", 3, 2), desk.item("C"))
    }

    @Test fun releaseOnOriginalHotspotWhileFolderOpensStillMerges() {
        val drag = hoverFolder()
        desk.updateDrag(drag, 950, release = true)
        desk.finishDrag(drag, accepted = true)
        assertEquals(listOf("A", "B", "C"), desk.layout.items.single().members)
    }

    @Test fun sortingMixedSelectionBringsDesktopMemberAlongAtomically() {
        desk.hold("C")
        desk.multi()
        val drag = dragFromFolder()
        drag.pointer = right.center
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 300, release = true)
        assertEquals(folder, desk.item(folder.id))
        assertEquals(listOf("A", "C"), desk.selected)
        desk.finishDrag(drag, accepted = true)
        assertEquals(listOf("B", "A", "C"), desk.layout.items.single().members)
        assertTrue(desk.selected.isEmpty())
    }

    @Test fun sameNeighbourCanBeCrossedAgainAfterItsPositionChanges() {
        val drag = dragFromFolder()
        drag.pointer = right.center
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 299)
        assertEquals(desk.layout, desk.candidate)
        desk.updateDrag(drag, 300)
        assertEquals(listOf("B", "A"), desk.candidate.items.single { it.folder }.members)
        desk.children["B"] = child(left)
        desk.children["A"] = child(right)
        desk.updateDrag(drag, 500)
        drag.pointer = left.center
        desk.updateDrag(drag, 600)
        desk.updateDrag(drag, 800, release = true)
        desk.finishDrag(drag, accepted = true)
        assertEquals(folder, desk.item(folder.id))
    }

    @Test fun rejectedDropRestoresFolderAndFliesBackToOriginalChild() {
        val drag = dragFromFolder()
        drag.pointer = grid.plate(checkNotNull(desk.item("C"))).center
        desk.updateDrag(drag, 100, release = true)
        assertNull(desk.folder)
        assertEquals("C", drag.hover)
        desk.children.clear()
        desk.finishDrag(drag, accepted = false)
        assertEquals(folder, desk.activeFolder)
        assertNull(drag.hover)
        assertEquals(listOf(left), drag.destination)
    }

    @Test fun cancelInvalidatesOutstandingDragAndDiscardsItsPreview() {
        val original = desk.layout
        val drag = dragFromFolder()
        val gesture = desk.gestureId
        drag.pointer = Offset(350f, 240f)
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 300)
        assertTrue(desk.candidate != original)
        desk.cancel()
        assertTrue(gesture != desk.gestureId)
        desk.updateDrag(drag, 320, release = true)
        desk.finishDrag(drag, accepted = true)
        assertEquals(original, desk.layout)
        assertEquals(folder, desk.activeFolder)
        assertNull(desk.drag)
        assertNull(desk.preview)
    }

    @Test fun briefFolderEdgeExcursionResetsTheExitTimer() {
        val drag = dragFromFolder()
        val outside = Offset(350f, 240f)
        drag.pointer = outside
        desk.updateDrag(drag, 100)
        desk.updateDrag(drag, 299)
        assertEquals(folder, desk.activeFolder)
        drag.pointer = left.center
        desk.updateDrag(drag, 300)
        drag.pointer = outside
        desk.updateDrag(drag, 310)
        desk.updateDrag(drag, 509)
        assertEquals(folder, desk.activeFolder)
        desk.updateDrag(drag, 510)
        assertNull(desk.activeFolder)
        assertEquals(folder, desk.item(folder.id))
    }

    @Test fun backReturnsTheArtworkButInvalidatesAnyLaterPointerUp() {
        val original = desk.layout
        val drag = hoverFolder()
        val gesture = desk.gestureId
        desk.cancelGesture()
        assertTrue(gesture != desk.gestureId)
        assertTrue(drag.returning)
        assertEquals(drag.sources, drag.destination)
        assertNull(drag.hover)
        assertNull(desk.folder)
        desk.updateDrag(drag, 1000, release = true)
        desk.finishDrag(drag, accepted = true)
        assertEquals(original, desk.layout)
        assertNull(desk.startDrag("C", Offset.Zero))
    }

    @Test fun landingTracksTheNewThumbnailAfterPlacementAndRejectsAStaleSlot() {
        val drag = checkNotNull(desk.startDrag("C", grid.plate(checkNotNull(desk.item("C"))).center))
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 100, release = true)
        desk.finishDrag(drag, accepted = true)
        val slot = Rect(52f, 25f, 64f, 37f)
        desk.previewChildren["C"] = child(slot)
        assertEquals(slot, desk.landingRect(drag, 0))
        desk.previewChildren["C"] = child(right)
        assertEquals(grid.plate(folder).center, desk.landingRect(drag, 0).center)
    }

    @Test fun springsKeepTheSameMomentumAcrossRefreshRates() {
        fun sample(hz: Int, response: Float, bounce: Float): DeskSpring {
            val spring = DeskSpring(Offset(-60f, 250f))
            spring.velocity = Offset(500f, -150f)
            repeat(hz / 20) { spring.advance(Offset(320f, 100f), 1f / hz, response, bounce) }
            return spring
        }
        for ((response, bounce) in listOf(.05f to .05f, .4f to .12f, .45f to .2f, .5f to 0f)) {
            val slow = sample(60, response, bounce)
            val fast = sample(120, response, bounce)
            assertTrue((slow.value - fast.value).getDistance() < .01f)
            assertTrue((slow.velocity - fast.velocity).getDistance() < .1f)
        }
    }

    @Test fun droppingOnOwnFolderRestoresNameStyleAndOrderEvenAfterPreview() {
        desk.commit(desk.layout.rename(folder.id, "Work").style(folder.id, 2))
        val before = desk.layout
        val drag = dragFromFolder()
        drag.pointer = Offset(260f, 330f)
        desk.updateDrag(drag, 100L)
        desk.updateDrag(drag, 500L)
        desk.updateDrag(drag, 900L)
        assertNull(desk.folder)
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 1100L, release = true)
        assertEquals(folder.id, drag.hover)
        desk.finishDrag(drag, true)
        assertEquals(before, desk.layout)
        assertNull(desk.preview)
    }

    @Test fun ownFolderDropAddsOnlyTheExternalSelection() {
        desk.openFolder(folder.id)
        desk.folderBounds = panel
        desk.children["A"] = child(left)
        desk.multi()
        desk.selected = listOf("A", "C")
        val drag = checkNotNull(desk.startDrag("A", left.center))
        drag.pointer = grid.plate(folder).center
        desk.updateDrag(drag, 200L, release = true)
        desk.finishDrag(drag, true)
        assertEquals(listOf("A", "B", "C"), desk.layout.items.single().members)
    }

    @Test fun editingRowsAreBoundedByViewportAndExistingContent() {
        desk.viewportTop = 300f
        desk.viewportBottom = 860f
        assertEquals(6, desk.editRows)
        desk.commit(desk.layout.move(listOf("C"), 2, 8))
        assertEquals(11, desk.editRows)
    }

    @Test fun blankDropUsesTheVisibleGridWithoutAnEarlierMove() {
        desk.viewportBottom = 610f
        val drag = checkNotNull(desk.startDrag("C", grid.plate(checkNotNull(desk.item("C"))).center))
        drag.pointer = Offset(250f, 555f)
        desk.updateDrag(drag, 300L, release = true)
        desk.finishDrag(drag, true)
        assertEquals(5, desk.item("C")?.y)
    }

    @Test fun quickDropInsideFolderCommitsBeforeAlarmAndTargetsTheNewSlot() {
        val drag = dragFromFolder()
        desk.folderGrid = DeskFolderGrid(folder.id, Rect(50f, 100f, 350f, 200f), 3, 1, false, 1,
            iconSide = 60f, iconTop = 20f)
        drag.pointer = right.center
        desk.updateDrag(drag, 100)
        assertEquals(desk.layout, desk.candidate)
        desk.updateDrag(drag, 116, release = true)
        assertEquals(folder, desk.item(folder.id))
        assertEquals(listOf("B", "A"), desk.candidate.items.single { it.folder }.members)
        desk.finishDrag(drag, accepted = true)
        assertEquals(listOf("B", "A"), desk.item(folder.id)?.members)
        // The previous child is still measured at the old slot in this frame.
        assertEquals(right, desk.landingRect(drag, 0))
        assertTrue(drag.folderResponses.getValue("B") >= .30f)
    }
}
