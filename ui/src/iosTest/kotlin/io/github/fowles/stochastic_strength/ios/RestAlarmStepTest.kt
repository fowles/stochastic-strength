package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.ui.workout.WorkoutNotificationState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestAlarmStepTest {
    private val now = 1_000_000L
    private val rest = WorkoutNotificationState.Resting(secondsRemaining = 90, progressMax = 90, upNextLabel = "Next: Set 2 · Bench")
    private val set = WorkoutNotificationState.ActiveSet(exerciseName = "Bench", weightLabel = "100 kg", repsLabel = "5 reps", setLabel = "Set 2 of 3")

    @Test
    fun enteringARestSchedulesItsEnd() =
        assertEquals(RestAlarmStep.Schedule(now + 90_000, "Next: Set 2 · Bench"), restAlarmStep(null, rest, now))

    @Test
    fun theSameRestTickingIsNotRescheduled() =
        assertEquals(RestAlarmStep.None, restAlarmStep(now + 90_000, rest.copy(secondsRemaining = 89), now + 1_004))

    @Test
    fun aNewRestReplacesTheOld() =
        assertEquals(RestAlarmStep.Schedule(now + 120_000, rest.upNextLabel), restAlarmStep(now + 90_000, rest, now + 30_000))

    @Test
    fun leavingTheRestCancels() {
        assertEquals(RestAlarmStep.Cancel, restAlarmStep(now + 90_000, set, now + 10_000))
        assertEquals(RestAlarmStep.Cancel, restAlarmStep(now + 90_000, null, now + 10_000))
    }

    @Test
    fun noRestAndNothingScheduledIsANoOp() {
        assertEquals(RestAlarmStep.None, restAlarmStep(null, set, now))
        assertEquals(RestAlarmStep.None, restAlarmStep(null, null, now))
    }

    @Test
    fun aWholeRestSchedulesOnceAndCancelsOnce() {
        val states = listOf(null, set) + (90 downTo 1).map { rest.copy(secondsRemaining = it) } + listOf(set, null)
        var scheduled: Long? = null
        val steps = states.mapIndexed { i, s ->
            restAlarmStep(scheduled, s, now + i * 1_003L).also { step ->
                when (step) {
                    is RestAlarmStep.Schedule -> scheduled = step.fireAtEpochMs
                    RestAlarmStep.Cancel -> scheduled = null
                    RestAlarmStep.None -> Unit
                }
            }
        }
        assertEquals(1, steps.count { it is RestAlarmStep.Schedule })
        assertEquals(1, steps.count { it == RestAlarmStep.Cancel })
    }

    @Test
    fun onlyTheRestAlarmIsHiddenInTheForeground() {
        assertFalse(showsInForeground(REST_OVER_ID))
        assertTrue(showsInForeground("strava-export"))
    }
}
