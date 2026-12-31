package com.mi.oruviax.ui.season

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SolarSeasonsTest {
    private val settings = SeasonSettings(division = SeasonDivision.SolarTerms)

    private fun calendar(date: String) = SeasonCalendar(LocalDate.parse(date), SeasonDivision.South)

    @Test fun theFourSeasonStartsFollowThePublishedDatesInChinaStandardTime() {
        // Hong Kong Observatory, https://www.hko.gov.hk/en/gts/astronomy/Solar_Term.htm
        // In 2023 the November transition is only 36 minutes after midnight (UTC+8).
        for ((year, dates) in listOf(
            2023 to listOf("02-04", "05-06", "08-08", "11-08"),
            2024 to listOf("02-04", "05-05", "08-07", "11-07"),
            2025 to listOf("02-03", "05-05", "08-07", "11-07"),
            2027 to listOf("02-04", "05-06", "08-08", "11-07"),
        )) {
            SolarSeason.entries.forEachIndexed { i, season ->
                val date = LocalDate.parse("$year-${dates[i]}")
                assertEquals(date, season.startIn(year))
                val schedule = SeasonSchedule.on(date, SeasonDivision.SolarTerms)
                assertEquals(season, schedule.current)
                assertEquals(date, schedule.periods.getValue(season).start)
                val prev = SeasonSchedule.on(date.minusDays(1), SeasonDivision.SolarTerms)
                assertEquals(SolarSeason.entries[(i + 3) % 4], prev.current)
                assertEquals(date.minusDays(1), prev.periods.getValue(prev.current).endInclusive)
            }
        }
    }

    @Test fun winterUsesTheSameInclusiveWindowBeforeAndAfterJanuaryFirst() {
        val window = LocalDate.of(2024, 11, 7)..LocalDate.of(2025, 2, 2)
        assertFalse(settings.resolve(calendar("2024-11-06")).snow)
        for (date in listOf("2024-11-07", "2024-12-31", "2025-01-01", "2025-02-02")) {
            val effects = settings.resolve(calendar(date))
            assertEquals(window, effects.schedule!!.periods.getValue(SolarSeason.Winter))
            assertTrue(effects.snow)
        }
        val spring = settings.resolve(calendar("2025-02-03"))
        assertFalse(spring.snow)
        assertEquals(SolarSeason.Spring, spring.activeSeason)
        assertEquals(LocalDate.of(2025, 11, 7)..LocalDate.of(2026, 2, 3),
            spring.schedule!!.periods.getValue(SolarSeason.Winter))
    }

    @Test fun manualOverridesDoNotChangeTheSeasonOrHoliday() {
        val day = calendar("2026-12-25")
        val usual = settings.resolve(day)
        val off = settings.copy(ambient = EffectChoices(disabled = setOf(SolarSeason.Winter))).resolve(day)
        assertSame(usual.schedule, off.schedule)
        assertFalse(off.snow)
        assertEquals(Holiday.Christmas, off.holiday)
        val summer = calendar("2026-06-21")
        assertFalse(settings.resolve(summer).snow)
        val forced = settings.copy(ambient = EffectChoices(pinned = SolarSeason.Winter))
        assertTrue(forced.resolve(summer).snow)
        assertFalse(forced.copy(enabled = false).resolve(day).snow)
    }
}
