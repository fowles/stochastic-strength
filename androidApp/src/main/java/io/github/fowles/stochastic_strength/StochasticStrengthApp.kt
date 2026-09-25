package io.github.fowles.stochastic_strength

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.Intent
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.location.AndroidLocationProvider
import io.github.fowles.stochastic_strength.notification.WorkoutNotificationService
import io.github.fowles.stochastic_strength.platform.AndroidLogger
import io.github.fowles.stochastic_strength.platform.AndroidStravaNotifier
import io.github.fowles.stochastic_strength.platform.TinkTokenVault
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
    // Still read by the notification service/receiver and the Strava callback activity: plain
    // Android components with no ViewModel and no CompositionLocal to reach the container through.
    val applicationScope: CoroutineScope get() = container.applicationScope
    val workoutSessionBus: WorkoutSessionBus get() = container.workoutSessionBus
    val stravaExporter: StravaExporter get() = container.stravaExporter

    override fun onCreate() {
        super.onCreate()
        runBlocking(Dispatchers.IO) { container.start() }
        container.launchDerivedStateBackfill()

        // The workout's live notification: the service starts when a session goes live and stops
        // itself when the state goes null. Collected app-wide so no screen owns it. A null → live
        // transition usually comes from a workout the user just started (or resumed) in the
        // foreground, but on the resume path WorkoutViewModel does DB reads before setState, so a
        // backgrounding (e.g. Home) in that window can land this call while the app is no longer
        // in the foreground. Catch the same exception WorkoutNotificationService.onStartCommand
        // already guards against instead of letting it crash this scope's uncaught exception.
        container.applicationScope.launch(Dispatchers.Main) {
            var live = false
            container.workoutSessionBus.notificationState.collect { s ->
                if (s != null && !live) {
                    try {
                        startForegroundService(Intent(this@StochasticStrengthApp, WorkoutNotificationService::class.java))
                    } catch (e: ForegroundServiceStartNotAllowedException) {
                        container.logger.info(
                            "StochasticStrengthApp",
                            "startForegroundService refused (app not in foreground); notification skipped: $e",
                        )
                    }
                }
                live = s != null
            }
        }
    }
}
