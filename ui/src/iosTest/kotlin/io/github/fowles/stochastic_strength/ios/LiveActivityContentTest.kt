package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.ui.workout.WorkoutCommand
import io.github.fowles.stochastic_strength.ui.workout.WorkoutNotificationState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LiveActivityContentTest {
    private val now = 1_000_000L
    private val rest = WorkoutNotificationState.Resting(secondsRemaining = 90, progressMax = 90, upNextLabel = "Next: Set 2 · Bench", endsAtMs = now + 90_000)
    private val set = WorkoutNotificationState.ActiveSet(exerciseName = "Bench", weightLabel = "100 kg", repsLabel = "5 reps", setLabel = "Set 1 of 3")

    @Test
    fun warmupShowsDone() = assertEquals(
        LiveActivityContent(
            LiveActivityKind.Warmup, "Warming up · Bench", "Warm-up 1 of 3", null,
            listOf(LiveActivityButton(LiveActivityButtons.COMPLETE_WARMUP, "Done")),
        ),
        liveActivityContent(WorkoutNotificationState.WarmupSet(exerciseName = "Bench", warmupSetLabel = "Warm-up 1 of 3"), now),
    )

    @Test
    fun aWorkingSetShowsTheThreeFeedbackButtons() {
        val c = liveActivityContent(set, now)
        assertEquals(LiveActivityKind.Set, c.kind)
        assertEquals("Bench · Set 1 of 3", c.title)
        assertEquals("5 reps · 100 kg", c.subtitle)
        assertNull(c.countdownEndEpochMs)
        assertEquals(listOf("0-1 more", "2-4 more", "5+ more"), c.buttons.map { it.label })
    }

    @Test
    fun anUnstartedTimedSetShowsStart() {
        val c = liveActivityContent(
            WorkoutNotificationState.TimedActiveSet(exerciseName = "Plank", setLabel = "Set 1 of 3", secondsRemaining = null, progressMax = 60), now,
        )
        assertEquals(LiveActivityContent(
            LiveActivityKind.TimedSet, "Plank · Set 1 of 3", "60s", null,
            listOf(LiveActivityButton(LiveActivityButtons.START_TIMED_SET, "Start")),
        ), c)
    }

    @Test
    fun aRunningTimedSetCountsDownWithNoButtons() {
        val c = liveActivityContent(
            WorkoutNotificationState.TimedActiveSet(exerciseName = "Plank", setLabel = "Set 1 of 3", secondsRemaining = 45, progressMax = 60), now,
        )
        assertEquals(now + 45_000, c.countdownEndEpochMs)
        assertEquals(emptyList(), c.buttons)
    }

    @Test
    fun aRestCountsDownToAnEndDateWithSkip() = assertEquals(
        LiveActivityContent(
            LiveActivityKind.Rest, "Resting", "Next: Set 2 · Bench", now + 90_000,
            listOf(LiveActivityButton(LiveActivityButtons.SKIP_REST, "Skip")),
        ),
        liveActivityContent(rest, now),
    )

    @Test
    fun theFirstStateShows() =
        assertEquals(LiveActivityStep.Update(liveActivityContent(set, now)), liveActivityStep(null, set, now))

    @Test
    fun perSecondTicksOfOneRestAreDeduped() {
        var shown = liveActivityContent(rest, now)
        for (i in 1..89) {
            val step = liveActivityStep(shown, rest.copy(secondsRemaining = 90 - i), now + i * 1_003L)
            assertEquals(LiveActivityStep.None, step, "tick $i")
        }
    }

    @Test
    fun aNewRestUpdates() {
        val shown = liveActivityContent(rest, now)
        val next = rest.copy(endsAtMs = now + 120_000)
        assertEquals(LiveActivityStep.Update(liveActivityContent(next, now + 30_000)), liveActivityStep(shown, next, now + 30_000))
    }

    @Test
    fun aRestShowsItsCarriedEndWhateverTheTickTime() {
        assertEquals(now + 90_000, liveActivityContent(rest.copy(secondsRemaining = 50), now + 45_000).countdownEndEpochMs)
    }

    @Test
    fun aChangedLabelUpdatesButKeepsTheShownEndDate() {
        val shown = liveActivityContent(rest, now)
        val step = liveActivityStep(shown, rest.copy(secondsRemaining = 89, upNextLabel = "Finishing workout…"), now + 1_010)
        assertEquals(LiveActivityStep.Update(shown.copy(subtitle = "Finishing workout…")), step)
    }

    @Test
    fun theWorkoutEndingEndsIt() {
        assertEquals(LiveActivityStep.End, liveActivityStep(liveActivityContent(set, now), null, now))
        assertEquals(LiveActivityStep.None, liveActivityStep(null, null, now))
    }

    @Test
    fun buttonIdsMapToCommands() {
        assertEquals(WorkoutCommand.CompleteWarmupSet, commandForButton(LiveActivityButtons.COMPLETE_WARMUP))
        assertEquals(WorkoutCommand.StartTimedSet, commandForButton(LiveActivityButtons.START_TIMED_SET))
        assertEquals(WorkoutCommand.SkipRest, commandForButton(LiveActivityButtons.SKIP_REST))
        assertEquals(WorkoutCommand.RecordFeedback(SetFeedback.RIR_0_1), commandForButton(LiveActivityButtons.FEEDBACK_RIR_0_1))
        assertEquals(WorkoutCommand.RecordFeedback(SetFeedback.RIR_2_4), commandForButton(LiveActivityButtons.FEEDBACK_RIR_2_4))
        assertEquals(WorkoutCommand.RecordFeedback(SetFeedback.RIR_5_PLUS), commandForButton(LiveActivityButtons.FEEDBACK_RIR_5_PLUS))
        assertNull(commandForButton("feedback-hurt"))
        assertNull(commandForButton(""))
    }

    @Test
    fun everyButtonShownMapsToACommand() {
        val states = listOf(
            WorkoutNotificationState.WarmupSet("Bench", "Warm-up 1 of 3"), set, rest,
            WorkoutNotificationState.TimedActiveSet("Plank", "Set 1 of 3", null, 60),
        )
        for (b in states.flatMap { liveActivityContent(it, now).buttons }) {
            assertNotNull(commandForButton(b.id), b.id)
        }
    }
}
