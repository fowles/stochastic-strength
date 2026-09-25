package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration19To20Test {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-19-20").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun migrate19To20_createsSavedWorkoutTables_andKeepsExistingRows() {
        helper.createDatabase(19).use { v19 ->
            v19.execSQL(
                "INSERT INTO exercises (name, primaryMuscle, secondaryMuscles, equipment, isDisliked, " +
                    "isUnilateral, isAsymmetric, isTimed) VALUES ('Squat', 'QUADS', '', 'BARBELL', 0, 0, 0, 0)"
            )
        }
        helper.runMigrationsAndValidate(20, listOf(AppDatabase.MIGRATION_19_20)).use { v20 ->
            v20.prepare("SELECT COUNT(*) FROM exercises").use { st ->
                assertTrue(st.step()); assertEquals(1L, st.getLong(0))
            }
            v20.execSQL("INSERT INTO saved_workout (name, createdAt) VALUES ('Push', 5)")
            v20.execSQL(
                "INSERT INTO saved_workout_exercise (workoutId, exerciseId, position, reps) VALUES (1, 1, 0, NULL)"
            )
            v20.prepare("SELECT reps FROM saved_workout_exercise").use { st ->
                assertTrue(st.step()); assertTrue(st.isNull(0))
            }
        }
    }
}
