package io.github.fowles.stochastic_strength.ui.workout

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

class WorkoutSessionBus {
    val notificationState = MutableStateFlow<WorkoutNotificationState?>(null)
    val commandFlow = MutableSharedFlow<WorkoutCommand>(extraBufferCapacity = 8)

    /**
     * How a workout ended, for platform surfaces that must tell a kept workout from a thrown-away
     * one (iOS saves the first to Apple Health and discards the second). [notificationState] going
     * null can't say which. Android ignores it. `replay = 1` closes a startup race: a resumed
     * session whose rest already elapsed can finish before iOS's collectors subscribe (they wait
     * on the startup reconcile), and without a replay that emission would be lost — leaving the
     * adopted HealthKit session (and, before its own fix, the Live Activity) running forever. Only
     * this process's own emissions are ever replayed, so a fresh process sees nothing stale.
     */
    val sessionEnded = MutableSharedFlow<SessionEnd>(replay = 1, extraBufferCapacity = 8)
}

sealed interface SessionEnd {
    data class Saved(val startMs: Long, val endMs: Long) : SessionEnd
    data object Discarded : SessionEnd
}
