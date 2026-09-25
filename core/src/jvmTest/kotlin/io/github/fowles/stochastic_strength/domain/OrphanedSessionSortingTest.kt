package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class OrphanedSessionSortingTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WorkoutRepository
    private val hour = 60 * 60 * 1000L
    private val now = 1_800_000_000_000L

    @Before
    fun setUp() { db = inMemoryAppDatabase(); repo = WorkoutRepository(db) }

    @After
    fun tearDown() = db.close()

    private suspend fun openSession(startedHoursAgo: Long, withPlan: Boolean, setHoursAgo: Long? = null): Long {
        val id = db.workoutSessionDao().insert(WorkoutSession(startTime = now - startedHoursAgo * hour))
        if (withPlan) db.sessionPlanDao().upsertPlan(SessionPlan(id, sessionReps = 8, rejectedIds = ""))
        if (setHoursAgo != null) db.workoutSetDao().insert(WorkoutSet(
            sessionId = id, exerciseId = 1, setNumber = 1, targetWeight = 50f, targetReps = 5,
            completedAt = now - setHoursAgo * hour,
        ))
        return id
    }

    @Test
    fun recentSessionWithPlan_isResumedAndLeftOpen() = runBlocking {
        val id = openSession(startedHoursAgo = 2, withPlan = true, setHoursAgo = 1)
        assertEquals(id, repo.closeOrphanedSessions(now))
        assertNull(db.workoutSessionDao().getById(id)!!.endTime)
        assertEquals(listOf(id), db.sessionPlanDao().sessionIdsWithPlan())
    }

    @Test
    fun startedButNothingLogged_isStillResumable() = runBlocking {
        val id = openSession(startedHoursAgo = 1, withPlan = true)
        assertEquals(id, repo.closeOrphanedSessions(now))
    }

    @Test
    fun staleSession_isClosedAtItsLastSet_andLosesItsPlan() = runBlocking {
        val id = openSession(startedHoursAgo = 14, withPlan = true, setHoursAgo = 13)
        assertNull(repo.closeOrphanedSessions(now))
        assertEquals(now - 13 * hour, db.workoutSessionDao().getById(id)!!.endTime)
        assertEquals(emptyList<Long>(), db.sessionPlanDao().sessionIdsWithPlan())
    }

    @Test
    fun sessionWithoutPlan_isClosedAsBefore() = runBlocking {
        val logged = openSession(startedHoursAgo = 1, withPlan = false, setHoursAgo = 0)
        val empty = openSession(startedHoursAgo = 1, withPlan = false)
        assertNull(repo.closeOrphanedSessions(now))
        assertEquals(now, db.workoutSessionDao().getById(logged)!!.endTime)
        assertNull(db.workoutSessionDao().getById(empty))
    }

    @Test
    fun twoCandidates_theNewestResumes_theOtherCloses() = runBlocking {
        val older = openSession(startedHoursAgo = 5, withPlan = true, setHoursAgo = 4)
        val newer = openSession(startedHoursAgo = 2, withPlan = true, setHoursAgo = 1)
        assertEquals(newer, repo.closeOrphanedSessions(now))
        assertEquals(now - 4 * hour, db.workoutSessionDao().getById(older)!!.endTime)
    }
}
