package io.github.fowles.stochastic_strength

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.seed.ExerciseLibrary
import io.github.fowles.stochastic_strength.domain.DerivedStateBackfill
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import io.github.fowles.stochastic_strength.domain.derived.DerivedStateStore
import io.github.fowles.stochastic_strength.domain.strava.StravaApiClient
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilder
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.domain.location.LocationResolver
import io.github.fowles.stochastic_strength.domain.strava.StravaTokenStore
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import io.github.fowles.stochastic_strength.platform.Logger
import io.github.fowles.stochastic_strength.platform.LocationProvider
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The process-wide objects, one per process on every platform. The platform supplies the database
 * and the few things only it can do (token encryption, notifications, logging); everything else is
 * built here so Android and iOS wire the app identically. No DI framework, as before.
 */
class AppContainer(
    val database: AppDatabase,
    private val tokenVault: TokenVault,
    private val stravaCredentials: StravaCredentials,
    private val stravaNotifier: StravaNotifier,
    val logger: Logger,
    private val locationProvider: LocationProvider,
    private val debugSeeder: suspend (AppDatabase, WorkoutRepository) -> Unit = { _, _ -> },
) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val workoutSessionBus = WorkoutSessionBus()
    val derivedStateStore = DerivedStateStore()
    val locationResolver: LocationResolver by lazy { LocationResolver(database, locationProvider, logger) }

    val workoutRepository: WorkoutRepository by lazy {
        WorkoutRepository(database, derivedState = derivedStateStore)
    }
    val backupManager: BackupManager by lazy { BackupManager(database, workoutRepository) }
    val stravaExporter: StravaExporter by lazy {
        StravaExporter(
            db = database,
            tokenStore = StravaTokenStore(tokenVault),
            jsonBuilder = StravaJsonBuilder(),
            workoutRepository = workoutRepository,
            apiClient = StravaApiClient(StravaApiClient.defaultHttpClient(), logger),
            credentials = stravaCredentials,
            notifier = stravaNotifier,
        )
    }

    /** Inserts library exercises this install doesn't have yet (matched by name). */
    suspend fun seedExerciseLibrary() {
        val existingNames = database.exerciseDao().getNames().toHashSet()
        val missing = ExerciseLibrary.exercises.filter { it.name !in existingNames }
        if (missing.isNotEmpty()) database.exerciseDao().insertAll(missing)
    }

    fun launchDerivedStateBackfill(): Job = applicationScope.launch(Dispatchers.IO) {
        DerivedStateBackfill(database, workoutRepository).run()
    }

    /**
     * The open session startup chose to resume (a workout the last process was killed in). The
     * workout screen takes it exactly once; after that the app behaves as if it had never died.
     * Read and taken on the main thread only.
     */
    @Volatile private var resumableSessionId: Long? = null
    val hasResumableSession: Boolean get() = resumableSessionId != null
    fun takeResumableSessionId(): Long? = resumableSessionId.also { resumableSessionId = null }

    /**
     * Process start, before any UI exists: seed, then close orphaned sessions. Must finish before
     * the first screen: an open session belongs to a live controller, and none can exist yet, so
     * closing here can't race a session the user has just started. The one recent session with a
     * stored plan is left open to resume; the rest are closed.
     */
    suspend fun start() {
        seedExerciseLibrary()
        seedDebugData()
        resumableSessionId = workoutRepository.closeOrphanedSessions()
    }

    /** Debug builds fill an empty history with sample sessions; release builds pass a no-op. */
    suspend fun seedDebugData() = debugSeeder(database, workoutRepository)
}
