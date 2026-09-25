package io.github.fowles.stochastic_strength.util

import kotlin.math.abs

/**
 * Fixed-point formatting identical to the JVM's `String.format(Locale.US, "%.Nf", x)`, for common
 * code (Kotlin/Native has no `String.format`). Java rounds the *shortest* decimal representation of
 * the double HALF_UP — `1.005` → `1.01` even though the binary value is just below it — so this works
 * on `toString()`'s digits rather than on arithmetic. A Float is widened first, exactly as Java's
 * formatter widens it. The separator is always '.': the app is English-only.
 */
object Decimal {
    fun format(value: Float, places: Int): String = format(value.toDouble(), places)

    fun format(value: Double, places: Int): String {
        require(places >= 0) { "places must be >= 0, was $places" }
        if (value.isNaN() || value.isInfinite()) return value.toString()
        val negative = value < 0.0 || (value == 0.0 && 1.0 / value < 0.0)
        var (digits, pointPos) = shortestDigits(abs(value))

        val keep = pointPos + places
        if (keep < digits.size) {
            val roundUp = keep >= 0 && digits[keep] >= 5
            digits = if (keep > 0) digits.subList(0, keep).toMutableList() else mutableListOf()
            if (roundUp) {
                var i = digits.lastIndex
                while (i >= 0 && digits[i] == 9) { digits[i] = 0; i-- }
                if (i >= 0) digits[i]++ else { digits.add(0, 1); pointPos++ }
            }
        }

        val sb = StringBuilder()
        if (negative) sb.append('-')
        if (pointPos <= 0) sb.append('0') else for (i in 0 until pointPos) sb.append(digits.getOrElse(i) { 0 })
        if (places > 0) {
            sb.append('.')
            for (k in 0 until places) {
                val i = pointPos + k
                sb.append(if (i < 0) 0 else digits.getOrElse(i) { 0 })
            }
        }
        return sb.toString()
    }

    /**
     * The significant digits of [x] (≥ 0) as `toString()` prints them, and where the decimal point
     * falls: `pointPos` digits precede it (≤ 0 means leading zeros after "0.").
     */
    private fun shortestDigits(x: Double): Pair<MutableList<Int>, Int> {
        val s = x.toString()
        val e = s.indexOfFirst { it == 'E' || it == 'e' }
        val mantissa = if (e >= 0) s.substring(0, e) else s
        val exponent = if (e >= 0) s.substring(e + 1).toInt() else 0
        val dot = mantissa.indexOf('.')
        val intPart = if (dot >= 0) mantissa.substring(0, dot) else mantissa
        val fracPart = if (dot >= 0) mantissa.substring(dot + 1) else ""
        val digits = (intPart + fracPart).map { it - '0' }.toMutableList()
        var pointPos = intPart.length + exponent
        while (digits.size > 1 && digits[0] == 0) { digits.removeAt(0); pointPos-- }
        if (digits.all { it == 0 }) return mutableListOf(0) to 1
        return digits to pointPos
    }
}
