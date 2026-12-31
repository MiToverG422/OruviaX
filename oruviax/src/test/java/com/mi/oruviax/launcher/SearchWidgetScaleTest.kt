package com.mi.oruviax.launcher

import com.mi.oruviax.launcher.layout.SearchWidgetScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchWidgetScaleTest {
    private open class Legacy {
        @JvmField var mChildScaleX = .94f
        @JvmField var mChildScaleY = .83f
    }
    private class Subclass : Legacy()
    private class Current {
        @JvmField var mChildScaleX: Float? = null
        @JvmField var mChildScaleY: Float? = .83f
    }

    @Test fun inheritedPrimitiveScale() {
        val widget = Subclass()
        val fields = SearchWidgetScale(widget.javaClass)
        assertEquals(.94f to .83f, fields.read(widget))
        fields.reset(widget)
        assertEquals(1f to 1f, fields.read(widget))
    }

    @Test fun nullableBoxedScale() {
        val widget = Current()
        val fields = SearchWidgetScale(widget.javaClass)
        assertNull(fields.read(widget))
        widget.mChildScaleX = .94f
        assertEquals(.94f to .83f, fields.read(widget))
        fields.reset(widget)
        assertEquals(1f to 1f, fields.read(widget))
    }
}
