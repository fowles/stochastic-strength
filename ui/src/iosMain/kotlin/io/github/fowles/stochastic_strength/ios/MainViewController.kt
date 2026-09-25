package io.github.fowles.stochastic_strength.ios

import androidx.compose.material3.Text
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** The iOS app's Kotlin side. Swift calls it as `IosApp.shared`. */
object IosApp {
    fun mainViewController(): UIViewController =
        ComposeUIViewController { Text("Stochastic Strength ${IosBuildConfig.VERSION_NAME}") }
}
