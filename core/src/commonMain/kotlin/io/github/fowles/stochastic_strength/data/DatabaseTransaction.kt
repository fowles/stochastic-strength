package io.github.fowles.stochastic_strength.data

/**
 * Runs [block] in one write transaction. Android keeps Room's own `withTransaction` so its semantics
 * don't move; the driver platforms (iOS, the JVM tests) use an immediate writer transaction.
 */
expect suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T
