package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.ui.workout.SessionEnd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkoutKeepAliveTest {
    @Test
    fun aWorkoutGoingLiveBeginsASession() =
        assertEquals(KeepAliveAction.Begin, keepAliveAction(active = false, KeepAliveEvent.Live))

    @Test
    fun anAdoptedSessionIsNotBegunTwice() =
        assertNull(keepAliveAction(active = true, KeepAliveEvent.Live))

    @Test
    fun theNotificationClearingDoesNothingOnItsOwn() {
        assertNull(keepAliveAction(active = true, KeepAliveEvent.Idle))
        assertNull(keepAliveAction(active = false, KeepAliveEvent.Idle))
    }

    @Test
    fun savedEndsAndSavesAtTheWorkoutsEnd() =
        assertEquals(
            KeepAliveAction.Save(2_000L),
            keepAliveAction(active = true, KeepAliveEvent.Ended(SessionEnd.Saved(startMs = 1_000L, endMs = 2_000L))),
        )

    @Test
    fun discardedDiscards() =
        assertEquals(KeepAliveAction.Discard, keepAliveAction(active = true, KeepAliveEvent.Ended(SessionEnd.Discarded)))

    @Test
    fun anEndWithNoSessionDoesNothing() {
        assertNull(keepAliveAction(active = false, KeepAliveEvent.Ended(SessionEnd.Saved(1_000L, 2_000L))))
        assertNull(keepAliveAction(active = false, KeepAliveEvent.Ended(SessionEnd.Discarded)))
    }
}
