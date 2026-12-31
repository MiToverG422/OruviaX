package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Test

class SectionSliderTest {
    @Test fun tapsAndAccessibilityUseTheNearestStopIncludingBothEndpoints() {
        val corner = SliderDomain(0f..2f, steps = 1, sectioned = true)
        val signed = SliderDomain(-2f..2f, steps = 3, sectioned = true)
        assertEquals(0f, corner.sample(.249f), 0f)
        assertEquals(1f, corner.sample(.25f), 0f)
        assertEquals(1f, corner.sample(.749f), 0f)
        assertEquals(2f, corner.sample(.75f), 0f)
        assertEquals(-1f, signed.sample(signed.fraction(-.7f)), 0f)
        assertEquals(2f, signed.sample(1f), 0f)
    }

    @Test fun twoMarkedEndpointsDoNotTurnOrdinarySlidersIntoToggles() {
        val continuous = SliderDomain(0f..1f, 0)
        val twoStops = SliderDomain(0f..1f, 0, sectioned = true)
        assertEquals(.4f, continuous.sample(.4f), 0f)
        assertEquals(0f, twoStops.sample(.4f), 0f)
        assertEquals(1f, twoStops.sample(.5f), 0f)
    }

    @Test fun movingInsideASectionHasResistanceAndSnapsBackOnRelease() {
        val drag = SectionSliderDrag(.48f, 2, 400f)
        drag.move(.9f)
        assertEquals(1, drag.index)
        assertEquals(.74f, drag.visual(.5f), .00001f)
        assertEquals(.5f, drag.finish(.9f, crossing = false), 0f)
        drag.move(1f)
        assertEquals(2, drag.index)
        assertEquals(1f, drag.finish(1f, crossing = false), 0f)
    }

    @Test fun directionChangeReanchorsAndSubpixelMovementDoesNotSwitchBack() {
        val drag = SectionSliderDrag(0f, 4, 400f)
        drag.move(.7495f)
        assertEquals(2, drag.index)
        drag.move(.75f)
        assertEquals(3, drag.index)
        drag.move(.7499f)
        assertEquals(3, drag.index)
        drag.move(.53f)
        assertEquals(3, drag.index)
        drag.move(.5f)
        assertEquals(2, drag.index)
        drag.move(.1f)
        assertEquals(1, drag.index)
        assertEquals(0f, drag.finish(.1f, crossing = true), 0f)
        assertEquals(.25f, drag.finish(.1f, crossing = false), 0f)
    }

    @Test fun mirroredFingerCoordinatesUseTheSameLogicalStops() {
        for (rtl in listOf(false, true)) {
            val axis = SliderAxis(428f, 14f, rtl)
            val drag = SectionSliderDrag(axis.fraction(if (rtl) 14f else 414f), 2, axis.length)
            drag.move(axis.fraction(214f))
            assertEquals(1, drag.index)
            drag.move(axis.fraction(if (rtl) 424f else 4f))
            assertEquals(0, drag.index)
        }
    }
}
