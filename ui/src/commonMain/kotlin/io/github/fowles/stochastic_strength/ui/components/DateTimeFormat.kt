package io.github.fowles.stochastic_strength.ui.components

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// English names throughout: the app is English-only (the old code followed the device locale).
private val DATETIME_FORMAT = LocalDateTime.Format {
    monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); day(Padding.NONE); chars(", "); year()
    chars(" · "); amPmHour(Padding.NONE); char(':'); minute(); char(' '); amPmMarker("AM", "PM")
}

/** "EEEE, MMM d · h:mm a": the summary screen's session date. */
private val WEEKDAY_DATETIME_FORMAT = LocalDateTime.Format {
    dayOfWeek(DayOfWeekNames.ENGLISH_FULL); chars(", "); monthName(MonthNames.ENGLISH_ABBREVIATED); char(' ')
    day(Padding.NONE); chars(" · "); amPmHour(Padding.NONE); char(':'); minute(); char(' '); amPmMarker("AM", "PM")
}

/** "MMM d": chart axes and markers. */
val MONTH_DAY_FORMAT = LocalDate.Format { monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); day(Padding.NONE) }

/** "EEEE, MMM d": the exercise-detail session header. */
val WEEKDAY_MONTH_DAY_FORMAT = LocalDate.Format {
    dayOfWeek(DayOfWeekNames.ENGLISH_FULL); chars(", "); monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); day(Padding.NONE)
}

/** "MMM yyyy": the calendar's per-month column title. */
val MONTH_YEAR_FORMAT = YearMonth.Format { monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); year() }

/** "MMMM yyyy": the history list's month divider row. */
val FULL_MONTH_YEAR_FORMAT = YearMonth.Format { monthName(MonthNames.ENGLISH_FULL); char(' '); year() }

/** Calendar column heads, Monday first — kotlinx-datetime has no narrow weekday names. */
val NARROW_WEEKDAYS = listOf("M", "T", "W", "T", "F", "S", "S")

internal fun formatDateTime(epochMs: Long): String =
    Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault()).format(DATETIME_FORMAT)

internal fun formatWeekdayDateTime(epochMs: Long): String =
    Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault()).format(WEEKDAY_DATETIME_FORMAT)
