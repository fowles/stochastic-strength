package io.github.fowles.stochastic_strength.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/**
 * The app's database on iOS: the bundled SQLite driver over a file in Application Support. As on
 * Android there is deliberately no destructive fallback — a failed migration must crash.
 */
fun buildAppDatabase(path: String = defaultDatabasePath()): AppDatabase =
    Room.databaseBuilder<AppDatabase>(name = path)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .build()

/** `Library/Application Support/stochastic_strength.db`, creating the directory on first use. */
@OptIn(ExperimentalForeignApi::class)
fun defaultDatabasePath(): String {
    val dir = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(dir?.path) { "No Application Support directory" } + "/" + AppDatabase.NAME
}
