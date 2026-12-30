package com.yet1other.bit.database.storage

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

class GiveBackTest {
    /**
     * The JDBC driver cannot run the pragma, so this one only counts; the real one is in NativeStorageTest and
     * EncryptionCheck.
     */
    private class Counting(private val driver: SqlDriver) : SqlDriver by driver {
        var free = 2_000L
        val began = CompletableDeferred<Unit>()

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> =
            when {
                "incremental_vacuum" in sql -> {
                    began.complete(Unit)
                    free = (free - STEP).coerceAtLeast(0)
                    driver.executeQuery(identifier, "SELECT 0 WHERE 0", mapper, parameters, binders)
                }
                "freelist_count" in sql -> driver.executeQuery(identifier, "SELECT $free", mapper, parameters, binders)
                else -> driver.executeQuery(identifier, sql, mapper, parameters, binders)
            }
    }

    /** One thread, as one connection writes: a write that waits must not wait for the end of it. */
    @Test
    fun aWriteThatWaitsGoesBetweenTwoSteps() = runTest {
        val driver =
            Counting(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { AppDatabase.Schema.synchronous().create(it) })
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage =
            DatabaseDaos.storage(
                AppDatabase(driver),
                driver,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        val job = launch { storage.giveBack() }
        var atTheWrite = -1L
        launch {
            driver.began.await()
            driver.execute(null, "INSERT INTO setting(key, value) VALUES ('small', 'x')", 0)
            atTheWrite = driver.free
        }
        job.join()

        assertEquals(2_000L - STEP, atTheWrite, "after one step, not after all")
        assertEquals(0, driver.free)
    }

    private companion object {
        const val STEP = 64
    }
}
