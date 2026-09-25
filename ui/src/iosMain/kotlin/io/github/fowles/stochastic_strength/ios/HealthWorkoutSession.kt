package io.github.fowles.stochastic_strength.ios

/**
 * The HealthKit workout that keeps the app running while a workout is live, and lands a kept
 * workout in Apple Health. At most one at a time; every call, and every callback, on the main
 * thread. Implemented in Kotlin by [HealthKitWorkout].
 */
interface HealthWorkoutSession {
    /** True while a session runs — begun here, or adopted by [recover]. */
    val isActive: Boolean

    /** Asks to save workouts to Health; [done] runs whatever the answer (or at once, without HealthKit). */
    fun requestAuthorization(done: () -> Unit)

    /** Starts an indoor strength-training session whose workout begins at [startEpochMs]. No-op while one is active. */
    fun begin(startEpochMs: Long)

    /** Ends the active session and saves its workout to Health, ending at [endEpochMs]. */
    fun save(endEpochMs: Long)

    /** Ends the active session and saves nothing. */
    fun discard()

    /** Adopts a session a previous process left running; [done] says whether there was one. */
    fun recover(done: (Boolean) -> Unit)
}
