package com.mi.couiopen17

import android.text.format.DateFormat
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class DatePart(val widthDp: Int) { Year(76), Month(96), Day(62) }

internal fun datePickerOrder(pattern: String): List<DatePart> {
    val order = linkedSetOf<DatePart>()
    var literal = false
    for (token in pattern) {
        if (token == '\'') literal = !literal
        if (literal) continue
        when (token) {
            'y', 'Y', 'u' -> order.add(DatePart.Year)
            'L', 'M' -> order.add(DatePart.Month)
            'd' -> order.add(DatePart.Day)
        }
    }
    order.addAll(DatePart.entries)
    return order.toList()
}

internal class PickerDate(
    value: LocalDate, private val min: LocalDate, private val max: LocalDate,
) {
    val date = value.coerceIn(min, max)
    private val month = YearMonth.from(date)
    val months = (if (date.year == min.year) min.monthValue else 1)..
        (if (date.year == max.year) max.monthValue else 12)
    val days = (if (month == YearMonth.from(min)) min.dayOfMonth else 1)..
        (if (month == YearMonth.from(max)) max.dayOfMonth else date.lengthOfMonth())

    fun select(part: DatePart, number: Int): LocalDate = when (part) {
        DatePart.Year -> date.withYear(number)
        DatePart.Month -> date.withMonth(number)
        DatePart.Day -> date.withDayOfMonth(number)
    }.coerceIn(min, max)
}

private class DateLabels(private val locale: Locale) {
    private val chinese = locale.language == "zh"
    private val months = DateTimeFormatter.ofPattern("LLL", locale).let { format ->
        List(12) { format.format(LocalDate.of(2000, it + 1, 1)) }
    }

    fun format(part: DatePart, n: Int) = when (part) {
        DatePart.Year -> if (chinese) "${n}年" else String.format(locale, "%d", n)
        DatePart.Month -> months[n - 1]
        DatePart.Day -> if (chinese) "${n}日" else String.format(locale, "%02d", n)
    }
}

/** Gregorian calendar wheels with inclusive limits. Each field wraps within its own calendar unit. */
@Composable
fun CouiOpen17DatePicker(
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    minDate: LocalDate = LocalDate.of(1900, 1, 1),
    maxDate: LocalDate = LocalDate.of(2100, 12, 31),
    enabled: Boolean = true,
) {
    val state = remember(date, minDate, maxDate) { PickerDate(date, minDate, maxDate) }
    val current = state.date
    val locale = LocalConfiguration.current.locales[0]
    val order = remember(locale) { datePickerOrder(DateFormat.getBestDateTimePattern(locale, "yyyyMMMMdd")) }
    val labels = remember(locale) { DateLabels(locale) }
    val divider = CouiOpen17Theme.colorScheme.dividerLine
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(
        modifier.widthIn(max = 640.dp).fillMaxWidth().drawBehind { pickerDividers(divider, truncate = true) }
            .padding(vertical = 12.dp),
    ) {
        val scale = (maxWidth / 234.dp).coerceAtMost(1f)
        val padding = ((maxWidth - 234.dp) / 2f).coerceAtLeast(0.dp)
        val shift = with(LocalDensity.current) { padding.toPx() * if (rtl) -.5f else .5f }
        // Row handles RTL reversal. Only the two ends gain touch area on wide screens.
        Row {
            order.forEachIndexed { index, part -> key(part) {
                val width = part.widthDp.dp * scale + if (index == 1) 0.dp else padding
                val (number, range, wrap) = when (part) {
                    DatePart.Year -> Triple(current.year, minDate.year..maxDate.year, true)
                    DatePart.Month -> Triple(current.monthValue, state.months, state.months == 1..12)
                    DatePart.Day -> Triple(current.dayOfMonth, state.days, state.days == 1..current.lengthOfMonth())
                }
                PickerColumn(
                    number, range, { onDateChange(state.select(part, it)) },
                    Modifier.width(width).height(135.dp), enabled, wrap,
                    rows = 3, format = { labels.format(part, it) },
                    repeatMs = if (part == DatePart.Month) 200L else 100L,
                    showDividers = false, textShift = shift * (1 - index),
                )
            } }
        }
    }
}
