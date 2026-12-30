package com.yet1other.bit.di

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The in-memory JDBC database is one connection for all threads, and a second transaction on it fails. On the phones it
 * waits for the first; so it does here. A transaction starts and ends on one thread.
 */
internal class OneAtATimeDriver(private val driver: SqlDriver) : SqlDriver by driver {
    private val lock = ReentrantLock()

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        lock.lock()
        val isInner = driver.currentTransaction() != null
        val transaction =
            try {
                driver.newTransaction()
            } catch (e: Throwable) {
                lock.unlock()
                throw e
            }
        if (isInner) {
            // The outer one holds the lock to its end.
            lock.unlock()
        } else {
            transaction.value.afterCommit { lock.unlock() }
            transaction.value.afterRollback { lock.unlock() }
        }
        return transaction
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = lock.withLock { driver.executeQuery(identifier, sql, mapper, parameters, binders) }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = lock.withLock { driver.execute(identifier, sql, parameters, binders) }
}
