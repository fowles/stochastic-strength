package io.github.fowles.stochastic_strength.domain.history

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryRowsTest {

    private val zone = TimeZone.of("America/New_York")

    private fun ms(y: Int, m: Int, d: Int, h: Int = 12): Long {
        val startOfDay = LocalDate(y, m, d).atStartOfDayIn(zone).toEpochMilliseconds()
        return startOfDay + h * 60 * 60 * 1000L
    }

    @Test
    fun `workoutDays collapses multiple sessions on one day and uses the zone`() {
        val days = HistoryRows.workoutDays(listOf(ms(2026, 7, 4, 9), ms(2026, 7, 4, 18), ms(2026, 7, 1)), zone)
        assertEquals(setOf(LocalDate(2026, 7, 4), LocalDate(2026, 7, 1)), days)
    }

    @Test
    fun `buildRows inserts a header at each month boundary, newest first`() {
        val dates = listOf(
            LocalDate(2026, 7, 17),
            LocalDate(2026, 7, 2),
            LocalDate(2026, 6, 28),
        )
        val rows = HistoryRows.buildRows(dates)
        assertEquals(
            listOf(
                HistoryRow.MonthHeader(YearMonth(2026, 7)),
                HistoryRow.Entry(0, dates[0]),
                HistoryRow.Entry(1, dates[1]),
                HistoryRow.MonthHeader(YearMonth(2026, 6)),
                HistoryRow.Entry(2, dates[2]),
            ),
            rows,
        )
    }

    @Test
    fun `firstRowIndexForDate finds the entry row position`() {
        val dates = listOf(LocalDate(2026, 7, 17), LocalDate(2026, 7, 2))
        val rows = HistoryRows.buildRows(dates)
        assertEquals(2, HistoryRows.firstRowIndexForDate(rows, LocalDate(2026, 7, 2)))
        assertNull(HistoryRows.firstRowIndexForDate(rows, LocalDate(2026, 1, 1)))
    }

    @Test
    fun `buildRows on empty input is empty`() {
        assertEquals(emptyList<HistoryRow>(), HistoryRows.buildRows(emptyList()))
    }
}
