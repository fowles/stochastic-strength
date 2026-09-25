package io.github.fowles.stochastic_strength.ios

import kotlin.test.Test
import kotlin.test.assertEquals

class StartupReconcileTest {
    @Test
    fun aResumableSessionAdoptsWhateverWasRecovered() {
        val keepAll = ReconcilePlan(discardRecoveredWorkout = false, endLiveActivities = false, cancelRestAlarm = false)
        assertEquals(keepAll, reconcilePlan(hasResumableSession = true, recoveredWorkout = true))
        assertEquals(keepAll, reconcilePlan(hasResumableSession = true, recoveredWorkout = false))
    }

    @Test
    fun noResumableSessionClearsEverything() {
        assertEquals(
            ReconcilePlan(discardRecoveredWorkout = true, endLiveActivities = true, cancelRestAlarm = true),
            reconcilePlan(hasResumableSession = false, recoveredWorkout = true),
        )
        assertEquals(
            ReconcilePlan(discardRecoveredWorkout = false, endLiveActivities = true, cancelRestAlarm = true),
            reconcilePlan(hasResumableSession = false, recoveredWorkout = false),
        )
    }
}
