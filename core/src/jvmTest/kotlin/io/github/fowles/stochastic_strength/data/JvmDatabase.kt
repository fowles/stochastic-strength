package io.github.fowles.stochastic_strength.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.Dispatchers

/** The exported Room schemas (core/schemas), passed in by the Gradle test task. */
fun schemaDir(): Path = Paths.get(System.getProperty("room.schemaDir") ?: "schemas")

/** A fresh in-memory database on the bundled driver — the iOS configuration, run on the JVM. */
fun inMemoryAppDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
