package io.github.fowles.stochastic_strength.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * The fallback palette for platforms without a system dynamic-color source (pre-Android-12,
 * iOS). The Material 3 baseline scheme — no seed color needed, `lightColorScheme()` /
 * `darkColorScheme()` with no arguments already are the baseline. iOS sub-project 3 can restyle.
 */
fun fixedColorScheme(dark: Boolean): ColorScheme = if (dark) darkColorScheme() else lightColorScheme()
