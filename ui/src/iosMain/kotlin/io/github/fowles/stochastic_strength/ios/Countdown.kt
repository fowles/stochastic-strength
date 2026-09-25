package io.github.fowles.stochastic_strength.ios

import kotlin.math.abs

/**
 * How far two computed end times may differ and still be the same countdown. The bus reports a
 * countdown as seconds remaining, once a second, so each tick's end (now + remaining) drifts by
 * milliseconds; a new rest moves it by tens of seconds.
 */
internal const val COUNTDOWN_TOLERANCE_MS = 2_000L

internal fun countdownEnd(nowMs: Long, secondsRemaining: Int): Long = nowMs + secondsRemaining * 1_000L

internal fun sameCountdown(a: Long?, b: Long?): Boolean =
    if (a == null || b == null) a == b else abs(a - b) <= COUNTDOWN_TOLERANCE_MS
