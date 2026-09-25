package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration20To21Test {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-20-21").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun migrate20To21_addsStructureColumns_andKeepsExistingRowsAsThreeStraightSets() {
        helper.createDatabase(20).use { v20 ->
            v20.execSQL("INSERT INTO saved_workout (name, createdAt) VALUES ('Push', 5)")
            v20.execSQL("INSERT INTO saved_workout_exercise (workoutId, exerciseId, position, reps) VALUES (1, 7, 0, NULL)")
            v20.execSQL(
                "INSERT INTO workout_sets (sessionId, exerciseId, setNumber, targetWeight, targetReps) " +
                    "VALUES (1, 7, 1, 40.0, 5)"
            )
        }
        helper.runMigrationsAndValidate(21, listOf(AppDatabase.MIGRATION_20_21)).use { v21 ->
            v21.prepare("SELECT sets, circuitId, weight FROM saved_workout_exercise").use { st ->
                assertTrue(st.step())
                assertEquals(3L, st.getLong(0))
                assertTrue(st.isNull(1))
                assertTrue(st.isNull(2))
            }
            v21.prepare("SELECT circuitId FROM workout_sets").use { st ->
                assertTrue(st.step()); assertTrue(st.isNull(0))
            }
        }
    }
}
