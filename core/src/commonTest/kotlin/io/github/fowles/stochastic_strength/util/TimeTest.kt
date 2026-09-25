package io.github.fowles.stochastic_strength.util

import kotlin.test.Test
import kotlin.test.assertTrue

class TimeTest {
    @Test
    fun nowMs_isAfter2025() {
        // 2025-01-01T00:00:00Z. Catches a seconds-vs-millis slip, which is the only way to get this wrong.
        assertTrue(nowMs() > 1_735_689_600_000L)
    }
}
