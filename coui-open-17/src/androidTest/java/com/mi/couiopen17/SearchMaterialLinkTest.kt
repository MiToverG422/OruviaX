package com.mi.couiopen17

import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMaterialLinkTest {
    private class FakeApi : SearchMaterialApi {
        var installs = 0
        var removals = 0
        var reject = false

        override fun link(field: View, cancel: View) {
            installs++
            check(!reject)
        }

        override fun unlink(field: View, cancel: View) {
            removals++
        }
    }

    @Test fun linkIsReleasedOnCancelAndRolledBackOnPartialFailure() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val host = FrameLayout(instrumentation.targetContext)
            val editor = View(host.context).also { host.addView(it) }
            val cancel = View(host.context).also { host.addView(it) }
            val api = FakeApi()
            val pair = SearchMaterialLink { api }
            val session = CouiOpen17RenderSession().apply { select(RenderDecision(true, "test")) }
            fun mount(view: View, slot: SearchMaterialLink.Slot) = session.bind(
                view, RenderCapability.CHROME, clear = { slot.detach(view) },
            ) {
                slot.attach(view)
                true
            }
            assertTrue(mount(editor, pair.field))
            assertEquals(0, api.installs)
            assertTrue(mount(cancel, pair.cancel))
            assertEquals(1, api.installs)
            session.release(cancel)
            assertEquals(1, api.removals)
            assertTrue(session.native)
            api.reject = true
            assertFalse(mount(cancel, pair.cancel))
            assertEquals(2, api.installs)
            assertEquals(2, api.removals)
            assertFalse(session.native)
            assertNull(pair.field.host)
            assertNull(pair.cancel.host)
            session.close()
            assertEquals(2, api.removals)
        }
    }
}
