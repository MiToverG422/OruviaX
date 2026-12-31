package com.mi.oruviax.ui.season

import com.tyme.solar.SolarTerm
import java.time.LocalDate

/** Tyme numbers the 24 terms from the preceding winter solstice (index 0). */
internal enum class SolarSeason(private val termIndex: Int, private val northMonth: Int) {
    Spring(3, 3), Summer(9, 6), Autumn(15, 9), Winter(21, 12);

    val next get() = entries[(ordinal + 1) % entries.size]

    fun startIn(year: Int, division: SeasonDivision = SeasonDivision.SolarTerms): LocalDate = when (division) {
        SeasonDivision.North -> LocalDate.of(year, northMonth, 1)
        SeasonDivision.South -> LocalDate.of(year, (northMonth + 5) % 12 + 1, 1)
        SeasonDivision.SolarTerms -> {
            // The precise crossing is already in UTC+8. Keep that civil date in every time zone.
            val day = SolarTerm.fromIndex(year, termIndex).julianDay.solarDay
            LocalDate.of(day.year, day.month, day.day)
        }
        else -> error("A concrete seasonal calendar is required")
    }
}

internal data class SeasonSchedule(
    val current: SolarSeason,
    val periods: Map<SolarSeason, ClosedRange<LocalDate>>,
) {
    companion object {
        /** Each row shows its current or next occurrence, including seasons that cross New Year. */
        fun on(date: LocalDate, division: SeasonDivision): SeasonSchedule {
            val starts = SolarSeason.entries.associateWith { it.startIn(date.year, division) }
            val upcoming = starts.mapValues { (season, start) ->
                if (start > date) start else season.startIn(date.year + 1, division)
            }
            val next = upcoming.minBy { it.value }.key
            val current = SolarSeason.entries.first { it.next == next }
            val periods = starts.mapValues { (season, start) ->
                val first = when {
                    season != current -> upcoming.getValue(season)
                    start <= date -> start
                    else -> season.startIn(date.year - 1, division)
                }
                first..upcoming.getValue(season.next).minusDays(1)
            }
            return SeasonSchedule(current, periods)
        }
    }
}
