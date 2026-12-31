package com.mi.oruviax

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.launcher.layout.LayoutSymbols
import com.mi.oruviax.scopes.EngineerLabel
import com.mi.oruviax.scopes.Hosts
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineerStatusTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun summaryDisplaysTheHostStringEvenWhenTheLabelIsEmptyOrLoading() {
        val host = instrumentation.targetContext.createPackageContext(Hosts.Engineer, 0)
        val cases = listOf("key_status_fail" to Color.RED, "key_status_pass" to Color.GREEN,
            "key_status_not_support" to Color.GREEN)
        instrumentation.runOnMainSync {
            val label = TextView(ContextThemeWrapper(host, android.R.style.Theme_Material))
            for ((index, expected) in cases.withIndex()) {
                label.text = if (index == 0) "" else "…"
                val status = checkNotNull(EngineerLabel.forMode(index + 1))
                val id = status.summaryId(label)
                assertNotEquals(0, id)
                assertEquals(expected.first, label.resources.getResourceEntryName(id))
                status.showSummary(label, id)
                assertEquals(host.getString(id), label.text.toString())
                assertEquals(expected.second, label.currentTextColor)
            }
            assertNull(EngineerLabel.forMode(0))
            assertNull(EngineerLabel.forMode(4))
        }
    }

    @Test fun rowQueuesTheNativeDisplayMessageAndHidesProgress() {
        val messages = mutableListOf<Int>()
        val handler = Handler(Looper.getMainLooper()) { messages.add(it.what); true }
        instrumentation.runOnMainSync {
            val progress = View(instrumentation.targetContext)
            for (mode in 1..3) {
                progress.visibility = View.VISIBLE
                assertTrue(checkNotNull(EngineerLabel.forMode(mode)).showRow(handler, progress))
                assertEquals(View.GONE, progress.visibility)
            }
        }
        instrumentation.waitForIdleSync()
        assertEquals(listOf(1, 0, 2), messages)
    }

    @Test fun installedHostHasBothUiEntryPoints() {
        val context = instrumentation.targetContext
        val host = context.packageManager.getApplicationInfo(Hosts.Engineer, 0)
        val prefix = Hosts.Engineer + ".security."
        val row = prefix + "view.WriteKeyItemView"
        LayoutSymbols(context.classLoader, host.sourceDir).use { symbols ->
            val summary = symbols.dex.findMethod { matcher {
                declaredClass = prefix + "RPMBStatusActivity"; name = "loadKeyStatus"; returnType = "void"
                paramTypes(listOf(prefix + "KeyInstance", "android.widget.TextView"))
            } }
            assertEquals(1, summary.size)
            val initializers = symbols.dex.findMethod { matcher { declaredClass = row; name = "initKeyStatus" } }
            assertTrue(initializers.any { it.returnTypeName == "void" && it.paramTypeNames.firstOrNull() == prefix + "KeyInstance" })
            for ((field, type) in listOf("initKeyStatusHandler" to "android.os.Handler", "progressBar" to "android.view.View")) {
                val matches = symbols.dex.findField { matcher { declaredClass = row; name = field } }
                assertEquals(field, type, matches.single().typeName)
            }
        }
    }
}
