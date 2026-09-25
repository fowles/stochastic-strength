package io.github.fowles.stochastic_strength

import android.app.Application
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import io.github.fowles.stochastic_strength.domain.derived.DerivedStateStore
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.platform.AndroidLogger
import io.github.fowles.stochastic_strength.platform.AndroidStravaNotifier
import io.github.fowles.stochastic_strength.platform.TinkTokenVault
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class StochasticStrengthApp : Application() {
    val container: AppContainer by lazy {
        AppContainer(
            database = buildAppDatabase(this),
            tokenVault = TinkTokenVault(this),
            stravaCredentials = StravaCredentials(BuildConfig.STRAVA_CLIENT_ID, BuildConfig.STRAVA_CLIENT_SECRET),
            stravaNotifier = AndroidStravaNotifier(this),
            logger = AndroidLogger,
        )
    }
    val applicationScope: CoroutineScope get() = container.applicationScope
    val database: AppDatabase get() = container.database
    val workoutSessionBus: WorkoutSessionBus get() = container.workoutSessionBus
    val stravaExporter: StravaExporter get() = container.stravaExporter
    val derivedStateStore: DerivedStateStore get() = container.derivedStateStore
    val workoutRepository: WorkoutRepository get() = container.workoutRepository
    val backupManager: BackupManager get() = container.backupManager

    /**
     * The open session startup chose to resume (a workout the last process was killed in). The workout
     * screen takes it exactly once; after that the app behaves as if it had never died.
     */
    @Volatile private var resumableSessionId: Long? = null
    val hasResumableSession: Boolean get() = resumableSessionId != null
    fun takeResumableSessionId(): Long? = resumableSessionId.also { resumableSessionId = null }

    override fun onCreate() {
        super.onCreate()
        resumableSessionId = runBlocking(Dispatchers.IO) {
            container.seedExerciseLibrary()
            DebugSeeder.seedIfEmpty(database, workoutRepository)
            // Synchronous, and ahead of the backfill's replay: an open session belongs to a live
            // controller, and no UI (so no session) can exist yet at this point in onCreate. The one
            // recent session with a stored plan is left open to resume; the rest are closed.
            workoutRepository.closeOrphanedSessions()
        }
        container.launchDerivedStateBackfill()
    }
}
