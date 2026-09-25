package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration21To22Test {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-21-22").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun migrate21To22_addsEmptyPlanTables_andKeepsAnOpenSession() {
        helper.createDatabase(21).use { v21 ->
            v21.execSQL("INSERT INTO workout_sessions (id, startTime, endTime) VALUES (1, 1000, NULL)")
            v21.execSQL(
                "INSERT INTO workout_sets (sessionId, exerciseId, setNumber, targetWeight, targetReps) " +
                    "VALUES (1, 7, 1, 40.0, 5)"
            )
        }
        helper.runMigrationsAndValidate(22, listOf(AppDatabase.MIGRATION_21_22)).use { v22 ->
            v22.prepare("SELECT COUNT(*) FROM session_plan").use { assertTrue(it.step()); assertEquals(0L, it.getLong(0)) }
            v22.prepare("SELECT COUNT(*) FROM session_plan_row").use { assertTrue(it.step()); assertEquals(0L, it.getLong(0)) }
            v22.prepare("SELECT endTime IS NULL FROM workout_sessions WHERE id = 1").use {
                assertTrue(it.step()); assertEquals(1L, it.getLong(0))
            }
            v22.prepare("SELECT COUNT(*) FROM workout_sets").use { assertTrue(it.step()); assertEquals(1L, it.getLong(0)) }
        }
    }
}
