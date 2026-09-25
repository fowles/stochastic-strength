package io.github.fowles.stochastic_strength.data

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

actual suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T =
    useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
