package io.github.fowles.stochastic_strength.domain.strava

/** How export outcomes reach the user: toasts and a notification on Android. */
interface StravaNotifier {
    fun uploadResult(success: Boolean, error: String?)
    fun exportCancelled()
    fun exportError(details: String?)
}
