package com.mi.oruviax

import android.content.Intent
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.OperationCanceledException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.scopes.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdatePackageContractTest {
    private val check = "https://component-ota-cn.allawntech.com/downloadCheck"
    private val link = "https://updates.allawnfs.com/example.zip?v=1%2B2"
    private val columns = arrayOf("md5", "type", "size", "package_name", "version_name", "url")
    private val row = arrayOf<Any>("abc", 4, 5_100_000_000L, "Test", "1.0", check)

    @Test fun legacyProjectionWithNoActiveColumn() {
        MatrixCursor(columns).use { cursor ->
            cursor.addRow(row)
            val item = readPackageRows(cursor, CancellationSignal()).single()
            assertEquals("Test", item.name)
            assertEquals(5_100_000_000L, item.bytes)
            assertEquals(listOf(check), item.sources)
            assertTrue(item.directLinks().isEmpty())
        }
    }

    @Test fun currentProjectionOpensOnlyTheSelectedLinkWithNoExtraHeaders() {
        MatrixCursor(columns + "active_url").use { cursor ->
            cursor.addRow(row + link)
            val item = readPackageRows(cursor, CancellationSignal()).single()
            val result = UpdateLinks { error("Already has a direct link") }.forPackage(item)
            val app = InstrumentationRegistry.getInstrumentation().targetContext
            val page = item.describe(app, HostLabels(app), result)
            assertTrue(page.details.contains(check))
            assertTrue(page.details.contains(link))
            assertEquals(listOf(link), page.links)
            val intent = browserDownload(page.links.single())
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertEquals(link, intent.dataString)
            assertNull(intent.extras)
            assertNull(intent.clipData)
        }
    }

    @Test fun cancelledQueryDoesNotPublishRows() {
        val signal = CancellationSignal().apply { cancel() }
        MatrixCursor(columns).use { cursor ->
            cursor.addRow(row)
            val error = runCatching { readPackageRows(cursor, signal) }.exceptionOrNull()
            assertTrue(error is OperationCanceledException)
        }
    }
}
