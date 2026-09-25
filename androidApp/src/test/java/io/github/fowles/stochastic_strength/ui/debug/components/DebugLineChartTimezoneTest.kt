// Temporary: this test reaches `internal` :ui code from :androidApp until Task 14 moves it into :ui.
@file:Suppress("INVISIBLE_REFERENCE")

package io.github.fowles.stochastic_strength.ui.debug.components

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the chart x-axis to the local calendar day so that dots and tick
 * labels agree with the event-row dates (which are rendered in the system
 * default zone).
 *
 * Without this, timestamps whose UTC date differs from their local date
 * land on the wrong day on the chart — a one-day visual offset relative
 * to the raw-data list.
 */
class DebugLineChartTimezoneTest {

    @Test
    fun `late evening east-coast timestamp maps to the local calendar day`() {
        val zone = TimeZone.of("America/New_York")
        // 2026-06-11 23:00 EDT = 2026-06-12 03:00 UTC
        // Local date is Jun 11; UTC date is Jun 12.
        val ts = LocalDateTime(2026, 6, 11, 23, 0).toInstant(zone).toEpochMilliseconds()

        assertEquals(
            kotlinx.datetime.LocalDate(2026, 6, 11).toEpochDays(),
            timestampToLocalEpochDay(ts, zone),
        )
    }

    @Test
    fun `early morning sydney timestamp maps to the local calendar day`() {
        val zone = TimeZone.of("Australia/Sydney")
        // 2026-06-12 06:00 AEST = 2026-06-11 20:00 UTC
        // Local date is Jun 12; UTC date is Jun 11.
        val ts = LocalDateTime(2026, 6, 12, 6, 0).toInstant(zone).toEpochMilliseconds()

        assertEquals(
            kotlinx.datetime.LocalDate(2026, 6, 12).toEpochDays(),
            timestampToLocalEpochDay(ts, zone),
        )
    }

    @Test
    fun `formatting a local epoch day renders the same calendar day in that zone`() {
        // Pins the literal output instead of re-deriving it through a formatter.
        val day = kotlinx.datetime.LocalDate(2026, 6, 11).toEpochDays()

        assertEquals("Jun 11", epochDayLabel(day))
    }
}
