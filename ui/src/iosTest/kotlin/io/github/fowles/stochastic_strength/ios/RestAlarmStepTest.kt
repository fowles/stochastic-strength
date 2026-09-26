package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.ui.workout.WorkoutNotificationState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestAlarmStepTest {
    private val now = 1_000_000L
    private val rest = WorkoutNotificationState.Resting(secondsRemaining = 90, progressMax = 90, upNextLabel = "Next: Set 2 · Bench", endsAtMs = now + 90_000)
    private val set = WorkoutNotificationState.ActiveSet(exerciseName = "Bench", weightLabel = "100 kg", repsLabel = "5 reps", setLabel = "Set 2 of 3")

    @Test
    fun enteringARestSchedulesItsEnd() =
        assertEquals(RestAlarmStep.Schedule(now + 90_000, "Next: Set 2 · Bench"), restAlarmStep(null, rest))

    @Test
    fun theSameRestTickingIsNotRescheduled() =
        assertEquals(RestAlarmStep.None, restAlarmStep(now + 90_000, rest.copy(secondsRemaining = 89)))

    @Test
    fun aNewRestReplacesTheOld() {
        val next = rest.copy(endsAtMs = now + 120_000)
        assertEquals(RestAlarmStep.Schedule(now + 120_000, rest.upNextLabel), restAlarmStep(now + 90_000, next))
    }

    @Test
    fun aStalledTickerIsStillTheSameRest() {
        // Suspended for 40 s: the next tick reports 50 s left at a time the old rule read as a
        // new rest ending 40 s later. The end is carried, so nothing is rescheduled.
        assertEquals(RestAlarmStep.None, restAlarmStep(now + 90_000, rest.copy(secondsRemaining = 50)))
    }

    @Test
    fun leavingTheRestCancels() {
        assertEquals(RestAlarmStep.Cancel, restAlarmStep(now + 90_000, set))
        assertEquals(RestAlarmStep.Cancel, restAlarmStep(now + 90_000, null))
    }

    @Test
    fun noRestAndNothingScheduledIsANoOp() {
        assertEquals(RestAlarmStep.None, restAlarmStep(null, set))
        assertEquals(RestAlarmStep.None, restAlarmStep(null, null))
    }

    @Test
    fun aWholeRestSchedulesOnceAndCancelsOnce() {
        val states = listOf(null, set) + (90 downTo 1).map { rest.copy(secondsRemaining = it) } + listOf(set, null)
        var scheduled: Long? = null
        val steps = states.map { s ->
            restAlarmStep(scheduled, s).also { step ->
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
