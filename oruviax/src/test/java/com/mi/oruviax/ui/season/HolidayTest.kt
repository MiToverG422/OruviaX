package com.mi.oruviax.ui.season

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidayTest {
    private fun checkWindow(holiday: Holiday, start: String, last: String = start) {
        var date = LocalDate.parse(start)
        val end = LocalDate.parse(last)
        assertFalse("$holiday before $start", holiday in Holiday.on(date.minusDays(1)))
        while (date <= end) {
            assertTrue("$holiday on $date", holiday in Holiday.on(date))
            date = date.plusDays(1)
        }
        assertFalse("$holiday after $last", holiday in Holiday.on(date))
    }

    @Test fun civilWindowsAreInclusiveAndCanCrossNewYear() {
        checkWindow(Holiday.NewYear, "2026-12-31", "2027-01-03")
        checkWindow(Holiday.Valentine, "2026-02-14")
        checkWindow(Holiday.ArborDay, "2026-03-12")
        checkWindow(Holiday.ChildrensDay, "2026-06-01")
        checkWindow(Holiday.Halloween, "2026-10-28", "2026-11-01")
        checkWindow(Holiday.Christmas, "2026-12-24", "2026-12-26")
    }

    @Test fun winterSolsticeFollowsTheSolarTermInEachCivilYear() {
        checkWindow(Holiday.WinterSolstice, "2023-12-22")
        checkWindow(Holiday.WinterSolstice, "2024-12-21")
        checkWindow(Holiday.WinterSolstice, "2026-12-22")
    }

    @Test fun lunarNewYearsEveCanBeDay29Or30AndLastsThroughLanternFestival() {
        checkWindow(Holiday.SpringFestival, "2024-02-09", "2024-02-24")
        checkWindow(Holiday.SpringFestival, "2025-01-28", "2025-02-12")
        checkWindow(Holiday.SpringFestival, "2026-02-16", "2026-03-03")
    }

    @Test fun traditionalFestivalsSkipLeapMonths() {
        checkWindow(Holiday.LanternFestival, "2026-03-03")
        checkWindow(Holiday.Qixi, "2026-08-19")
        checkWindow(Holiday.DoubleNinth, "2025-10-29")
        checkWindow(Holiday.DoubleNinth, "2026-10-18")
        checkWindow(Holiday.MidAutumn, "2026-09-23", "2026-09-27")
        checkWindow(Holiday.DragonBoat, "2026-06-19")
        checkWindow(Holiday.DragonBoat, "2009-05-28")
        assertTrue(Holiday.on(LocalDate.of(2009, 6, 27)).isEmpty()) // Leap fifth month, day five.
    }

    @Test fun overlappingHolidaysKeepAnOrderedFallbackForDisabledDecorations() {
        val overlaps = listOf(
            Triple("2026-03-03", Holiday.LanternFestival, Holiday.SpringFestival),
            Triple("2025-10-29", Holiday.DoubleNinth, Holiday.Halloween),
            Triple("2024-02-14", Holiday.Valentine, Holiday.SpringFestival),
            Triple("2010-02-14", Holiday.SpringFestival, Holiday.Valentine),
        )
        for ((day, first, second) in overlaps) {
            val calendar = SeasonCalendar(LocalDate.parse(day), SeasonDivision.None)
            assertEquals(day, listOf(first, second), calendar.holidays)
            assertEquals(day, first, SeasonSettings().resolve(calendar).holiday)
            val fallback = EffectChoices<Holiday>().choose(first, SeasonMode.AlwaysOff)
            assertEquals(day, second, SeasonSettings(holidays = fallback).resolve(calendar).holiday)
            val neither = fallback.choose(second, SeasonMode.AlwaysOff)
            assertNull(day, SeasonSettings(holidays = neither).resolve(calendar).holiday)
        }
    }

    @Test fun pinnedDecorationOverridesTheCalendarUntilReleased() {
        val calendar = SeasonCalendar(LocalDate.of(2026, 3, 3), SeasonDivision.None)
        val pinned = EffectChoices<Holiday>()
            .choose(Holiday.LanternFestival, SeasonMode.AlwaysOff)
            .choose(Holiday.Christmas, SeasonMode.AlwaysOn)
        val settings = SeasonSettings(holidays = pinned)
        assertEquals(Holiday.Christmas, settings.resolve(calendar).holiday)
        assertNull(settings.copy(enabled = false).resolve(calendar).holiday)
        val released = pinned.choose(Holiday.Christmas, SeasonMode.Auto)
        assertEquals(Holiday.SpringFestival, settings.copy(holidays = released).resolve(calendar).holiday)
    }
}
