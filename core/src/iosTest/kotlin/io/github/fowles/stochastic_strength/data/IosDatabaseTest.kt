package io.github.fowles.stochastic_strength.data

import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import io.github.fowles.stochastic_strength.platform.LocationProvider
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.coroutines.runBlocking
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class IosDatabaseTest {
    private val path = NSTemporaryDirectory() + "ios-db-test-${nowMs()}.db"

    @AfterTest
    fun deleteFiles() {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val fileManager = NSFileManager.defaultManager()
        listOf("", "-wal", "-shm").forEach { fileManager.removeItemAtPath(path + it, null) }
    }

    @Test
    fun startSeedsAFileDatabaseThatSurvivesReopening() = runBlocking {
        val db = buildAppDatabase(path)
        val container = AppContainer(
            database = db,
            tokenVault = object : TokenVault {
                override fun save(accessToken: String, refreshToken: String, expiresAt: Long) {}
                override fun load() = StoredTokens(null, null, 0L)
                override fun clear() {}
            },
            stravaCredentials = StravaCredentials("", ""),
            stravaNotifier = object : StravaNotifier {
                override fun uploadResult(success: Boolean, error: String?) {}
                override fun exportCancelled() {}
                override fun exportError(details: String?) {}
            },
            logger = { _, _ -> },
            locationProvider = object : LocationProvider {
                override suspend fun currentCoords() = null
                override suspend fun reverseGeocode(lat: Double, lng: Double) = null
            },
        )
        container.start()
        val seeded = db.exerciseDao().getNames().size
        assertTrue(seeded > 0, "library seeded")
        assertNull(container.takeResumableSessionId(), "a fresh install has nothing to resume")
        db.close()

        val reopened = buildAppDatabase(path)
        assertEquals(seeded, reopened.exerciseDao().getNames().size)
        reopened.close()
    }

    @Test
    fun defaultPathIsInApplicationSupport() {
        val p = defaultDatabasePath()
        assertTrue(p.endsWith("/Library/Application Support/${AppDatabase.NAME}"), p)
    }
}
