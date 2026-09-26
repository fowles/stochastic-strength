package io.github.fowles.stochastic_strength.ios

import androidx.compose.ui.window.ComposeUIViewController
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.ui.App
import kotlin.concurrent.Volatile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIViewController
import platform.UserNotifications.UNUserNotificationCenter

/**
 * The iOS app's Kotlin side; Swift calls it as `IosApp.shared`. [start] is the iOS twin of
 * StochasticStrengthApp.onCreate: build the container and run its startup handoff synchronously,
 * before any UI exists (so closing orphaned sessions can't race a session the user just started).
 */
object IosApp {
    @Volatile
    private var container: AppContainer? = null
    private var health: HealthWorkoutSession? = null

    // UNUserNotificationCenter holds its delegate weakly; this reference keeps it alive.
    private val foregroundPolicy = ForegroundNotificationPolicy()

    // NSNotificationCenter keeps block observers until removed; the app lives as long as this does.
    private var becameActiveObserver: Any? = null

    /**
     * Nothing inside the `runBlocking` below may switch to `Dispatchers.Main`: the calling thread
     * *is* the main thread at launch, so hopping onto it from inside a blocking coroutine
     * deadlocks (and trips the launch watchdog on device). The startup reconcile reads the
     * resumable session id synchronously right after `c.start()` returns and does its main-thread
     * platform work outside this blocking section, on `applicationScope` with `Dispatchers.Main`.
     */
    fun start(bridge: SwiftBridge) {
        check(container == null) { "IosApp.start ran twice" }
        val logger = BridgeLogger(bridge)
        val c = AppContainer(
            database = buildAppDatabase(),
            tokenVault = KeychainTokenVault(),
            stravaCredentials = StravaCredentials(IosBuildConfig.STRAVA_CLIENT_ID, IosBuildConfig.STRAVA_CLIENT_SECRET),
            stravaNotifier = LoggingStravaNotifier(logger),
            logger = logger,
            locationProvider = IosLocationProvider(),
        )
        runBlocking { c.start() }
        // Read synchronously, right after start() and before the UI can take it: no dispatch.
        val resumable = c.hasResumableSession
        c.launchDerivedStateBackfill()
        container = c
        // Before launch finishes, so a notification tap that launched the app still reaches it.
        UNUserNotificationCenter.currentNotificationCenter().delegate = foregroundPolicy
        val restAlarm = UserNotificationsRestAlarm(logger)
        // Opening the app answers any rest-over waiting in Notification Center (including one a
        // dead process left behind).
        becameActiveObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue,
        ) { _ -> restAlarm.clearDelivered() }
        val h = HealthKitWorkout(logger).also { health = it }
        val bus = c.workoutSessionBus
        // Platform surfaces follow the bus on the main thread — outside runBlocking (see kdoc).
        // Leftovers are reconciled first, so no collector acts on a dead process's state.
        c.applicationScope.launch(Dispatchers.Main) {
            reconcileLeftovers(resumable, h, bridge.liveActivities, restAlarm, logger)
            launch { WorkoutKeepAlive(bus, h) { c.openSessionStartMs() }.run() }
            launch { RestAlarmCollector(bus, restAlarm).run() }
            launch { LiveActivityCollector(bus, bridge.liveActivities).run() }
        }
    }

    /**
     * A Live Activity button, from Swift's `WorkoutButtonIntent` (which runs in this process). With
     * no workout screen composed there is no collector on commandFlow and the command is dropped —
     * the accepted dead-process limit (spec §3).
     */
    fun send(action: String) {
        val c = container ?: return
        commandForButton(action)?.let { c.workoutSessionBus.commandFlow.tryEmit(it) }
    }

    fun mainViewController(): UIViewController {
        val c = checkNotNull(container) { "IosApp.start must run before the UI" }
        val platform = iosUiPlatform(checkNotNull(health))
        return ComposeUIViewController { App(c, platform) }
    }

    private suspend fun AppContainer.openSessionStartMs(): Long? =
        database.workoutSessionDao().getOpenSessions().maxOfOrNull { it.startTime }
}
