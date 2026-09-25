package io.github.fowles.stochastic_strength.data

import androidx.room.withTransaction

actual suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T = withTransaction(block)
