package io.github.fowles.stochastic_strength

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import io.github.fowles.stochastic_strength.platform.LocationProvider
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppContainerStartTest {
    private val db: AppDatabase = inMemoryAppDatabase()
    private val calls = mutableListOf<String>()

    private val container = AppContainer(
        database = db,
        tokenVault = object : TokenVault {
            override fun save(accessToken: String, refreshToken: String, expiresAt: Long) = Unit
            override fun load() = StoredTokens(null, null, 0L)
            override fun clear() = Unit
        },
        stravaCredentials = StravaCredentials("", ""),
        stravaNotifier = object : StravaNotifier {
            override fun uploadResult(success: Boolean, error: String?) = Unit
            override fun exportCancelled() = Unit
            override fun exportError(details: String?) = Unit
        },
        logger = { _, _ -> },
        locationProvider = object : LocationProvider {
            override suspend fun currentCoords() = null
            override suspend fun reverseGeocode(lat: Double, lng: Double) = null
        },
        debugSeeder = { database, _ ->
            // The library must already be seeded when the debug seeder runs: it logs sets against it.
            calls += "debugSeed(exercises=${database.exerciseDao().getNames().isNotEmpty()})"
        },
    )

    @After fun tearDown() = db.close()

    @Test
    fun start_seedsLibraryThenDebugData() = runBlocking {
        container.start()
        assertEquals(listOf("debugSeed(exercises=true)"), calls)
    }

    @Test
    fun start_withNoOpenSession_hasNothingToResume() = runBlocking {
        container.start()
        assertFalse(container.hasResumableSession)
        assertNull(container.takeResumableSessionId())
    }

    @Test
    fun start_handsOutTheResumableSessionExactlyOnce() = runBlocking {
        val id = db.workoutSessionDao().insert(WorkoutSession(startTime = nowMs() - 60_000))
        db.sessionPlanDao().upsertPlan(SessionPlan(id, sessionReps = 8, rejectedIds = ""))
        container.start()
        assertTrue(container.hasResumableSession)
        assertEquals(id, container.takeResumableSessionId())
        assertFalse(container.hasResumableSession)
        assertNull(container.takeResumableSessionId())
    }
}
