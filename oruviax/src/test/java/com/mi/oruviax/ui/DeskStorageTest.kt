package com.mi.oruviax.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskStorageTest {
    private val ids = listOf("Display", "Update", "AppSettings")
    private val initial = DeskLayout.initial(4, ids)

    @Test fun roundTripPreservesHolesFolderOrderAndAUnicodeTitle() {
        val grouped = initial.merge(listOf("Update"), "Display")!!
        val id = grouped.items.single { it.folder }.id
        val title = "工具📱\"/\\".repeat(8)
        val edited = grouped.rename(id, title).style(id, 2).resize(id, 2, 2)!!
            .move(listOf(id), 2, 7)!!.sortInFolder(id, listOf("Update", "Display"))
        val saved = DeskCodec.encode(edited)
        val restored = DeskCodec.decode(saved, 4, ids)
        assertEquals(edited, restored)
        assertEquals(title.take(title.offsetByCodePoints(0, 32)), restored.items.single { it.folder }.title)
        assertTrue(restored.items.any { it.x == 2 && it.y == 7 })
        assertEquals(edited.fit(2, ids + "Added"), DeskCodec.decode(saved, 2, ids + "Added"))
    }

    @Test fun absentTruncatedAndFutureDataUseTheCurrentCatalog() {
        for (invalid in listOf(null, "", "not JSON", "{}", DeskCodec.encode(initial).dropLast(1),
            """{"version":2,"layout":{"columns":4,"items":[]}}""")) {
            assertEquals(initial, DeskCodec.decode(invalid, 4, ids))
        }
    }

    @Test fun unknownFieldsAndOverlappingOrStaleEntriesAreReconciled() {
        val raw = """
            {"version":1,"futureSetting":true,"layout":{"columns":4,"items":[
                {"id":"folder:8","x":2,"y":2,"w":2,"h":2,"title":"分组",
                 "members":["Display","Update","deleted","Display"]},
                {"id":"Display","x":2,"y":2},
                {"id":"AppSettings","x":2,"y":2,"w":-5,"h":1,"style":9,"other":123},
                {"id":"deleted","x":0,"y":0}
            ]}}
        """.trimIndent()
        val restored = DeskCodec.decode(raw, 4, ids)
        assertEquals(2, restored.items.size)
        assertEquals(DeskItem("folder:8", 2, 2, 2, 2, listOf("Display", "Update"), "分组"),
            restored.items.single { it.folder })
        val single = restored.items.single { !it.folder }
        assertEquals(DeskItem("AppSettings", single.x, single.y), single)
        assertTrue(single.x < 2 || single.y !in 2..3)
        assertEquals(restored, DeskCodec.decode(DeskCodec.encode(restored), 4, ids))
    }
}
