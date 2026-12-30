package com.yet1other.bit.database.driver

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import com.yet1other.bit.database.health.DatabaseHealth
import com.yet1other.bit.database.health.isDamage
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lets the emergency wipe cut one app graph off its database (review of PR 13, finding 1). A driver can open a new
 * connection on first use of a pool (SQLDelight's native driver, Android's WAL readers) at the database's path, so
 * after the files are deleted it could create a new `app.db` with the old graph's data in it.
 *
 * [wrap] puts every driver the graph creates behind this gate. After [seal] no statement or transaction starts: it
 * fails with a [CancellationException], so the old coroutines end quietly instead of crashing the app, and no
 * connection is borrowed or opened. [awaitIdle] returns once the statements that had passed the gate before the seal
 * have finished, and the transactions that had begun, so the files can be deleted with nothing left that could reopen
 * them, and nothing is written or checkpointed after it. The driver is not closed: a transaction that was open at the
 * seal still holds its connection, and closing it under that transaction would crash. Its connections point at the
 * deleted files and go with the process.
 */
@OptIn(ExperimentalAtomicApi::class)
class DatabaseGate {

    private val sealed = AtomicBoolean(false)
    private val inFlight = AtomicInt(0)

    /**
     * Begun and not at their end. SQLDelight ends one inside the driver, so the gate cannot refuse a COMMIT and hears
     * of it only afterwards.
     */
    private val transactions = AtomicInt(0)

    val isSealed: Boolean
        get() = sealed.load()

    fun wrap(factory: DatabaseDriverFactory): DatabaseDriverFactory = wrap(factory, health = null)

    /**
     * [factory]'s drivers behind this gate. A driver asked for after the seal is refused. [health] hears of every
     * statement that met a damaged page, whoever asked: this is the one place that sees them all. The caller gets the
     * error all the same.
     */
    fun wrap(factory: DatabaseDriverFactory, health: DatabaseHealth?): DatabaseDriverFactory = DatabaseDriverFactory {
        if (isSealed) return@DatabaseDriverFactory DriverResult.Failed(sealedError())
        when (val result = factory.create()) {
            is DriverResult.Ok -> DriverResult.Ok(GatedDriver(result.driver, health))
            is DriverResult.Failed -> result.also { if (it.cause.isDamage()) health?.damageSeen() }
            DriverResult.ProtectedDataUnavailable -> result
        }
    }

    /** No statement starts from now on. Safe to repeat. */
    fun seal() {
        sealed.store(true)
    }

    /**
     * After [seal]: waits until no statement that passed the gate before it is still running, and then for the end of
     * the transactions, at most [END_MILLIS]: one whose COMMIT failed never tells, and a wipe must go on.
     */
    suspend fun awaitIdle() {
        check(isSealed) { "awaitIdle before seal" }
        while (inFlight.load() > 0) delay(IDLE_POLL_MILLIS)
        withTimeoutOrNull(END_MILLIS) { while (transactions.load() > 0) delay(IDLE_POLL_MILLIS) }
    }

    private inline fun <T> pass(health: DatabaseHealth?, block: () -> T): T {
        // Count first, then check: a statement either sees the seal or is counted when awaitIdle looks.
        inFlight.addAndFetch(1)
        try {
            if (isSealed) throw sealedError()
            return block()
        } catch (e: Exception) {
            if (e.isDamage()) health?.damageSeen()
            throw e
        } finally {
            inFlight.addAndFetch(-1)
        }
    }

    private inner class GatedDriver(private val delegate: SqlDriver, private val health: DatabaseHealth?) : SqlDriver {

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> = pass(health) { delegate.executeQuery(identifier, sql, mapper, parameters, binders) }

        override fun execute(
            identifier: Int?,
            sql: String,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<Long> = pass(health) { delegate.execute(identifier, sql, parameters, binders) }

        override fun newTransaction(): QueryResult<Transacter.Transaction> =
            pass(health) {
                delegate.newTransaction().also { begun ->
                    transactions.addAndFetch(1)
                    begun.value.afterCommit { transactions.addAndFetch(-1) }
                    begun.value.afterRollback { transactions.addAndFetch(-1) }
                }
            }

        override fun currentTransaction(): Transacter.Transaction? = delegate.currentTransaction()

        override fun addListener(vararg queryKeys: String, listener: Query.Listener) =
            delegate.addListener(*queryKeys, listener = listener)

        override fun removeListener(vararg queryKeys: String, listener: Query.Listener) =
            delegate.removeListener(*queryKeys, listener = listener)

        override fun notifyListeners(vararg queryKeys: String) = delegate.notifyListeners(*queryKeys)

        override fun close() = delegate.close()
    }

    private companion object {
        const val IDLE_POLL_MILLIS = 5L

        /** A COMMIT, with a checkpoint of 1000 pages, takes much less. */
        const val END_MILLIS = 1_000L

        fun sealedError() = CancellationException("database sealed by the emergency wipe")
    }
}
