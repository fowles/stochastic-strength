package io.github.fowles.stochastic_strength.ios

import androidx.compose.ui.window.ComposeUIViewController
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.ui.App
import kotlinx.coroutines.runBlocking
import platform.UIKit.UIViewController

/**
 * The iOS app's Kotlin side; Swift calls it as `IosApp.shared`. [start] is the iOS twin of
 * StochasticStrengthApp.onCreate: build the container and run its startup handoff synchronously,
 * before any UI exists (so closing orphaned sessions can't race a session the user just started).
 */
object IosApp {
    private var container: AppContainer? = null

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
        c.launchDerivedStateBackfill()
        container = c
    }

    fun mainViewController(): UIViewController {
        val c = checkNotNull(container) { "IosApp.start must run before the UI" }
        val platform = iosUiPlatform()
        return ComposeUIViewController { App(c, platform) }
    }
}
