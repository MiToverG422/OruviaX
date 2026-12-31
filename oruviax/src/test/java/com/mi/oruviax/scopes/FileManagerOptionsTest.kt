package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class FileManagerOptionsTest {
    @Test fun onlyStockPickersAndDocumentRequestsQualify() {
        for (action in listOf("OPEN_DOCUMENT", "OPEN_DOCUMENT_TREE", "CREATE_DOCUMENT", "GET_CONTENT"))
            assertTrue(filePickerAction("android.intent.action.$action"))
        assertFalse(filePickerAction("android.intent.action.VIEW"))
        assertFalse(filePickerAction(null))
        assertTrue(stockFilePackage(Hosts.FileManager))
        assertTrue(stockFilePackage("com.android.documentsui"))
        assertFalse(stockFilePackage("com.google.android.documentsui.extra"))
        assertFalse(stockFilePackage(null))
    }

    @Test fun oldMtSelectionIsCompatibleWithTheBooleanToggle() {
        val key = Option.MtManager.key
        assertTrue(Options.read(mapOf(key to "bin.mt.plus")).on(Option.MtManager))
        assertTrue(Options.read(mapOf(key to true)).on(Option.MtManager))
        assertFalse(Options.read(mapOf(key to "another.package")).on(Option.MtManager))
    }
}
