package io.github.fowles.stochastic_strength.domain.model

import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet

/** An open session's committed plan, as the controller hands it to storage. */
data class SessionPlanSnapshot(
    val sessionId: Long,
    val plan: WorkoutPlan,
    val done: Map<Long, Int>,
    val explicitIds: Set<Long>,
)

/** What resume reads back: the stored plan, the exercises it names, and the sets already logged. */
data class SavedSessionPlan(
    val session: WorkoutSession,
    val sessionReps: Int,
    val rejectedIds: Set<Long>,
    val rows: List<SessionPlanRow>,
    val exercisesById: Map<Long, Exercise>,
    val loggedSets: List<WorkoutSet>,
)
