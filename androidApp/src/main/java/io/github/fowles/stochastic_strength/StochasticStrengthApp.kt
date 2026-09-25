package io.github.fowles.stochastic_strength

import android.app.Application
import android.content.Intent
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import io.github.fowles.stochastic_strength.domain.derived.DerivedStateStore
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.location.AndroidLocationProvider
import io.github.fowles.stochastic_strength.notification.WorkoutNotificationService
import io.github.fowles.stochastic_strength.platform.AndroidLogger
import io.github.fowles.stochastic_strength.platform.AndroidStravaNotifier
import io.github.fowles.stochastic_strength.platform.TinkTokenVault
import io.github.fowles.stochastic_strength.ui.Haptics
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class StochasticStrengthApp : Application() {
    val container: AppContainer by lazy {
        AppContainer(
            database = buildAppDatabase(this),
            tokenVault = TinkTokenVault(this),
            stravaCredentials = StravaCredentials(BuildConfig.STRAVA_CLIENT_ID, BuildConfig.STRAVA_CLIENT_SECRET),
            stravaNotifier = AndroidStravaNotifier(this),
            logger = AndroidLogger,
            locationProvider = AndroidLocationProvider(this),
            debugSeeder = DebugSeeder::seedIfEmpty,
        )
    }
    val applicationScope: CoroutineScope get() = container.applicationScope
    val database: AppDatabase get() = container.database
    val workoutSessionBus: WorkoutSessionBus get() = container.workoutSessionBus
    val stravaExporter: StravaExporter get() = container.stravaExporter
    val derivedStateStore: DerivedStateStore get() = container.derivedStateStore
    val workoutRepository: WorkoutRepository get() = container.workoutRepository
    val backupManager: BackupManager get() = container.backupManager

    // Temporary: until Task 11 gives ViewModels constructor parameters, WorkoutViewModel reaches
    // haptics through this field (set by MainActivity.onCreate from AndroidUiPlatform).
    lateinit var haptics: Haptics

    override fun onCreate() {
        super.onCreate()
        runBlocking(Dispatchers.IO) { container.start() }
        container.launchDerivedStateBackfill()

        // The workout's live notification: the service starts when a session goes live and stops
        // itself when the state goes null. Collected app-wide so no screen owns it. A null → live
        // transition only ever comes from a workout the user just started (or resumed) in the
        // foreground, so the foreground-service start is always allowed.
        container.applicationScope.launch(Dispatchers.Main) {
            var live = false
            container.workoutSessionBus.notificationState.collect { s ->
                if (s != null && !live) {
                    startForegroundService(Intent(this@StochasticStrengthApp, WorkoutNotificationService::class.java))
                }
                live = s != null
            }
        }
    }
}
