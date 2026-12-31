package com.mi.oruviax.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskFolderLandingTest {
    @Test fun onlyAcceptedWorkspaceFoldersUseTheRipple() {
        val grid = DeskMetrics(4, Size(100f, 100f), 60f, 10f, false)
        val desk = DeskEditor(listOf("A", "B", "C"), null, mutableStateOf(null)).apply {
            attach(grid)
            commit(layout.merge(listOf("B"), "A"))
        }
        val folder = desk.layout.items.single { it.folder }
        fun drag(item: DeskItem) = checkNotNull(desk.startDrag(item.id, grid.plate(item).center))

        val cancelled = drag(folder)
        assertFalse(cancelled.landsAsFolder(desk))
        desk.cancelGesture()
        assertFalse(cancelled.landsAsFolder(desk))
        desk.cancel()

        val moved = drag(folder)
        desk.preview = desk.layout.move(moved.ids, 0, 1)
        desk.finishDrag(moved, accepted = true)
        assertTrue(moved.landsAsFolder(desk))
        desk.cancel()

        val app = drag(checkNotNull(desk.item("C")))
        app.hover = folder.id
        desk.finishDrag(app, accepted = true)
        assertTrue("C" in checkNotNull(desk.item(folder.id)).members)
        assertFalse(app.landsAsFolder(desk))
    }

    @Test fun compactAndExtendedTranslationsFinishWithTheScale() {
        assertEquals(.632f, DeskFolderLanding.duration, 0f)
        for (small in listOf(true, false)) {
            assertEquals(0f, DeskFolderLanding.translation(0f, small), 0f)
            assertEquals(1f, DeskFolderLanding.translation(.632f, small), 0f)
            assertEquals(1f, DeskFolderLanding.translation(.7f, small), 0f)
        }
        assertEquals(.83847f, DeskFolderLanding.translation(.316f, true), .001f)
        assertEquals(.875f, DeskFolderLanding.translation(.316f, false), .00001f)
    }

    @Test fun longFolderShrinksFromLiveScaleThenOvershootsWithoutChangingAspect() {
        val start = Offset(204f, 102f)
        val end = Offset(200f, 100f)
        fun extent(t: Float, tablet: Boolean = false) =
            DeskFolderLanding.extent(t, start, Size(200f, 100f), end, tablet)

        assertEquals(start, extent(0f))
        assertEquals(184.44017f, extent(.0895f).x, .0001f)
        assertEquals(182.06602f, extent(.0895f, tablet = true).x, .0001f)
        assertEquals(Offset(180f, 90f), extent(.179f))
        assertEquals(200.87081f, extent(.4055f).x, .0001f)
        assertEquals(203.04140f, extent(.4055f, tablet = true).x, .0001f)
        assertEquals(extent(.4055f).x, 2 * extent(.4055f).y, .0001f)
        assertEquals(end, extent(.632f))
        assertEquals(end, extent(.8f))
    }
}
