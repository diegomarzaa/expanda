package dev.diego.expanda.engine

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

data class DateFormatPreset(
    val id: String,
    val label: String,
    val strftimeFormat: String,
)

/**
 * Shared Espanso strftime formatter and Java DateTimeFormatter mapper (#3).
 *
 * Used by both runtime template rendering ([TemplateRenderer]) and UI format previews
 * (the variable editor in ui.variables) to guarantee identical output across all locales and timezones.
 */
object DateFormatMapper {

    fun parsePosixLocale(tag: String?, fallback: Locale = Locale.getDefault()): Locale {
        if (tag.isNullOrBlank()) return fallback
        val cleaned = tag.substringBefore('.').substringBefore('@').trim()
        if (cleaned.isEmpty() || cleaned.equals("C", true) || cleaned.equals("POSIX", true)) {
            return Locale.ROOT
        }
        val normalized = cleaned.replace('_', '-')
        val parsed = Locale.forLanguageTag(normalized)
        return if (parsed.language.isBlank()) fallback else parsed
    }

    /**
     * Parses date variable `offset` in Espanso seconds (integer) or relative shorthand
     * (`+1d`, `-2h`, `+30m`, `+1w`, `-45s`, `+1d2h`).
     */
    fun parseOffsetSeconds(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        trimmed.toLongOrNull()?.let { return it }
        val tokenRegex = Regex("""([+-])?\s*(\d+)\s*([wdhms])""", RegexOption.IGNORE_CASE)
        val matches = tokenRegex.findAll(trimmed).toList()
        if (matches.isEmpty()) return 0L
        var overallSign = 1L
        if (trimmed.startsWith("-")) overallSign = -1L
        var total = 0L
        matches.forEachIndexed { index, m ->
            val explicitSign = m.groupValues[1]
            val stepSign = when {
                explicitSign == "-" -> -1L
                explicitSign == "+" -> 1L
                index == 0 -> overallSign
                else -> overallSign
            }
            val value = m.groupValues[2].toLongOrNull() ?: return@forEachIndexed
            val multiplier = when (m.groupValues[3].lowercase(Locale.ROOT)) {
                "w" -> 7L * 86_400L
                "d" -> 86_400L
                "h" -> 3_600L
                "m" -> 60L
                "s" -> 1L
                else -> 1L
            }
            total += stepSign * value * multiplier
        }
        return total
    }

