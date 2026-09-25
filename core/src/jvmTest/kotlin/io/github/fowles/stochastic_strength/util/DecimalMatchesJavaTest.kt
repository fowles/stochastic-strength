package io.github.fowles.stochastic_strength.util

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalMatchesJavaTest {
    @Test
    fun agreesWithStringFormatOnRandomValues() {
        val r = Random(42)
        repeat(200_000) { i ->
            val x = when (i % 4) {
                0 -> r.nextDouble() * 500
                1 -> (r.nextDouble() * 300).toFloat().toDouble() // a widened Float, as WeightFormatter passes
                2 -> kotlin.math.round(r.nextDouble() * 4000) / 40.0 // on the 2.5 kg grid
                else -> (r.nextDouble() - 0.5) * 10.0.pow(r.nextInt(12) - 6)
            }
            for (p in 0..3) assertEquals("x=$x p=$p", String.format(Locale.US, "%.${p}f", x), Decimal.format(x, p))
        }
    }

    private fun Double.pow(n: Int) = Math.pow(this, n.toDouble())
}
