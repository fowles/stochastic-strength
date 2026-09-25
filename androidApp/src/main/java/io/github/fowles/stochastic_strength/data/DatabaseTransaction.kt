package io.github.fowles.stochastic_strength.data

import androidx.room.withTransaction

/**
 * Runs [block] in one write transaction. The shared name for what Android spells `withTransaction`
 * (Android-only in Room): on iOS/JVM it becomes `useWriterConnection { immediateTransaction { } }`
 * (Task 11), while Android keeps `withTransaction` so its transaction semantics don't move at all.
 */
suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T = withTransaction(block)
