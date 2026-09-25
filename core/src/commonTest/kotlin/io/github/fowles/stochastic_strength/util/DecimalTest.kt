package io.github.fowles.stochastic_strength.util

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected strings are Java's `String.format(Locale.US, "%.Nf", x)` output, recorded verbatim. */
class DecimalTest {
    private data class Case(val value: Double, val places: Int, val expected: String)
    private data class FloatCase(val value: Float, val places: Int, val expected: String)

    private val cases = listOf(
        Case(0.0, 0, "0"), Case(0.0, 1, "0.0"), Case(-0.0, 1, "-0.0"),
        Case(0.15, 1, "0.2"), Case(0.25, 1, "0.3"), Case(1.005, 2, "1.01"), Case(0.125, 2, "0.13"),
        Case(0.5, 0, "1"), Case(1.5, 0, "2"), Case(2.5, 0, "3"), Case(0.5, 2, "0.50"),
        Case(-0.04, 0, "-0"), Case(-0.04, 1, "-0.0"), Case(-0.05, 1, "-0.1"),
        Case(1.0E-5, 1, "0.0"), Case(9.95, 1, "10.0"), Case(9.96, 0, "10"), Case(99.95, 1, "100.0"),
        Case(102.5, 0, "103"), Case(102.5, 2, "102.50"), Case(1234567.891, 1, "1234567.9"),
        Case(1.2345678E7, 2, "12345678.00"), Case(0.96, 1, "1.0"), Case(0.05, 1, "0.1"),
        Case(220.462, 1, "220.5"), Case(-3.14159, 2, "-3.14"),
        Case(1.0E21, 1, "1000000000000000000000.0"), Case(0.1, 2, "0.10"),
    )
    private val floatCases = listOf(
        FloatCase(0.15f, 1, "0.2"), FloatCase(2.25f, 1, "2.3"), FloatCase(61.25f, 1, "61.3"),
        FloatCase(0.1f, 2, "0.10"), FloatCase(99.95f, 1, "99.9"), FloatCase(99.95f, 0, "100"),
    )

    @Test
    fun matchesJavaFormat() {
        for (c in cases) assertEquals(c.expected, Decimal.format(c.value, c.places), "$c")
        for (c in floatCases) assertEquals(c.expected, Decimal.format(c.value, c.places), "$c")
    }
}
