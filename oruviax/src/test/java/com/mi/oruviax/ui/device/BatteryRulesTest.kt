package com.mi.oruviax.ui.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryRulesTest {
    @Test fun parsesSupplyFieldsWithoutDroppingValuesContainingEquals() {
        val raw = "OTHER=ignored\nPOWER_SUPPLY_SERIAL_NUMBER=left=right\u0000\n" +
            "POWER_SUPPLY_HEALTH=Unknown\nPOWER_SUPPLY_CAPACITY=0\nPOWER_SUPPLY_BAD_LINE"
        assertEquals(mapOf("SERIAL_NUMBER" to "left=right", "CAPACITY" to "0"), BatteryRules.supply(raw))
        assertEquals(emptyMap<String, String>(), BatteryRules.supply(null))
    }

    @Test fun capacitiesUseTheCorrectUnitsAndRejectUnavailableReadings() {
        assertEquals(7050.0, BatteryRules.capacity("7050000", micro = true)!!, 0.001)
        assertEquals(7049.0, BatteryRules.capacity("7049")!!, 0.001)
        assertEquals("99.99", BatteryRules.format(BatteryRules.ratio(7049.0, 7050.0)!!))
        assertNull(BatteryRules.ratio(7050.0, 0.0))
        listOf("0", "-1", "NaN", "Infinity", "unknown", "100001", Int.MIN_VALUE.toString())
            .forEach { assertNull(BatteryRules.capacity(it)) }
    }

    @Test fun zeroCyclesAreValidButUnavailableSentinelsAreNot() {
        assertEquals(0L, BatteryRules.cycles("0"))
        assertEquals(160L, BatteryRules.cycles("160"))
        listOf("-1", "65535", Int.MAX_VALUE.toString(), "160 cycles").forEach {
            assertNull(BatteryRules.cycles(it))
        }
        assertEquals(100.0, BatteryRules.percent("100")!!, 0.001)
        assertNull(BatteryRules.percent("0"))
        assertNull(BatteryRules.percent("101"))
    }

    @Test fun parsesCalendarDatesAndEpochTimesInUtc() {
        listOf("20260704", "2026/7/4", "2026-07-04", "1783123200", "1783123200000").forEach {
            assertEquals("2026-07-04", BatteryRules.date(it))
        }
        listOf("0", "-1", "1970-01-10", "20260230", "2026/2/29", "65535", "unknown", Long.MIN_VALUE.toString())
            .forEach { assertNull(BatteryRules.date(it)) }
    }

    @Test fun powerUsesMicroampsAndKeepsTheSignOfDischarge() {
        assertEquals(-4.5, BatteryRules.watts(3.6, -1_250_000.0)!!, 0.001)
        assertEquals(27.0, BatteryRules.watts(9.0, 3_000_000.0)!!, 0.001)
        assertNull(BatteryRules.watts(null, 1.0))
        assertEquals("0", BatteryRules.format(-0.0001))
        assertEquals("-125.5", BatteryRules.format(-125.5))
    }

    @Test fun decodesSelectedUsbTypeAndVendorChemistry() {
        assertEquals("SDP", BatteryRules.usbType("Unknown [SDP] DCP PD PD_PPS"))
        assertEquals("PD", BatteryRules.usbType("PD"))
        assertEquals("617074", BatteryRules.chemistryId("[0][gauge-virtual:0]36 31 37 30 37 34 0 0\n,"))
        assertEquals("617074", BatteryRules.chemistryId("617074"))
        assertEquals("FA F2", BatteryRules.chemistryId("FA F2"))
    }
}
