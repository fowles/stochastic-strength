package io.github.fowles.stochastic_strength

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.fowles.stochastic_strength.platform.AndroidUiPlatform
import io.github.fowles.stochastic_strength.ui.App

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val platform = AndroidUiPlatform.create(this)
        val app = application as StochasticStrengthApp
        setContent {
            App(app.container, platform)
        }
    }
}
