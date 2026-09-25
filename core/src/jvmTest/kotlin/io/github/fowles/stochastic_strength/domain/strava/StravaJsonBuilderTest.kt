package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.data.seed.ExerciseLibrary
import io.github.fowles.stochastic_strength.domain.GoldenFixtures
import io.github.fowles.stochastic_strength.domain.assertJsonEquivalent
import org.junit.Assert.fail
import org.junit.Test

class StravaJsonBuilderTest {
    @Test
    fun allLibraryExercisesHaveJsonMapping() {
        val missing = ExerciseLibrary.exercises
            .filter { StravaJsonBuilder.exerciseNameToJsonType(it.name) == "TOTAL_BODY_GENERIC" }
            .map { it.name }
        if (missing.isNotEmpty()) {
            fail("Exercises falling through to generic in StravaJsonBuilder:\n" + missing.joinToString("\n"))
        }
    }

    @Test
    fun matchesPreKmpGoldenOutput() {
        val previous = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
        try {
            val built = StravaJsonBuilder().build(
                GoldenFixtures.stravaSession(), GoldenFixtures.stravaSets(), GoldenFixtures.stravaNames(),
            )
            val golden = java.io.File("src/jvmTest/resources/golden/strava.json").readText()
            assertJsonEquivalent(golden, built)
        } finally {
            java.util.TimeZone.setDefault(previous)
        }
    }
}
