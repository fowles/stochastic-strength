package io.github.fowles.stochastic_strength.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.ui.theme.StochasticStrengthTheme

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }

/** The whole app below the platform host: one call from MainActivity (and, later, the iOS view controller). */
@Composable
fun App(container: AppContainer, platform: UiPlatform) {
    CompositionLocalProvider(LocalAppContainer provides container, LocalUiPlatform provides platform) {
        StochasticStrengthTheme {
            AppNavigation(startInWorkout = container.hasResumableSession)
        }
    }
}