    /**
     * Formats [zonedDateTime] according to Espanso's `strftime` format string and [locale],
     * safely preserving arbitrary literal text without crashing [DateTimeFormatter].
     */
    fun format(
        zonedDateTime: ZonedDateTime,
        strftimeFormat: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (strftimeFormat.isEmpty()) return ""
        val sb = StringBuilder(strftimeFormat.length + 16)
        var i = 0
        while (i < strftimeFormat.length) {
            val ch = strftimeFormat[i]
            if (ch != '%' || i + 1 >= strftimeFormat.length) {
                sb.append(ch)
                i++
                continue
            }
            var specIndex = i + 1
            // Optional GNU / Espanso padding flags (-, _, 0)
            val flag = if (strftimeFormat[specIndex] in charArrayOf('-', '_', '0') && specIndex + 1 < strftimeFormat.length) {
                strftimeFormat[specIndex].also { specIndex++ }
            } else {
                null
            }
            val spec = strftimeFormat[specIndex]
            when (spec) {
                '%' -> sb.append('%')
                'n' -> sb.append('\n')
                't' -> sb.append('\t')
                'Y' -> sb.append(DateTimeFormatter.ofPattern("yyyy", locale).format(zonedDateTime))
                'y' -> sb.append(DateTimeFormatter.ofPattern("yy", locale).format(zonedDateTime))
                'm' -> sb.append(applyFlag(zonedDateTime.monthValue, 2, flag, defaultPad = '0'))
                'B' -> sb.append(DateTimeFormatter.ofPattern("MMMM", locale).format(zonedDateTime))
                'b', 'h' -> sb.append(DateTimeFormatter.ofPattern("MMM", locale).format(zonedDateTime))
                'd' -> sb.append(applyFlag(zonedDateTime.dayOfMonth, 2, flag, defaultPad = '0'))
                'e' -> sb.append(applyFlag(zonedDateTime.dayOfMonth, 2, flag ?: '_', defaultPad = ' '))
                'j' -> sb.append(applyFlag(zonedDateTime.dayOfYear, 3, flag, defaultPad = '0'))
                'A' -> sb.append(DateTimeFormatter.ofPattern("EEEE", locale).format(zonedDateTime))
                'a' -> sb.append(DateTimeFormatter.ofPattern("EEE", locale).format(zonedDateTime))
                'u' -> sb.append(zonedDateTime.dayOfWeek.value) // 1 (Mon) .. 7 (Sun)
                'w' -> sb.append(zonedDateTime.dayOfWeek.value % 7) // 0 (Sun) .. 6 (Sat)
                'V' -> sb.append(String.format(locale, "%02d", zonedDateTime.get(WeekFields.ISO.weekOfWeekBasedYear())))
                'W' -> {
                    val monWeekFields = WeekFields.of(java.time.DayOfWeek.MONDAY, 7)
                    sb.append(String.format(locale, "%02d", zonedDateTime.get(monWeekFields.weekOfYear())))
                }
                'U' -> {
                    val sunWeekFields = WeekFields.of(java.time.DayOfWeek.SUNDAY, 7)
                    sb.append(String.format(locale, "%02d", zonedDateTime.get(sunWeekFields.weekOfYear())))
                }
                'H' -> sb.append(applyFlag(zonedDateTime.hour, 2, flag, defaultPad = '0'))
                'k' -> sb.append(applyFlag(zonedDateTime.hour, 2, flag ?: '_', defaultPad = ' '))
                'I' -> {
                    val h12 = ((zonedDateTime.hour + 11) % 12) + 1
                    sb.append(applyFlag(h12, 2, flag, defaultPad = '0'))
                }
                'l' -> {
                    val h12 = ((zonedDateTime.hour + 11) % 12) + 1
                    sb.append(applyFlag(h12, 2, flag ?: '_', defaultPad = ' '))
                }
                'M' -> sb.append(applyFlag(zonedDateTime.minute, 2, flag, defaultPad = '0'))
                'S' -> sb.append(applyFlag(zonedDateTime.second, 2, flag, defaultPad = '0'))
                'p' -> sb.append(DateTimeFormatter.ofPattern("a", locale).format(zonedDateTime).uppercase(locale))
                'P' -> sb.append(DateTimeFormatter.ofPattern("a", locale).format(zonedDateTime).lowercase(locale))
                'z' -> sb.append(DateTimeFormatter.ofPattern("Z", locale).format(zonedDateTime))
                'Z' -> sb.append(DateTimeFormatter.ofPattern("z", locale).format(zonedDateTime))
                's' -> sb.append(zonedDateTime.toEpochSecond())
                'D' -> sb.append(format(zonedDateTime, "%m/%d/%y", locale))
                'F' -> sb.append(format(zonedDateTime, "%Y-%m-%d", locale))
                'T' -> sb.append(format(zonedDateTime, "%H:%M:%S", locale))
                'R' -> sb.append(format(zonedDateTime, "%H:%M", locale))
                'r' -> sb.append(format(zonedDateTime, "%I:%M:%S %p", locale))
                'x' -> sb.append(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(zonedDateTime))
                'X' -> sb.append(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).format(zonedDateTime))
                'c' -> sb.append(
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                        .withLocale(locale)
                        .format(zonedDateTime),
                )
                else -> {
                    sb.append('%')
                    if (flag != null) sb.append(flag)
                    sb.append(spec)
                }
            }
            i = specIndex + 1
        }
        return sb.toString()
    }

    /**
     * Maps an Espanso `strftime` format string into a valid Java [DateTimeFormatter] pattern
     * with properly escaped/quoted literal characters.
     */
    fun toJavaDatePattern(strftimeFormat: String): String {
        val expanded = strftimeFormat
            .replace("%D", "%m/%d/%y")
            .replace("%F", "%Y-%m-%d")
            .replace("%T", "%H:%M:%S")
            .replace("%R", "%H:%M")
            .replace("%r", "%I:%M:%S %p")
        val sb = StringBuilder(expanded.length * 2)
        val literalBuffer = StringBuilder()

        fun flushLiterals() {
            if (literalBuffer.isEmpty()) return
            val text = literalBuffer.toString()
            literalBuffer.setLength(0)
            if (text.all { it !in 'A'..'Z' && it !in 'a'..'z' && it != '\'' }) {
                sb.append(text)
            } else {
                sb.append('\'')
                text.forEach { ch ->
                    if (ch == '\'') sb.append("''") else sb.append(ch)
                }
                sb.append('\'')
            }
        }

        var i = 0
        while (i < expanded.length) {
            val ch = expanded[i]
            if (ch == '%' && i + 1 < expanded.length) {
                val spec = expanded[i + 1]
                val mapped = when (spec) {
                    '%' -> {
                        literalBuffer.append('%')
                        null
                    }
                    'Y' -> "yyyy"
                    'y' -> "yy"
                    'm' -> "MM"
                    'b', 'h' -> "MMM"
                    'B' -> "MMMM"
                    'd' -> "dd"
                    'e' -> "d"
                    'j' -> "DDD"
                    'a' -> "EEE"
                    'A' -> "EEEE"
                    'u' -> "e"
                    'V' -> "ww"
                    'W', 'U' -> "ww"
                    'H', 'k' -> "HH"
                    'I', 'l' -> "hh"
                    'M' -> "mm"
                    'S' -> "ss"
                    'p', 'P' -> "a"
                    'z' -> "Z"
                    'Z' -> "z"
                    else -> {
                        literalBuffer.append('%').append(spec)
                        null
                    }
                }
                if (mapped != null) {
                    flushLiterals()
                    sb.append(mapped)
                }
                i += 2
            } else {
                literalBuffer.append(ch)
                i++
            }
        }
        flushLiterals()
        return sb.toString()
    }

    /** Locale-aware date/time presets for quick snippet insertion and `#3` UX improvements. */
    fun presetsForLocale(locale: Locale = Locale.getDefault()): List<DateFormatPreset> {
        val sample = ZonedDateTime.now()
        val isDayFirst = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            .withLocale(locale)
            .format(sample.withDayOfMonth(25).withMonth(12))
            .let { formatted -> formatted.indexOf("25") < formatted.indexOf("12") }
        val localShort = if (isDayFirst) "%d/%m/%Y" else "%m/%d/%Y"
        val localVerbose = if (isDayFirst) "%e %B %Y" else "%B %e, %Y"
        return listOf(
            DateFormatPreset("iso", "ISO Date", "%Y-%m-%d"),
            DateFormatPreset("local_short", "Local Date", localShort),
            DateFormatPreset("local_long", "Long Date", localVerbose.replace("%e", "%d")),
            DateFormatPreset("time_24", "24h Time", "%H:%M"),
            DateFormatPreset("time_12", "12h Time", "%I:%M %p"),
            DateFormatPreset("iso_datetime", "Date & Time", "%Y-%m-%d %H:%M"),
            DateFormatPreset("weekday_date", "Weekday + Date", "%A, $localShort"),
        )
    }

    private fun applyFlag(value: Int, width: Int, flag: Char?, defaultPad: Char): String = when (flag) {
        '-' -> value.toString()
        '_' -> value.toString().padStart(width, ' ')
        '0' -> value.toString().padStart(width, '0')
        else -> value.toString().padStart(width, defaultPad)
    }
}
