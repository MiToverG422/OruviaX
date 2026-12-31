package com.mi.oruviax.ui.season

import com.tyme.solar.SolarDay
import com.tyme.solar.SolarTerm
import java.time.LocalDate
import java.time.Month

internal enum class Holiday {
    NewYear, SpringFestival, LanternFestival, Valentine, ArborDay, ChildrensDay, DragonBoat,
    Qixi, MidAutumn, DoubleNinth, Halloween, WinterSolstice, Christmas;

    companion object {
        /** A special day can fall inside a longer celebration. Keep the latter as a fallback. */
        fun on(date: LocalDate): List<Holiday> = buildList {
            val day = date.dayOfMonth
            if (date.month == Month.DECEMBER) {
                when (day) {
                    31 -> add(NewYear)
                    in 24..26 -> add(Christmas)
                    else -> {
                        // Tyme's term 0 is the solstice preceding the requested calendar year.
                        val solstice = SolarTerm.fromIndex(date.year + 1, 0).julianDay.solarDay
                        if (day == solstice.day) add(WinterSolstice)
                    }
                }
                return@buildList
            }

            // Negative lunar month numbers stand for leap months, which do not repeat festivals.
            val lunar = SolarDay.fromYmd(date.year, date.monthValue, day).lunarDay
            val eve = lunar.month == 12 && lunar.day == lunar.lunarMonth.dayCount
            when {
                eve || (lunar.month == 1 && lunar.day == 1) -> add(SpringFestival)
                lunar.month == 1 && lunar.day == 15 -> add(LanternFestival)
                lunar.month == 5 && lunar.day == 5 -> add(DragonBoat)
                lunar.month == 7 && lunar.day == 7 -> add(Qixi)
                lunar.month == 8 && lunar.day in 13..17 -> add(MidAutumn)
                lunar.month == 9 && lunar.day == 9 -> add(DoubleNinth)
            }
            when (date.month) {
                Month.JANUARY -> if (day <= 3) add(NewYear)
                Month.FEBRUARY -> if (day == 14) add(Valentine)
                Month.MARCH -> if (day == 12) add(ArborDay)
                Month.JUNE -> if (day == 1) add(ChildrensDay)
                Month.OCTOBER -> if (day >= 28) add(Halloween)
                Month.NOVEMBER -> if (day == 1) add(Halloween)
                else -> Unit
            }
            if (lunar.month == 1 && lunar.day in 2..15) add(SpringFestival)
        }
    }
}
