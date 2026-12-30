package com.yet1other.bit.database.driver

import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.failure.databaseCode
import com.yet1other.bit.database.foreignKeysOn
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/**
 * The Android database is a stand-in over the test's SQLite: it records the calls, sends the same BEGIN, COMMIT and
 * ROLLBACK, and can refuse one. A refused one leaves nothing behind on its thread.
 */
class AndroidTransactionsTest {
    private val calls = mutableListOf<String>()
    private var refuse: String? = null
    private var successful = false
    private val jdbc =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val android =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, method, _ ->
            calls += method.name
            val refused = method.name == refuse
            when (method.name) {
                "beginTransactionNonExclusive" -> if (!refused) jdbc.execute(null, "BEGIN IMMEDIATE", 0)
                "setTransactionSuccessful" -> successful = true
                "endTransaction" ->
                    jdbc.execute(null, if (successful && !refused) "COMMIT" else "ROLLBACK", 0).also {
                        successful = false
                    }
            }
            if (refused) throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")
            null
        } as SupportSQLiteDatabase
    private val driver: SqlDriver = AndroidTransactions(jdbc) { android }
    private val database = AppDatabase(driver)

    private val whole = listOf("beginTransactionNonExclusive", "setTransactionSuccessful", "endTransaction")

    @Test
    fun aTransactionInOneIsAPartOfIt() = runTest {
        database.transaction { database.transaction { database.settingQueries.put("a", "1") } }
        assertEquals(whole, calls)
        assertNull(driver.currentTransaction())
        assertFailsWith<IllegalArgumentException> { database.transaction { throw IllegalArgumentException() } }
        assertEquals(whole + listOf("beginTransactionNonExclusive", "endTransaction"), calls, "rolled back")
    }

    private val throwing: suspend () -> Unit = { throw IllegalArgumentException() }

    @Test
    fun aRefusedCommitRollbackOrBeginEndsTheTransaction() = runTest {
        for ((call, body) in
            listOf<Pair<String, suspend () -> Unit>>(
                "endTransaction" to { database.settingQueries.put("a", "1") },
                "endTransaction" to throwing,
                "beginTransactionNonExclusive" to {},
            )) {
            refuse = call
            // The first error is the one to tell: a refused ROLLBACK has nothing left to undo.
            val e = assertFailsWith<Exception> { database.transaction { body() } }
            assertEquals(
                if (body === throwing) IllegalArgumentException::class else IllegalStateException::class,
                e::class,
            )
            assertNull(driver.currentTransaction(), call)

            refuse = null
            calls.clear()
            var told = 0
            val listener = app.cash.sqldelight.Query.Listener { told++ }
            driver.addListener("setting", listener = listener)
            database.transaction { database.settingQueries.put("a", "2") }
            assertEquals(whole, calls, "the next one is a transaction of its own")
            assertEquals(1, told, "and tells its change")
            driver.removeListener("setting", listener = listener)
        }
    }

    /**
     * SQLite's own SQLITE_FULL, not a made one: the write fails as a whole, and the same driver works on once there is
     * room.
     */
    @Test
    fun aFullDatabaseLosesTheWriteOnly() = runTest {
        suspend fun value(key: String) = database.settingQueries.valueOf(key).awaitAsOneOrNull()
        fun pages(max: Int) =
            driver.executeQuery(null, "PRAGMA max_page_count = $max", { QueryResult.Value(it.next().value) }, 0)
        database.transaction { database.settingQueries.put("small", "1") }
        pages(1) // SQLite takes the size it has now

        val big = "x".repeat(200_000)
        val e =
            assertFailsWith<Exception> {
                database.transaction {
                    database.settingQueries.put("small", "2")
                    database.settingQueries.put("big", big)
                }
            }
        assertEquals("SQLITE_FULL", e.databaseCode())
        assertEquals("1", value("small"))

        pages(1_000_000)
        database.transaction { database.settingQueries.put("big", big) }
        assertEquals(big, value("big"))
    }
}
