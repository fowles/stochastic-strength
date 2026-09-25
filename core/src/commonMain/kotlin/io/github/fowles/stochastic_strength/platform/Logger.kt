package io.github.fowles.stochastic_strength.platform

/**
 * Diagnostics sink — logcat on Android, os_log on iOS. Every user is a developer with adb, so this is
 * the telemetry channel; there is no remote one.
 */
fun interface Logger {
    fun info(tag: String, message: String)
}
