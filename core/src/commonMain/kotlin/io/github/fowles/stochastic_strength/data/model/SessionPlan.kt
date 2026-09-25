package io.github.fowles.stochastic_strength.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Plan-level half of an *open* session's live plan, kept so a relaunch can resume the workout
 * (iOS may kill a backgrounded app mid-workout). Finishing, closing or discarding the session deletes
 * it. Transient: never exported in backups.
 */
@Entity(tableName = "session_plan")
data class SessionPlan(
    @PrimaryKey val sessionId: Long,
    val sessionReps: Int,
    /** Exercise ids rejected this session, comma-separated — the plan's `sessionRejectedIds`. */
    val rejectedIds: String,
)

/**
 * One row of an open session's live plan, in plan order. Warmups and durations are not stored:
 * resume recomputes them from the weight, as the planner does.
 */
@Entity(tableName = "session_plan_row", indices = [Index("sessionId")])
data class SessionPlanRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val position: Int,
    val exerciseId: Long,
    val sets: Int,
    val circuitId: Int?,
    val sessionReps: Int,
    val sessionWeight: Float,
    val repsPinned: Boolean,
    val weightPinned: Boolean,
    /** The user chose this row; it is flagged, never dropped (the controller's `explicitIds`). */
    val explicit: Boolean,
    /**
     * The exercise is finished without all its sets logged — End exercise, HURT, or swapped out after
     * logging. Logged sets alone can't say so, and position is derived from `done`.
     */
    val ended: Boolean,
)
