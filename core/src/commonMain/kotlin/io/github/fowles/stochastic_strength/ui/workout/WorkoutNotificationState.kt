package io.github.fowles.stochastic_strength.ui.workout

sealed interface WorkoutNotificationState {
    data class WarmupSet(
        val exerciseName: String,
        val warmupSetLabel: String,
    ) : WorkoutNotificationState

    data class ActiveSet(
        val exerciseName: String,
        val weightLabel: String,
        val repsLabel: String,
        val setLabel: String,
    ) : WorkoutNotificationState

    data class TimedActiveSet(
        val exerciseName: String,
        val setLabel: String,
        val secondsRemaining: Int?,
        val progressMax: Int,
    ) : WorkoutNotificationState

    data class Resting(
        val secondsRemaining: Int,
        val progressMax: Int,
        val upNextLabel: String,
        /** When the rest ends, epoch ms — the same instant on every tick of one rest. */
        val endsAtMs: Long,
    ) : WorkoutNotificationState
}
