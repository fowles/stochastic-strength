package io.github.fowles.stochastic_strength

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import io.github.fowles.stochastic_strength.platform.AndroidUiPlatform
import io.github.fowles.stochastic_strength.ui.AppNavigation
import io.github.fowles.stochastic_strength.ui.LocalUiPlatform
import io.github.fowles.stochastic_strength.ui.theme.StochasticStrengthTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val platform = AndroidUiPlatform.create(this)
        (application as StochasticStrengthApp).haptics = platform.haptics
        setContent {
            CompositionLocalProvider(LocalUiPlatform provides platform) {
                StochasticStrengthTheme {
                    AppNavigation(startInWorkout = (application as StochasticStrengthApp).container.hasResumableSession)
                }
            }
        }
    }
}
