package io.github.fowles.stochastic_strength.ui.workout

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

class WorkoutSessionBus {
    val notificationState = MutableStateFlow<WorkoutNotificationState?>(null)
    val commandFlow = MutableSharedFlow<WorkoutCommand>(extraBufferCapacity = 8)

    /**
     * How a workout ended, for platform surfaces that must tell a kept workout from a thrown-away
     * one (iOS saves the first to Apple Health and discards the second). [notificationState] going
     * null can't say which. Android ignores it.
     */
    val sessionEnded = MutableSharedFlow<SessionEnd>(extraBufferCapacity = 8)
}

sealed interface SessionEnd {
    data class Saved(val startMs: Long, val endMs: Long) : SessionEnd
    data object Discarded : SessionEnd
}
