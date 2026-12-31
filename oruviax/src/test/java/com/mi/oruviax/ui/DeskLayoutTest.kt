package com.mi.oruviax.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskLayoutTest {
    private val ids = listOf("A", "B", "C", "D", "E", "F")
    private val original = DeskLayout.initial(4, ids)

    private fun DeskLayout.tile(id: String) = items.single { it.id == id }
    private fun DeskLayout.at(x: Int, y: Int) = items.single { it.x == x && it.y == y }.id

    @Test fun removedFeatureLeavesOtherCellsAndFolderOrderIntact() {
        val retired = "NotiPanel"
        val desktop = ONextBoxFeature.Desktop.name
        val sidebar = ONextBoxFeature.SmartSidebar.name
        val camera = ONextBoxFeature.Camera.name
        val current = listOf(desktop, sidebar, camera)
        val wide = DeskItem(desktop, 1, 0, 2, 1)
        val folder = DeskItem("folder:1", 0, 2, 2, 2, listOf(sidebar, camera), "Apps", 1)
        fun upgrade(vararg items: DeskItem): DeskLayout {
            val saved = DeskCodec.encode(DeskLayout(4, items.toList()))
            return DeskCodec.decode(saved, 4, current)
        }
        val expected = DeskLayout(4, listOf(wide, folder))
        assertEquals(expected, upgrade(DeskItem(retired, 0, 0), wide, folder))
        assertEquals(expected, upgrade(wide, folder.copy(members = listOf(sidebar, retired, camera))))
        val pair = folder.copy(members = listOf(retired, sidebar))
        val single = DeskItem(camera, 3, 3)
        assertEquals(listOf(wide, DeskItem(sidebar, 0, 2), single), upgrade(wide, pair, single).items)
    }

    @Test fun newFolderInheritsReceiverSpanButNeverThePickedSpan() {
        for ((w, h) in listOf(1 to 1, 1 to 2, 2 to 1, 2 to 2)) {
            val items = listOf(DeskItem("A", 0, 0, w, h), DeskItem("B", 2, 0, 3 - w, 3 - h))
            val folder = checkNotNull(DeskLayout(4, items).merge(listOf("B"), "A")).items.single()
            assertEquals(w to h, folder.w to folder.h)
            assertEquals(listOf("A", "B"), folder.members)
        }
    }

    private fun checkGrid(layout: DeskLayout, expected: List<String>) {
        val occupied = mutableSetOf<Pair<Int, Int>>()
        assertEquals(expected.sorted(), layout.items.flatMap { it.members }.sorted())
        assertEquals(layout.items.size, layout.items.map { it.id }.distinct().size)
        assertEquals(layout.items.sortedWith(compareBy<DeskItem> { it.y }.thenBy { it.x }), layout.items)
        for (item in layout.items) {
            if (item.folder) assertFalse(item.id in expected)
            else assertEquals(listOf(item.id), item.members)
            assertTrue(item.w in 1..2 && item.h in 1..2)
            assertTrue(item.x >= 0 && item.x + item.w <= layout.columns && item.y >= 0)
            for (y in item.y until item.y + item.h) for (x in item.x until item.x + item.w) {
                assertTrue("Overlapping cell ($x, $y) in $layout", occupied.add(x to y))
            }
        }
        assertEquals(layout, layout.fit(layout.columns, expected))
    }

    @Test fun adjacentDropSwapsAndAnEmptyDropLeavesTheOldCellVacant() {
        val swapped = original.move(listOf("C"), 1, 0)!!
        assertEquals(listOf("A", "C", "B", "D", "E", "F"), swapped.items.map { it.id })
        val moved = swapped.move(listOf("E"), 2, 8)!!
        assertEquals("E", moved.at(2, 8))
        assertFalse(moved.items.any { it.x == 0 && it.y == 1 })
        assertEquals("F", moved.at(1, 1))
        assertEquals(DeskLayout.initial(4, ids), original)
        checkGrid(moved, ids)
    }

    @Test fun rightEdgeResizeShiftsLeftAndKeepsTheWholeFootprintClear() {
        val big = original.resize("D", 2, 2)!!
        assertEquals(DeskItem("D", 2, 0, 2, 2), big.tile("D"))
        assertEquals("A", big.at(0, 0))
        checkGrid(big, ids)
        val shrunk = big.resize("D", 1, 1)!!
        assertEquals(big.items.filterNot { it.id == "D" }, shrunk.items.filterNot { it.id == "D" })
        checkGrid(shrunk, ids)
    }

    @Test fun expandingPushesTheAdjacentChainBeforeLookingForAnotherRow() {
        val row = DeskLayout.initial(4, listOf("A", "B", "C")).resize("A", 2, 1)!!
        assertEquals("B", row.at(2, 0))
        assertEquals("C", row.at(3, 0))
        val blocked = original.resize("A", 2, 1)!!
        assertEquals("B", blocked.at(1, 1))
        assertEquals("F", blocked.at(1, 2))
        assertEquals("D", blocked.at(3, 0))
        checkGrid(blocked, ids)
        assertEquals(DeskDirection(1, 0), DeskDirection.from(10f, 5f))
        assertEquals(DeskDirection(1, -1), DeskDirection.from(10f, -6f))
        assertEquals(DeskDirection(0, 1), DeskDirection.from(5f, 10f))
    }

    @Test fun swappingAFullBlockReusesAllVacatedCellsInOrder() {
        val desk = DeskLayout(4, listOf(
            DeskItem("A", 0, 0, 2, 2), DeskItem("B", 2, 0), DeskItem("C", 3, 0),
            DeskItem("D", 2, 1), DeskItem("E", 3, 1), DeskItem("F", 1, 4),
        ))
        val moved = desk.move(listOf("A"), 3, 0)!!
        assertEquals("A", moved.at(2, 0))
        assertEquals(listOf("B", "C", "D", "E"), listOf(
            moved.at(0, 0), moved.at(1, 0), moved.at(0, 1), moved.at(1, 1),
        ))
        assertEquals(desk.tile("F"), moved.tile("F"))
        checkGrid(moved, ids)
    }

    @Test fun headLeadsTheSelectionAcrossRowsWithoutDuplicatingAnIcon() {
        val selected = listOf("F", "B", "C")
        val moved = original.move(selected, 3, 0)!!
        assertEquals(selected, listOf(moved.at(3, 0), moved.at(0, 1), moved.at(1, 1)))
        checkGrid(moved, ids)
    }

    @Test fun namedFolderSurvivesMoveResizeReorderAndMergeThenCollapsesOnExtraction() {
        val created = original.merge(listOf("C", "A"), "B")!!
        val folder = created.items.single { it.folder }
        assertEquals(listOf("B", "C", "A"), folder.members)
        val id = folder.id
        val edited = created.rename(id, "  工具  ").style(id, 2).resize(id, 2, 2)!!
            .move(listOf(id), 3, 4)!!.merge(listOf("F"), id)!!
        assertEquals(DeskItem(id, 2, 4, 2, 2, listOf("B", "C", "A", "F"), "工具", 2), edited.tile(id))
        val sorted = edited.sortInFolder(id, listOf("A", "B", "C", "F"))
        assertEquals(listOf("A", "B", "C", "F"), sorted.tile(id).members)
        assertEquals(sorted, sorted.sortInFolder(id, listOf("A", "A", "C", "F")))
        assertEquals(sorted, sorted.sortInFolder(id, listOf("B")))
        assertEquals(sorted, sorted.style(id, 3))
        val extracted = sorted.move(listOf("C", "A", "F"), 0, 2)!!
        assertEquals(DeskItem("B", 2, 4), extracted.tile("B"))
        assertFalse(extracted.items.any { it.folder })
        checkGrid(extracted, ids)
    }

    @Test fun transferringMembersAndDissolvingTheDestinationKeepsOtherTiles() {
        val two = original.merge(listOf("C", "D"), "A")!!.merge(listOf("E"), "B")!!
        val from = two.items.single { "A" in it.members }
        val into = two.items.single { "B" in it.members }
        val combined = two.merge(listOf("D", "A"), into.id)!!
        assertEquals(listOf("B", "E", "D", "A"), combined.tile(into.id).members)
        assertEquals("C", combined.at(from.x, from.y))
        val dissolved = combined.dissolve(into.id)
        assertEquals("B", dissolved.at(into.x, into.y))
        assertEquals(original.tile("F"), dissolved.tile("F"))
        checkGrid(dissolved, ids)
    }

    @Test fun invalidOperationsRejectTheWholeDrop() {
        assertNull(original.move(emptyList(), 0, 0))
        assertNull(original.move(listOf("B", "B"), 0, 0))
        assertNull(original.move(listOf("A", "unknown"), 0, 0))
        assertNull(original.move(listOf("A"), -1, 0))
        assertNull(original.move(listOf("A"), 4, 0))
        assertNull(original.move(listOf("A"), 0, Int.MAX_VALUE))
        assertNull(original.resize("A", 0, 1))
        assertNull(original.resize("A", 1, 3))
        assertNull(original.merge(listOf("C"), "C"))
        val inFolder = original.merge(listOf("B"), "A")!!
        val folder = inFolder.items.single { it.folder }
        assertNull(inFolder.merge(listOf("B"), folder.id))
        assertNull(inFolder.move(listOf(folder.id, "C"), 2, 2))
        checkGrid(inFolder, ids)
    }

    @Test fun changingColumnsAndCatalogKeepsTheFolderAndOnlyItsAvailableMembers() {
        val wide = original.merge(listOf("A", "B"), "D")!!.resize("C", 2, 2)!!
        val id = wide.items.single { it.folder }.id
        val narrow = wide.fit(2, ids - "B" + "G")
        assertEquals(listOf("D", "A"), narrow.tile(id).members)
        assertEquals(2, narrow.tile("C").w)
        checkGrid(narrow, ids - "B" + "G")
        val one = narrow.fit(1, ids - "D")
        assertFalse(one.items.any { it.folder })
        checkGrid(one, ids - "D")
    }

    @Test fun mixedOperationsMaintainTheCatalogAndEveryFootprint() {
        val random = Random(17)
        val catalog = (1..18).map(Int::toString)
        var desk = DeskLayout.initial(4, catalog)
        repeat(600) {
            val target = desk.items.random(random)
            val selected = catalog.shuffled(random).take(random.nextInt(1, 5))
            val x = random.nextInt(desk.columns)
            val y = random.nextInt(9)
            desk = when (random.nextInt(8)) {
                0 -> desk.move(selected, x, y)
                1 -> desk.move(listOf(target.id), x, y)
                2 -> desk.resize(target.id, random.nextInt(1, 3), random.nextInt(1, 3))
                3 -> desk.merge(selected, target.id)
                4 -> desk.dissolve(target.id)
                5 -> desk.fit(random.nextInt(2, 7), catalog)
                6 -> desk.sortInFolder(target.id, target.members.shuffled(random))
                else -> desk.rename(target.id, "工具").style(target.id, random.nextInt(3))
            } ?: desk
            checkGrid(desk, catalog)
        }
    }
}
