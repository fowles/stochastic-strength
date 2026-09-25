package io.github.fowles.stochastic_strength.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** What the shared UI needs from the platform it runs on. Built once by the host activity/view controller. */
class UiPlatform(
    /** WorkoutViewModel keeps this across configuration changes, so it must not hold the Activity/view controller. */
    val haptics: Haptics,
    val permissions: PermissionRequester,
    /** Mid-workout Back leaves the workout running and backgrounds the app (Android: moveTaskToBack). */
    val sendToBackground: () -> Unit,
    /** The system's wallpaper-derived scheme where the platform has one (Android 12+); null → the fixed palette. */
    val dynamicColorScheme: @Composable (dark: Boolean) -> ColorScheme? = { null },
    /** The About screen's version line. Only the host's build knows it (Android: BuildConfig). */
    val versionName: String,
    val buildNumber: String,
)

fun interface Haptics {
    /** The rest-is-over buzz. */
    fun restOver()
}

interface PermissionRequester {
    /**
     * A launcher for [permission]. Calling it asks if needed, then runs [then] once the host is
     * resumed, whatever the answer: every caller carries on without the permission.
     */
    @Composable fun rememberRequest(permission: AppPermission, then: () -> Unit): () -> Unit
}

/**
 * [WorkoutInBackground] is whatever the platform needs to keep a workout going in the background:
 * POST_NOTIFICATIONS on Android; notifications plus Health (saving workouts) on iOS.
 */
enum class AppPermission { Location, WorkoutInBackground }

val LocalUiPlatform = staticCompositionLocalOf<UiPlatform> { error("No UiPlatform provided") }
