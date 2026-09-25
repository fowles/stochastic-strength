package io.github.fowles.stochastic_strength.data

import android.content.Context
import androidx.room.Room

/**
 * The app's database. No driver: Room's SupportSQLite path over the framework SQLite, exactly as every
 * install has always opened this file. There is deliberately no destructive fallback — a failed
 * migration must crash, never reset real users' history.
 */
fun buildAppDatabase(context: Context): AppDatabase =
    Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, AppDatabase.NAME)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .build()
