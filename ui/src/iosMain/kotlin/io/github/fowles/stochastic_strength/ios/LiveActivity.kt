package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.ui.workout.WorkoutCommand
import io.github.fowles.stochastic_strength.ui.workout.WorkoutNotificationState
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

enum class LiveActivityKind { Warmup, Set, TimedSet, Rest }

/** A Live Activity button: [id] comes back through `IosApp.send(action:)` when it is tapped. */
data class LiveActivityButton(val id: String, val label: String)

/**
 * Everything the Live Activity shows, flat, so Swift never sees the sealed
 * WorkoutNotificationState. A countdown is an end date — the widget renders it with
 * `Text(timerInterval:)` and ActivityKit needs no per-second update.
 */
data class LiveActivityContent(
    val kind: LiveActivityKind,
    val title: String,
    val subtitle: String,
    val countdownEndEpochMs: Long?,
    val buttons: List<LiveActivityButton>,
)

/** ActivityKit, implemented in Swift. At most one activity; [update] starts it if none is showing. */
interface LiveActivityPresenter {
    fun update(content: LiveActivityContent)
    fun end()
}

/** Button ids — the only thing the Swift intent carries. */
object LiveActivityButtons {
    const val COMPLETE_WARMUP = "complete-warmup"
    const val START_TIMED_SET = "start-timed-set"
    const val SKIP_REST = "skip-rest"
    const val FEEDBACK_RIR_0_1 = "feedback-rir-0-1"
    const val FEEDBACK_RIR_2_4 = "feedback-rir-2-4"
    const val FEEDBACK_RIR_5_PLUS = "feedback-rir-5-plus"
}

// The same three feedback buttons as the Android notification.
private val FEEDBACK = listOf(
    Triple(LiveActivityButtons.FEEDBACK_RIR_0_1, "0-1 more", SetFeedback.RIR_0_1),
    Triple(LiveActivityButtons.FEEDBACK_RIR_2_4, "2-4 more", SetFeedback.RIR_2_4),
    Triple(LiveActivityButtons.FEEDBACK_RIR_5_PLUS, "5+ more", SetFeedback.RIR_5_PLUS),
)

internal fun commandForButton(id: String): WorkoutCommand? = when (id) {
    LiveActivityButtons.COMPLETE_WARMUP -> WorkoutCommand.CompleteWarmupSet
    LiveActivityButtons.START_TIMED_SET -> WorkoutCommand.StartTimedSet
    LiveActivityButtons.SKIP_REST -> WorkoutCommand.SkipRest
    else -> FEEDBACK.firstOrNull { it.first == id }?.let { WorkoutCommand.RecordFeedback(it.third) }
}

/** Texts and buttons mirror the Android notification (WorkoutNotificationService). */
internal fun liveActivityContent(state: WorkoutNotificationState, nowMs: Long): LiveActivityContent = when (state) {
    is WorkoutNotificationState.WarmupSet -> LiveActivityContent(
        LiveActivityKind.Warmup, "Warming up · ${state.exerciseName}", state.warmupSetLabel, null,
        listOf(LiveActivityButton(LiveActivityButtons.COMPLETE_WARMUP, "Done")),
    )
    is WorkoutNotificationState.ActiveSet -> LiveActivityContent(
        LiveActivityKind.Set, "${state.exerciseName} · ${state.setLabel}", "${state.repsLabel} · ${state.weightLabel}", null,
        FEEDBACK.map { LiveActivityButton(it.first, it.second) },
    )
    is WorkoutNotificationState.TimedActiveSet -> {
        val title = "${state.exerciseName} · ${state.setLabel}"
        val remaining = state.secondsRemaining
        if (remaining == null) {
            LiveActivityContent(
                LiveActivityKind.TimedSet, title, "${state.progressMax}s", null,
                listOf(LiveActivityButton(LiveActivityButtons.START_TIMED_SET, "Start")),
            )
        } else {
            LiveActivityContent(LiveActivityKind.TimedSet, title, "", countdownEnd(nowMs, remaining), emptyList())
        }
    }
    is WorkoutNotificationState.Resting -> LiveActivityContent(
        LiveActivityKind.Rest, "Resting", state.upNextLabel, countdownEnd(nowMs, state.secondsRemaining),
        listOf(LiveActivityButton(LiveActivityButtons.SKIP_REST, "Skip")),
    )
}

internal sealed interface LiveActivityStep {
    data class Update(val content: LiveActivityContent) : LiveActivityStep
    data object End : LiveActivityStep
    data object None : LiveActivityStep
}

/**
 * ActivityKit is updated only when what it shows changes. A countdown tick recomputes the same
 * end date give or take drift, so the shown end is kept whenever [sameCountdown] says it is the
 * same countdown; everything else compares by value.
 */
internal fun liveActivityStep(shown: LiveActivityContent?, state: WorkoutNotificationState?, nowMs: Long): LiveActivityStep {
    if (state == null) return if (shown != null) LiveActivityStep.End else LiveActivityStep.None
    val fresh = liveActivityContent(state, nowMs)
    val next = if (shown != null && sameCountdown(shown.countdownEndEpochMs, fresh.countdownEndEpochMs)) {
        fresh.copy(countdownEndEpochMs = shown.countdownEndEpochMs)
    } else {
        fresh
    }
    return if (next == shown) LiveActivityStep.None else LiveActivityStep.Update(next)
}

private sealed interface LiveActivityEvent {
    data class State(val state: WorkoutNotificationState?) : LiveActivityEvent
    /** A resumed session that finished before this collector subscribed leaves `shown == null`
     * with `notificationState` never going live, so [liveActivityStep] never sees an End to fire.
     * `sessionEnded` (replayed, see WorkoutSessionBus) closes that gap directly. */
    data object Ended : LiveActivityEvent
}

/** Runs [liveActivityStep] over the bus, plus an unconditional end on [WorkoutSessionBus.sessionEnded] —
 * `presenter.end()` is a no-op when nothing is showing (ActivityKitPresenter.end ends every activity
 * of the type, or none). */
internal class LiveActivityCollector(private val bus: WorkoutSessionBus, private val presenter: LiveActivityPresenter) {
    suspend fun run() {
        var shown: LiveActivityContent? = null
        merge(
            bus.notificationState.map { LiveActivityEvent.State(it) },
            bus.sessionEnded.map { LiveActivityEvent.Ended },
        ).collect { event ->
            when (event) {
                is LiveActivityEvent.State -> when (val step = liveActivityStep(shown, event.state, nowMs())) {
                    is LiveActivityStep.Update -> {
                        presenter.update(step.content)
                        shown = step.content
                    }
                    LiveActivityStep.End -> {
                        presenter.end()
                        shown = null
                    }
                    LiveActivityStep.None -> Unit
                }
                LiveActivityEvent.Ended -> {
                    presenter.end()
                    shown = null
                }
            }
        }
    }
}
