package com.courier.helper.data

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

actual suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R = useWriterConnection { it.immediateTransaction { block() } }
