package dev.diego.expanda.engine

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** First or last day of the month that a date variable lands on. */
enum class MonthEdge(val param: String) {
    START("start"),
    END("end"),
    ;

    companion object {
        fun fromParam(raw: String?): MonthEdge? =
            entries.firstOrNull { it.param.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Relative rule of a date variable, applied in this order:
 *
 * 1. [offsetSeconds]: Espanso's standard `offset` param, in seconds. Kept as is for compatibility.
 * 2. [nextWeekday]: the next occurrence of that weekday, strictly after the shifted day
 *    (on a Monday, "next Monday" is seven days later). Extra param `weekday`.
 * 3. [monthEdge]: first or last day of the resulting month, keeping the time of day.
 *    Extra param `month_edge`.
 *
 * Espanso desktop ignores the two extra params and renders the plain `offset`, so the
 * weekday and month presets degrade to "shifted by the offset" there.
 */
data class DateSpec(
    val offsetSeconds: Long = 0L,
    val nextWeekday: DayOfWeek? = null,
    val monthEdge: MonthEdge? = null,
) {
    /** [zoned] must already be expressed in the target timezone. */
    fun resolve(zoned: ZonedDateTime): ZonedDateTime {
        var result = zoned.plusSeconds(offsetSeconds)
        nextWeekday?.let { day ->
            val daysAhead = ((day.value - result.dayOfWeek.value) + 7) % 7
            result = result.plusDays(if (daysAhead == 0) 7L else daysAhead.toLong())
        }
        monthEdge?.let { edge ->
            result = when (edge) {
                MonthEdge.START -> result.with(TemporalAdjusters.firstDayOfMonth())
                MonthEdge.END -> result.with(TemporalAdjusters.lastDayOfMonth())
            }
        }
        return result
    }

    companion object {
        const val PARAM_OFFSET = "offset"
        const val PARAM_WEEKDAY = "weekday"
        const val PARAM_MONTH_EDGE = "month_edge"

        fun fromParams(params: JSONObject): DateSpec = DateSpec(
            offsetSeconds = DateFormatMapper.parseOffsetSeconds(params.optString(PARAM_OFFSET)),
            nextWeekday = parseWeekday(params.optString(PARAM_WEEKDAY)),
            monthEdge = MonthEdge.fromParam(params.optString(PARAM_MONTH_EDGE)),
        )

        /** Accepts an English day name (case-insensitive) or an ISO number, 1 = Monday. */
        fun parseWeekday(raw: String?): DayOfWeek? {
            val value = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (value.isEmpty()) return null
            value.toIntOrNull()?.let { number -> return DayOfWeek.entries.firstOrNull { it.value == number } }
            return DayOfWeek.entries.firstOrNull { it.name.lowercase(Locale.ROOT) == value }
        }

        fun weekdayParam(day: DayOfWeek): String = day.name.lowercase(Locale.ROOT)
    }
}

/** Presets offered by the date editor. Each maps to a [DateSpec] shape. */
enum class DatePreset {
    TODAY,
    TOMORROW,
    YESTERDAY,
    IN_DAYS,
    IN_WEEKS,
    NEXT_WEEKDAY,
    MONTH_START,
    MONTH_END,
    ;

    companion object {
        private const val DAY = 86_400L
        private const val WEEK = 7L * DAY

        /** Builds the spec for a preset. [amount] is days or weeks for the N-based presets. */
        fun spec(preset: DatePreset, amount: Long = 1L, weekday: DayOfWeek = DayOfWeek.MONDAY): DateSpec =
            when (preset) {
                TODAY -> DateSpec()
                TOMORROW -> DateSpec(offsetSeconds = DAY)
                YESTERDAY -> DateSpec(offsetSeconds = -DAY)
                IN_DAYS -> DateSpec(offsetSeconds = amount * DAY)
                IN_WEEKS -> DateSpec(offsetSeconds = amount * WEEK)
                NEXT_WEEKDAY -> DateSpec(nextWeekday = weekday)
                MONTH_START -> DateSpec(monthEdge = MonthEdge.START)
                MONTH_END -> DateSpec(monthEdge = MonthEdge.END)
            }

        /** The preset a spec corresponds to, or null for custom offsets (hours, minutes, mixed). */
        fun of(spec: DateSpec): DatePreset? {
            val offset = spec.offsetSeconds
            return when {
                spec.nextWeekday != null && offset == 0L && spec.monthEdge == null -> NEXT_WEEKDAY
                spec.monthEdge == MonthEdge.START && offset == 0L && spec.nextWeekday == null -> MONTH_START
                spec.monthEdge == MonthEdge.END && offset == 0L && spec.nextWeekday == null -> MONTH_END
                spec.nextWeekday != null || spec.monthEdge != null -> null
                offset == 0L -> TODAY
                offset == DAY -> TOMORROW
                offset == -DAY -> YESTERDAY
                offset > 0L && offset % WEEK == 0L -> IN_WEEKS
                offset % DAY == 0L -> IN_DAYS
                else -> null
            }
        }
    }
}

/** Unit used by the exact-offset row of the date editor. */
enum class DateOffsetUnit(val seconds: Long) {
    DAYS(86_400L),
    HOURS(3_600L),
    MINUTES(60L),
    SECONDS(1L),
}

fun preferredOffsetUnit(seconds: Long): DateOffsetUnit = when {
    seconds == 0L -> DateOffsetUnit.DAYS
    seconds % DateOffsetUnit.DAYS.seconds == 0L -> DateOffsetUnit.DAYS
    seconds % DateOffsetUnit.HOURS.seconds == 0L -> DateOffsetUnit.HOURS
    seconds % DateOffsetUnit.MINUTES.seconds == 0L -> DateOffsetUnit.MINUTES
    else -> DateOffsetUnit.SECONDS
}

fun formatOffsetAmount(seconds: Long, unit: DateOffsetUnit): String {
    val amount = seconds.toDouble() / unit.seconds.toDouble()
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

/** Keeps digits, one leading minus and one decimal separator. Accepts a comma as decimal mark. */
fun sanitizeOffsetInput(input: String): String {
    val normalized = input.replace(',', '.')
    val result = StringBuilder()
    normalized.forEachIndexed { index, char ->
        when {
            char.isDigit() -> result.append(char)
            char == '-' && index == 0 && result.isEmpty() -> result.append(char)
            char == '.' && '.' !in result -> result.append(char)
        }
    }
    return result.toString()
}

/** Converts a typed amount and unit into whole seconds, rounding to the nearest second. */
fun offsetSecondsOf(amount: String, unit: DateOffsetUnit): Long =
    ((amount.toDoubleOrNull() ?: 0.0) * unit.seconds.toDouble()).let { Math.round(it) }
