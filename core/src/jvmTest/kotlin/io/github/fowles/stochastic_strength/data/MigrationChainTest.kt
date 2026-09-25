package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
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
        helper.runMigrationsAndValidate(CURRENT_VERSION, AppDatabase.ALL_MIGRATIONS.toList()).close()
    }

    private companion object {
        /** Keep equal to `@Database(version = …)`; bumped with every schema change. */
        const val CURRENT_VERSION = 21
    }
}
