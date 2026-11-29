package dev.loklifay.kitsu.data.local

/** Runs the block as is, for orchestration tests over mocked DAOs. */
object ImmediateTransactions : TransactionRunner {
    override suspend fun <R> inTransaction(block: suspend () -> R): R = block()
}
