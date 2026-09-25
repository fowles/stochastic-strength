package io.github.fowles.stochastic_strength.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import io.github.fowles.stochastic_strength.ui.LocalUiPlatform

// Dynamic color is available on Android 12+; minSdk 33 guarantees it. Platforms without a
// dynamic-color source (or iOS) fall back to the fixed Material baseline palette.
@Composable
fun StochasticStrengthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = LocalUiPlatform.current.dynamicColorScheme(darkTheme) ?: fixedColorScheme(darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
