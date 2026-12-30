package com.yet1other.bit.database.driver

import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

/**
 * [delegate] with transactions that end also when the database refuses BEGIN, COMMIT or ROLLBACK (a full disk refuses
 * the COMMIT). SQLDelight's `AndroidSqliteDriver` (2.4.1) then keeps the dead transaction for its thread: every later
 * one on that thread counts as a part of it, so it gets no BEGIN, does not roll back and tells no query of its change,
 * until the app is started again. The begin and the end are the same calls as there; only the order is safe.
 */
internal class AndroidTransactions(
    private val delegate: SqlDriver,
    private val database: () -> SupportSQLiteDatabase,
) : SqlDriver by delegate {
    private val current = ThreadLocal<Transacter.Transaction>()

    override fun currentTransaction(): Transacter.Transaction? = current.get()

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val enclosing = current.get()
        if (enclosing == null) database().beginTransactionNonExclusive()
        return QueryResult.Value(Transaction(enclosing).also(current::set))
    }

    private inner class Transaction(override val enclosingTransaction: Transacter.Transaction?) :
        Transacter.Transaction() {
        override fun endTransaction(successful: Boolean): QueryResult<Unit> {
            try {
                if (enclosingTransaction == null) {
                    if (successful) database().setTransactionSuccessful()
                    database().endTransaction()
                }
            } catch (e: Exception) {
                // SQLite has rolled back by itself after some errors (a full disk) and refuses a second ROLLBACK, which
                // does no
                // harm; thrown here it would hide the first error.
                if (successful) throw e
            } finally {
                current.set(enclosingTransaction)
            }
            return QueryResult.Unit
        }
    }
}
