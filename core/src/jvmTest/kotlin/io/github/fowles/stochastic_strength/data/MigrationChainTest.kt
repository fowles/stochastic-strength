package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.room.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MigrationChainTest {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-chain").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    /** v9 is the oldest exported schema; validation compares the result against the newest one. */
    @Test
    fun oldestSchemaMigratesToCurrent_onTheBundledDriver() {
        helper.createDatabase(9).close()
        helper.runMigrationsAndValidate(currentVersion(), AppDatabase.ALL_MIGRATIONS.toList()).close()
    }

    /** The version the app actually opens at must match the newest exported schema. */
    @Test
    fun currentVersion_matchesWhatTheAppOpensAt() = runBlocking {
        val opened = inMemoryAppDatabase().useReaderConnection { connection ->
            connection.usePrepared("PRAGMA user_version") { statement ->
                statement.step()
                statement.getLong(0)
            }
        }
        assertEquals(currentVersion().toLong(), opened)
    }

    /** Highest `N.json` in the exported schema directory — kept in step with `@Database(version = …)`. */
    private fun currentVersion(): Int =
        schemaDir().resolve("io.github.fowles.stochastic_strength.data.AppDatabase")
            .toFile()
            .listFiles { file -> file.extension == "json" }!!
            .maxOf { it.nameWithoutExtension.toInt() }
}
