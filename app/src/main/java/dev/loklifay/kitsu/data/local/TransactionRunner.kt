package dev.loklifay.kitsu.data.local

import androidx.room.withTransaction

/** Room's transaction behind an interface, so orchestration over mocked DAOs stays testable. */
interface TransactionRunner {
    suspend fun <R> inTransaction(block: suspend () -> R): R
}

class RoomTransactionRunner(private val database: KitsuDatabase) : TransactionRunner {
    override suspend fun <R> inTransaction(block: suspend () -> R): R = database.withTransaction(block)
}
