package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.model.BaselineChangeReason
import io.github.fowles.stochastic_strength.data.model.BaselineOverride
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.ExerciseHurtState
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.data.model.LocationExcludedExercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SavedWorkout
import io.github.fowles.stochastic_strength.data.model.SavedWorkoutExercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.Sex
import io.github.fowles.stochastic_strength.data.model.StrengthLevel
import io.github.fowles.stochastic_strength.data.model.UserProfile
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.domain.backup.WorkoutBackup

/** Fixed inputs whose serialized output the pre-KMP build recorded as golden files. */
object GoldenFixtures {
    fun backup() = WorkoutBackup(
        formatVersion = WorkoutBackup.FORMAT_VERSION,
        dbVersion = 21,
        exportedAt = 1_758_000_000_123L,
        exercises = listOf(
            Exercise(id = 1, name = "Barbell Squat", primaryMuscle = MuscleGroup.QUADS,
                secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = Equipment.BARBELL, isDisliked = false, isUnilateral = false,
                isTimed = false, isAsymmetric = false),
            Exercise(id = 2, name = "Plank \"hold\" \\ é", primaryMuscle = MuscleGroup.CORE,
                equipment = Equipment.BODYWEIGHT, isDisliked = true, isUnilateral = true,
                isTimed = true, isAsymmetric = true),
        ),
        knownLocations = listOf(KnownLocation(id = 3, name = "Home gym", latitude = 40.712776, longitude = -74.005974)),
        locationExcludedExercises = listOf(LocationExcludedExercise(locationId = 3, exerciseId = 2)),
        workoutSessions = listOf(
            WorkoutSession(id = 10, locationId = 3, startTime = 1_757_000_000_000L, endTime = 1_757_003_600_000L, stravaActivityId = 987654321012L),
            WorkoutSession(id = 11, locationId = null, startTime = 1_757_100_000_000L, endTime = null, stravaActivityId = null),
        ),
        workoutSets = listOf(
            WorkoutSet(id = 100, sessionId = 10, exerciseId = 1, setNumber = 1, targetWeight = 102.5f,
                targetReps = 5, actualReps = 5, feedback = SetFeedback.RIR_2_4,
                completedAt = 1_757_000_600_000L, durationSeconds = null, circuitId = 1),
            WorkoutSet(id = 101, sessionId = 10, exerciseId = 2, setNumber = 1, targetWeight = 0f,
                targetReps = 60, actualReps = null, feedback = null,
                completedAt = null, durationSeconds = 45, circuitId = null),
            WorkoutSet(id = 102, sessionId = 10, exerciseId = 1, setNumber = 2, targetWeight = 0.1f,
                targetReps = 5, actualReps = null, feedback = SetFeedback.HURT,
                completedAt = 1_757_000_900_000L, durationSeconds = null, circuitId = 1),
        ),
        userProfile = listOf(
            UserProfile(id = 1, sex = Sex.FEMALE, strengthLevel = StrengthLevel.MEDIUM,
                weightUnit = WeightUnit.LBS, preferredExerciseCount = 4, preferredRepMin = 6, preferredRepMax = null),
            UserProfile(id = 2, sex = Sex.MALE, strengthLevel = StrengthLevel.MEDIUM,
                weightUnit = WeightUnit.KG, preferredExerciseCount = null, preferredRepMin = null, preferredRepMax = 12),
        ),
        baselineOverrides = listOf(
            BaselineOverride(id = 5, sessionId = null, muscleGroup = MuscleGroup.CHEST,
                baselineWeight = 61.25f, asOf = 1_756_000_000_000L, reason = BaselineChangeReason.INITIAL),
            BaselineOverride(id = 6, sessionId = 10, muscleGroup = MuscleGroup.QUADS,
                baselineWeight = 82.5f, asOf = 1_757_000_950_000L, reason = BaselineChangeReason.PROGRESSION),
        ),
        exerciseHurtState = listOf(ExerciseHurtState(exerciseId = 1, isHurt = true, asOf = 1_757_000_900_000L)),
        savedWorkouts = listOf(SavedWorkout(id = 7, name = "", createdAt = 1_755_000_000_000L)),
        savedWorkoutExercises = listOf(
            SavedWorkoutExercise(id = 8, workoutId = 7, exerciseId = 1, position = 0, reps = 5, sets = 5, circuitId = 2, weight = 100f),
            SavedWorkoutExercise(id = 9, workoutId = 7, exerciseId = 2, position = 1, reps = null, sets = 3, circuitId = null, weight = null),
        ),
    )

    fun stravaSession() = WorkoutSession(id = 10, locationId = 3, startTime = 1_757_000_000_456L, endTime = 1_757_003_600_999L)
    fun stravaSets() = backup().workoutSets.filter { it.sessionId == 10L }
    fun stravaNames() = mapOf(1L to "Barbell Squat", 2L to "Plank")
}
