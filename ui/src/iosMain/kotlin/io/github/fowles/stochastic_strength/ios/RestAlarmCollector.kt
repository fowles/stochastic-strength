package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.ui.workout.WorkoutNotificationState
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import io.github.fowles.stochastic_strength.util.nowMs

/** The one pending rest notification's identifier: a new rest replaces it, leaving a rest cancels it. */
internal const val REST_OVER_ID = "rest-over"

/** The scheduled rest-over notification. It outlives the process — that is its purpose. */
interface RestAlarm {
    fun schedule(fireAtEpochMs: Long, body: String)
    fun cancel()
}

internal sealed interface RestAlarmStep {
    data class Schedule(val fireAtEpochMs: Long, val body: String) : RestAlarmStep
    data object Cancel : RestAlarmStep
    data object None : RestAlarmStep
}

/**
 * Entering a rest schedules its end; the same rest ticking changes nothing; a new rest replaces
 * it; leaving the rest for any reason (skip, undo, rest over, Save, Discard) cancels it.
 */
internal fun restAlarmStep(scheduledFireAtMs: Long?, state: WorkoutNotificationState?, nowMs: Long): RestAlarmStep {
    if (state !is WorkoutNotificationState.Resting) {
        return if (scheduledFireAtMs != null) RestAlarmStep.Cancel else RestAlarmStep.None
    }
    val fireAt = countdownEnd(nowMs, state.secondsRemaining)
    return if (sameCountdown(scheduledFireAtMs, fireAt)) RestAlarmStep.None
    else RestAlarmStep.Schedule(fireAt, state.upNextLabel)
}

/** In the foreground the in-app haptic marks the rest's end, so the rest alarm stays hidden. */
internal fun showsInForeground(identifier: String): Boolean = identifier != REST_OVER_ID

/** Runs [restAlarmStep] over the bus. */
internal class RestAlarmCollector(private val bus: WorkoutSessionBus, private val alarm: RestAlarm) {
    suspend fun run() {
        var scheduled: Long? = null
        bus.notificationState.collect { state ->
            when (val step = restAlarmStep(scheduled, state, nowMs())) {
                is RestAlarmStep.Schedule -> {
                    alarm.schedule(step.fireAtEpochMs, step.body)
                    scheduled = step.fireAtEpochMs
                }
                RestAlarmStep.Cancel -> {
                    alarm.cancel()
                    scheduled = null
                }
                RestAlarmStep.None -> Unit
            }
        }
    }
}
