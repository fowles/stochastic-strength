package io.github.fowles.stochastic_strength.util

import kotlin.time.Clock

/** Wall-clock epoch milliseconds — the common-code stand-in for `System.currentTimeMillis()`. */
fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
