package io.github.fowles.stochastic_strength

import android.app.Application
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.data.seed.ExerciseLibrary
import io.github.fowles.stochastic_strength.domain.DerivedStateBackfill
import io.github.fowles.stochastic_strength.domain.derived.DerivedStateStore
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import io.github.fowles.stochastic_strength.domain.strava.StravaApiClient
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilder
import io.github.fowles.stochastic_strength.domain.strava.StravaTokenStore
import io.github.fowles.stochastic_strength.platform.AndroidLogger
import io.github.fowles.stochastic_strength.platform.AndroidStravaNotifier
import io.github.fowles.stochastic_strength.platform.TinkTokenVault
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class StochasticStrengthApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase by lazy { buildAppDatabase(this) }
    val workoutSessionBus = WorkoutSessionBus()
    val stravaExporter: StravaExporter by lazy {
        StravaExporter(
            db = database,
            tokenStore = StravaTokenStore(TinkTokenVault(this)),
            jsonBuilder = StravaJsonBuilder(),
            workoutRepository = workoutRepository,
            apiClient = StravaApiClient(StravaApiClient.defaultHttpClient(), AndroidLogger),
            credentials = StravaCredentials(BuildConfig.STRAVA_CLIENT_ID, BuildConfig.STRAVA_CLIENT_SECRET),
            notifier = AndroidStravaNotifier(this),
        )
    }
    val derivedStateStore = DerivedStateStore()
    val workoutRepository: WorkoutRepository by lazy {
        WorkoutRepository(
            database,
            derivedState = derivedStateStore,
        )
    }
    val backupManager: BackupManager by lazy {
        BackupManager(database, workoutRepository)
    }

    override fun onCreate() {
        super.onCreate()
        runBlocking(Dispatchers.IO) {
            val existingNames = database.exerciseDao().getNames().toHashSet()
            val missing = ExerciseLibrary.exercises.filter { it.name !in existingNames }
            if (missing.isNotEmpty()) {
                database.exerciseDao().insertAll(missing)
            }
            DebugSeeder.seedIfEmpty(database, workoutRepository)
            // Synchronous, and ahead of the backfill's replay: an open session belongs to a live
            // controller, and no UI (so no session) can exist yet at this point in onCreate.
            workoutRepository.closeOrphanedSessions()
        }
        applicationScope.launch(Dispatchers.IO) {
            DerivedStateBackfill(database, workoutRepository).run()
        }
    }
}
