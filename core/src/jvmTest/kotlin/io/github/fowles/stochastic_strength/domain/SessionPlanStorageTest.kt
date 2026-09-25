package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise
import io.github.fowles.stochastic_strength.domain.model.SessionPlanSnapshot
import io.github.fowles.stochastic_strength.domain.model.WorkoutPlan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SessionPlanStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WorkoutRepository
    private lateinit var squat: Exercise
    private lateinit var plank: Exercise
    private var sessionId = 0L

    @Before
    fun setUp() = runBlocking {
        db = inMemoryAppDatabase()
        db.exerciseDao().insertAll(listOf(
            Exercise(name = "Barbell Squat", primaryMuscle = MuscleGroup.QUADS, equipment = Equipment.BARBELL),
            Exercise(name = "Plank", primaryMuscle = MuscleGroup.CORE, equipment = Equipment.BODYWEIGHT, isTimed = true),
        ))
        val byName = db.exerciseDao().getActive().associateBy { it.name }
        squat = byName.getValue("Barbell Squat"); plank = byName.getValue("Plank")
        repo = WorkoutRepository(db)
        sessionId = db.workoutSessionDao().insert(WorkoutSession(startTime = 1_000L))
    }

    @After
    fun tearDown() = db.close()

    private fun snapshot(done: Map<Long, Int> = emptyMap()) = SessionPlanSnapshot(
        sessionId = sessionId,
        plan = WorkoutPlan(
            exercises = listOf(
                PlannedExercise(squat, sessionWeight = 102.5f, sessionReps = 5, sets = 3, circuitId = 1, weightPinned = true),
                PlannedExercise(plank, sessionWeight = 0f, sessionReps = 60, sets = 2, circuitId = 1, repsPinned = true),
            ),
            locationId = null,
            sessionReps = 8,
            sessionRejectedIds = setOf(9L, 4L),
        ),
        done = done,
        explicitIds = setOf(plank.id),
    )

    @Test
    fun saveThenLoad_roundTripsThePlan() = runBlocking {
        repo.saveSessionPlan(snapshot(done = mapOf(squat.id to 3, plank.id to 1)))
        val saved = repo.loadSessionPlan(sessionId) ?: error("plan was not stored")
        assertEquals(8, saved.sessionReps)
        assertEquals(setOf(4L, 9L), saved.rejectedIds)
        assertEquals(listOf(squat.id, plank.id), saved.rows.map { it.exerciseId })
        val (s, p) = saved.rows
        assertEquals(102.5f, s.sessionWeight); assertEquals(true, s.weightPinned); assertEquals(1, s.circuitId)
        assertEquals(true, s.ended)            // done 3 of 3
        assertEquals(false, s.explicit)
        assertEquals(60, p.sessionReps); assertEquals(true, p.repsPinned)
        assertEquals(false, p.ended)           // done 1 of 2
        assertEquals(true, p.explicit)
        assertEquals(setOf(squat.id, plank.id), saved.exercisesById.keys)
    }

    @Test
    fun saveReplacesThePreviousRows() = runBlocking {
        repo.saveSessionPlan(snapshot())
        val one = snapshot().let { it.copy(plan = it.plan.copy(exercises = it.plan.exercises.take(1))) }
        repo.saveSessionPlan(one)
        assertEquals(1, repo.loadSessionPlan(sessionId)!!.rows.size)
    }

    @Test
    fun saveAfterClose_isIgnored_andCloseDropsThePlan() = runBlocking {
        repo.saveSessionPlan(snapshot())
        repo.closeSession(sessionId, endTime = 5_000L)
        assertNull(repo.loadSessionPlan(sessionId))
        repo.saveSessionPlan(snapshot())                       // a late write from the controller
        assertNull(repo.loadSessionPlan(sessionId))
        assertEquals(5_000L, db.workoutSessionDao().getById(sessionId)!!.endTime)
    }

    @Test
    fun loadSessionPlan_returnsNull_whenTheSessionIsClosed() = runBlocking {
        // A plan row left behind under a session that later closed without going through
        // closeSession (e.g. a race, or state predating this invariant) must not resurrect.
        db.sessionPlanDao().upsertPlan(SessionPlan(sessionId = sessionId, sessionReps = 8, rejectedIds = ""))
        db.sessionPlanDao().insertRows(listOf(
            SessionPlanRow(sessionId = sessionId, position = 0, exerciseId = squat.id, sets = 3, circuitId = null,
                sessionReps = 5, sessionWeight = 60f, repsPinned = false, weightPinned = false,
                explicit = false, ended = false),
        ))
        db.workoutSessionDao().updateEndTime(sessionId, 9_000L)

        assertNull(repo.loadSessionPlan(sessionId))
    }

    @Test
    fun deleteSession_dropsThePlan_andALateWriteCannotResurrectIt() = runBlocking {
        repo.saveSessionPlan(snapshot())
        repo.deleteSession(sessionId)
        repo.saveSessionPlan(snapshot())
        assertEquals(emptyList<Long>(), db.sessionPlanDao().sessionIdsWithPlan())
    }
}
