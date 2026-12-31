package com.mi.oruviax.ui.season

import com.mi.oruviax.ui.season.SeasonDivision.None
import com.mi.oruviax.ui.season.SeasonDivision.North
import com.mi.oruviax.ui.season.SeasonDivision.South
import com.mi.oruviax.ui.season.SeasonMode.AlwaysOff
import com.mi.oruviax.ui.season.SeasonMode.AlwaysOn
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonSettingsTest {
    private fun SeasonSettings.on(day: String, region: SeasonDivision) =
        resolve(SeasonCalendar(LocalDate.parse(day), region))

    @Test fun christmasAlwaysRunsFromLocalDecember24Through26() {
        val settings = SeasonSettings()
        for (region in listOf(North, South, None)) {
            for (year in 2026..2028) {
                for (day in 23..27) {
                    val effects = settings.on("$year-12-$day", region)
                    assertEquals(day in 24..26, effects.holiday == Holiday.Christmas)
                    assertEquals(region == North, effects.snow)
                }
            }
            assertFalse(settings.on("2027-01-24", region).holiday == Holiday.Christmas)
        }
    }

    @Test fun northernWinterCrossesNewYearAndIncludesLeapDay() {
        val settings = SeasonSettings()
        assertFalse(settings.on("2027-11-30", North).snow)
        assertTrue(settings.on("2027-12-01", North).snow)
        assertTrue(settings.on("2028-01-01", North).snow)
        assertTrue(settings.on("2028-02-29", North).snow)
        assertFalse(settings.on("2028-03-01", North).snow)
    }

    @Test fun southernWinterUsesJuneThroughAugustAndCanOverrideTheZone() {
        val settings = SeasonSettings(division = South)
        assertFalse(settings.on("2026-05-31", North).snow)
        assertTrue(settings.on("2026-06-01", North).snow)
        assertTrue(settings.on("2026-08-31", None).snow)
        assertFalse(settings.on("2026-09-01", North).snow)
        val december = settings.on("2026-12-25", North)
        assertEquals(South, december.division)
        assertEquals(SolarSeason.Summer, december.activeSeason)
        assertEquals(Holiday.Christmas, december.holiday)
        assertEquals(SeasonEffects(None, null, Holiday.Christmas, null),
            settings.copy(division = None).on("2026-12-25", North))
    }

    @Test fun manualControlsAreIndependentAndMasterSwitchWins() {
        val summer = SeasonSettings(holidays = EffectChoices(pinned = Holiday.Christmas), division = None,
            ambient = EffectChoices(pinned = SolarSeason.Winter))
        assertEquals(SeasonEffects(None, null, Holiday.Christmas, SolarSeason.Winter), summer.on("2026-07-01", North))
        assertEquals(SeasonEffects(None, null, null, null), summer.copy(enabled = false).on("2026-07-01", North))
        val winter = SeasonSettings(holidays = EffectChoices(disabled = setOf(Holiday.Christmas)))
        assertTrue(winter.on("2026-12-25", North).snow)
        assertEquals(null, winter.on("2026-12-25", North).holiday)
        val disabled = SeasonSettings(ambient = EffectChoices(disabled = setOf(SolarSeason.Winter)))
        assertEquals(Holiday.Christmas, disabled.on("2026-12-25", North).holiday)
        assertEquals(null, disabled.on("2026-12-25", North).activeSeason)
    }

    @Test fun manualChoiceReplacesOnlyThePreviousPinAndPreservesDisabledRows() {
        val choices = EffectChoices<SolarSeason>().choose(SolarSeason.Winter, AlwaysOff)
            .choose(SolarSeason.Spring, AlwaysOn).choose(SolarSeason.Autumn, AlwaysOn)
        assertEquals(SeasonMode.Auto, choices[SolarSeason.Spring])
        assertEquals(SolarSeason.Autumn, choices.resolve(SolarSeason.Winter))
        val reset = choices.choose(SolarSeason.Autumn, SeasonMode.Auto)
        assertEquals(null, reset.resolve(SolarSeason.Winter))
        assertEquals(SolarSeason.Summer, reset.resolve(SolarSeason.Summer))
    }

    @Test fun fourPeriodsFollowTheCalendarAcrossNewYearAndLeapDay() {
        for (division in listOf(North, South, SeasonDivision.SolarTerms)) {
            for (year in 2023..2026) for (month in 1..12) {
                val date = LocalDate.of(year, month, 1)
                val schedule = SeasonSchedule.on(date, division)
                val ranges = schedule.periods.values.sortedBy { it.start }
                assertEquals(4, ranges.size)
                assertTrue(date in ranges.first())
                assertTrue(date in schedule.periods.getValue(schedule.current))
                for ((prev, next) in ranges.zipWithNext()) {
                    assertEquals(prev.endInclusive.plusDays(1), next.start)
                }
            }
        }
    }

    @Test fun automaticSolarTermsStillAllowAnExplicitHemisphere() {
        val november = SeasonCalendar(LocalDate.of(2026, 11, 8), inferSeasonDivision("Asia/Macau", "MO"))
        assertTrue(SeasonSettings().resolve(november).snow)
        assertEquals(SolarSeason.Autumn, SeasonSettings(division = North).resolve(november).activeSeason)
        assertEquals(SolarSeason.Spring, SeasonSettings(division = South).resolve(november).activeSeason)
        assertEquals(null, SeasonSettings(division = None).resolve(november).activeSeason)
    }
}
