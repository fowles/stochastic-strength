package io.github.fowles.stochastic_strength.domain.history

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth

sealed interface HistoryRow {
    data class MonthHeader(val month: YearMonth) : HistoryRow
    data class Entry(val itemIndex: Int, val date: LocalDate) : HistoryRow
}

object HistoryRows {

    fun localDate(epochMs: Long, zone: TimeZone): LocalDate =
        Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date

    fun workoutDays(startTimesMs: List<Long>, zone: TimeZone): Set<LocalDate> =
        startTimesMs.map { localDate(it, zone) }.toSet()

    fun buildRows(dates: List<LocalDate>): List<HistoryRow> {
        val rows = mutableListOf<HistoryRow>()
        var currentMonth: YearMonth? = null
        dates.forEachIndexed { index, date ->
            val month = date.yearMonth
            if (month != currentMonth) {
                rows += HistoryRow.MonthHeader(month)
                currentMonth = month
            }
            rows += HistoryRow.Entry(index, date)
        }
        return rows
    }

    fun firstRowIndexForDate(rows: List<HistoryRow>, date: LocalDate): Int? {
        val idx = rows.indexOfFirst { it is HistoryRow.Entry && it.date == date }
        return if (idx >= 0) idx else null
    }
}
