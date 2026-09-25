package io.github.fowles.stochastic_strength.ui

import kotlinx.serialization.Serializable

/**
 * The navigation graph's destinations. Nested in [Route] because the bare names (`Exercise`,
 * `Location`, `Workout`, `History`) collide with model classes and screens.
 */
object Route {
    @Serializable data object Home
    @Serializable data object About
    @Serializable data object History
    @Serializable data object Workouts
    @Serializable data class WorkoutEdit(val id: Long)
    @Serializable data object Locations
    @Serializable data class Location(val id: Long)
    @Serializable data object Exercises
    @Serializable data class Exercise(val id: Long)
    @Serializable data class DebugCoefficient(val exerciseId: Long)
    @Serializable data object Workout
    @Serializable data class Summary(val sessionId: Long)
}
