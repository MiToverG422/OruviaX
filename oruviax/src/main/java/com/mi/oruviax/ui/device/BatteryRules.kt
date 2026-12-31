package com.mi.oruviax.ui.device

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal object BatteryRules {
    private val unavailable = setOf("", "unknown", "null", "n/a", "unsupported", "unsupport")
    private val calendarDate = Regex("""(\d{4})(?:[-/](\d{1,2})[-/](\d{1,2})|(\d{2})(\d{2}))""")
    private val activeUsb = Regex("""\[([^]]+)]""")
    private val spaces = Regex("""\s+""")

    fun text(raw: String?): String? = raw?.trim { it.isWhitespace() || it == '\u0000' }
        ?.takeUnless { it.lowercase(Locale.ROOT) in unavailable }

    fun supply(raw: String?): Map<String, String> = buildMap {
        raw?.lineSequence()?.forEach { line ->
            if (line.startsWith("POWER_SUPPLY_") && '=' in line) {
                val key = line.substringBefore('=').removePrefix("POWER_SUPPLY_")
                text(line.substringAfter('='))?.let { put(key, it) }
            }
        }
    }

    fun number(raw: String?): Double? = text(raw)?.toDoubleOrNull()?.takeIf {
        it.isFinite() && it != Long.MIN_VALUE.toDouble() && it != Long.MAX_VALUE.toDouble() &&
            it != Int.MIN_VALUE.toDouble() && it != Int.MAX_VALUE.toDouble()
    }

    fun capacity(raw: String?, micro: Boolean = false): Double? =
        number(raw)?.let { if (micro) it / 1000 else it }?.takeIf { it > 0 && it <= 100_000 }

    fun cycles(raw: String?): Long? = text(raw)?.toLongOrNull()?.takeIf { it in 0L..100_000L && it != 65535L }
    fun percent(raw: String?): Double? = number(raw)?.takeIf { it > 0 && it <= 100 }

    fun ratio(full: Double?, design: Double?): Double? =
        if (full != null && design != null && full > 0 && design > 0) full / design * 100 else null

    fun watts(volts: Double?, microamps: Double?): Double? =
        if (volts != null && microamps != null) volts * microamps / 1e6 else null

    fun format(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
        .trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }

    // Vendor nodes use calendar dates, while Android exposes UTC epoch seconds.
    fun date(raw: String?): String? {
        val input = text(raw) ?: return null
        val parts = calendarDate.matchEntire(input)?.groupValues
        val date = if (parts != null) {
            val month = parts[2].ifEmpty { parts[4] }
            val day = parts[3].ifEmpty { parts[5] }
            runCatching { LocalDate.of(parts[1].toInt(), month.toInt(), day.toInt()) }.getOrNull()
        } else {
            val epoch = input.toLongOrNull() ?: return null
            val seconds = if (epoch >= 315_532_800_000L) epoch / 1000 else epoch
            if (seconds !in 315_532_800L..4_133_980_799L) return null
            Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate()
        }
        return date?.takeIf { it.year in 1980..2100 }?.toString()
    }

    fun usbType(raw: String?): String? = text(raw)?.let { activeUsb.find(it)?.groupValues?.get(1) ?: it }

    fun chemistryId(raw: String?): String? {
        val input = text(raw) ?: return null
        val bytes = input.substringAfterLast(']').substringBefore(',').trim().split(spaces)
        val decoded = StringBuilder()
        for (byte in bytes) {
            val code = byte.toIntOrNull(16) ?: return input
            if (code == 0) break
            if (code !in 32..126) return input
            decoded.append(code.toChar())
        }
        return decoded.toString().ifEmpty { input }
    }
}
