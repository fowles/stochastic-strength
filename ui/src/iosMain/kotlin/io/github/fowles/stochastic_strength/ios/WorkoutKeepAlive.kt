package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.ui.workout.SessionEnd
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

internal sealed interface KeepAliveEvent {
    /** The bus shows a live workout (notificationState non-null). */
    data object Live : KeepAliveEvent
    /** The bus shows none. Says nothing about how the workout ended — [Ended] does. */
    data object Idle : KeepAliveEvent
    data class Ended(val end: SessionEnd) : KeepAliveEvent
}

internal sealed interface KeepAliveAction {
    data object Begin : KeepAliveAction
    data class Save(val endEpochMs: Long) : KeepAliveAction
    data object Discard : KeepAliveAction
}

/**
 * The keep-alive rule. A workout going live begins a session unless one is already running (one
 * adopted at startup, see StartupReconcile). Only [SessionEnd] ends it — a kept workout is saved
 * to Health at its end time, a discarded one leaves nothing.
 */
internal fun keepAliveAction(active: Boolean, event: KeepAliveEvent): KeepAliveAction? = when (event) {
    KeepAliveEvent.Live -> if (active) null else KeepAliveAction.Begin
    KeepAliveEvent.Idle -> null
    is KeepAliveEvent.Ended -> if (!active) null else when (val end = event.end) {
        is SessionEnd.Saved -> KeepAliveAction.Save(end.endMs)
        SessionEnd.Discarded -> KeepAliveAction.Discard
    }
}

/** Runs [keepAliveAction] over the bus. Collect on the main thread: [health] is main-thread only. */
internal class WorkoutKeepAlive(
    private val bus: WorkoutSessionBus,
    private val health: HealthWorkoutSession,
    /** The open session's start time; the Health workout begins there, even for a resumed session. */
    private val openSessionStartMs: suspend () -> Long?,
) {
    suspend fun run() {
        merge(
            bus.notificationState
                .map { if (it != null) KeepAliveEvent.Live else KeepAliveEvent.Idle }
                .distinctUntilChanged(),
            bus.sessionEnded.map { KeepAliveEvent.Ended(it) },
        ).collect { event ->
            when (val action = keepAliveAction(health.isActive, event)) {
                KeepAliveAction.Begin -> health.begin(openSessionStartMs() ?: nowMs())
                is KeepAliveAction.Save -> health.save(action.endEpochMs)
                KeepAliveAction.Discard -> health.discard()
                null -> Unit
            }
        }
    }
}
