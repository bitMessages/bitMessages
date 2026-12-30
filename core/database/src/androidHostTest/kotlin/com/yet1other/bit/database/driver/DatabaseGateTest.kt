package com.yet1other.bit.database.driver

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import java.io.File
import java.nio.file.Files
import java.sql.SQLException
import java.util.Properties
import java.util.concurrent.CountDownLatch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

/** Review of PR 13, finding 1: after the seal the old graph's driver cannot reach a database made at the same path. */
class DatabaseGateTest {

    private val dir: File = Files.createTempDirectory("wipe-gate").toFile()
    private val file = File(dir, DATABASE_NAME)
    private val url = "jdbc:sqlite:${file.path}"
    private val schema = AppDatabase.Schema.synchronous()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun a_sealed_driver_writes_nothing_into_the_database_made_after_the_wipe() {
        val gate = DatabaseGate()
        val old =
            (gate.wrap { DriverResult.Ok(JdbcSqliteDriver(url, Properties(), schema)) }.create() as DriverResult.Ok)
                .driver
        old.execute(null, "CREATE TABLE note(text TEXT)", 0)

        gate.seal()
        deleteDatabaseFiles(file)
        val fresh = JdbcSqliteDriver(url, Properties(), schema)
        fresh.execute(null, "CREATE TABLE note(text TEXT)", 0)

        assertFailsWith<CancellationException> { old.execute(null, "INSERT INTO note VALUES ('old')", 0) }
        assertFailsWith<CancellationException> { old.newTransaction() }
        val rows =
            fresh
                .executeQuery(
                    null,
                    "SELECT count(*) FROM note",
                    { c ->
                        c.next()
                        app.cash.sqldelight.db.QueryResult.Value(c.getLong(0))
                    },
                    0,
                )
                .value
        assertEquals(0L, rows)
        fresh.close()
    }

    @Test
    fun no_new_driver_is_made_after_the_seal() {
        val gate = DatabaseGate()
        var made = 0
        val factory = gate.wrap {
            made++
            DriverResult.Ok(JdbcSqliteDriver(url, Properties(), schema))
        }
        gate.seal()

        assertIs<DriverResult.Failed>(factory.create())
        assertEquals(0, made)
        assertFalse(file.exists())
    }

    @Test
    fun await_idle_waits_for_a_statement_that_passed_the_gate_before_the_seal() = runTest {
        val gate = DatabaseGate()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val blocking =
            object : app.cash.sqldelight.db.SqlDriver by JdbcSqliteDriver(url, Properties(), schema) {
                override fun execute(
                    identifier: Int?,
                    sql: String,
                    parameters: Int,
                    binders: (app.cash.sqldelight.db.SqlPreparedStatement.() -> Unit)?,
                ): app.cash.sqldelight.db.QueryResult<Long> {
                    entered.countDown()
                    finish.await()
                    return app.cash.sqldelight.db.QueryResult.Value(0)
                }
            }
        val driver = (gate.wrap { DriverResult.Ok(blocking) }.create() as DriverResult.Ok).driver
        val running = Thread { driver.execute(null, "SELECT 1", 0) }.apply { start() }
        entered.await()

        gate.seal()
        val idle = async {
            gate.awaitIdle()
            true
        }
        testScheduler.advanceTimeBy(100)
        testScheduler.runCurrent()
        assertFalse(idle.isCompleted)

        finish.countDown()
        running.join()
        testScheduler.advanceTimeBy(100)
        testScheduler.runCurrent()
        assertTrue(idle.await())
    }

    private fun gated(gate: DatabaseGate, driver: SqlDriver) =
        (gate.wrap { DriverResult.Ok(driver) }.create() as DriverResult.Ok).driver

    private fun count(driver: SqlDriver) =
        driver
            .executeQuery(
                null,
                "SELECT count(*) FROM setting",
                { c ->
                    c.next()
                    QueryResult.Value(c.getLong(0)!!)
                },
                0,
            )
            .value

    /** Its COMMIT goes past the gate, inside the driver. */
    @Test
    fun await_idle_waits_for_the_end_of_a_transaction_that_began_before_the_seal() = runTest {
        for (commits in listOf(true, false)) for (isNested in listOf(false, true)) {
            deleteDatabaseFiles(file)
            val gate = DatabaseGate()
            val real = JdbcSqliteDriver(url, Properties(), schema)
            val database = AppDatabase(gated(gate, real))
            // As many ends as beginnings, also for one that failed and for one inside another.
            runCatching { database.transaction { error("undone") } }
            database.transaction { database.transaction { database.settingQueries.put("before", "1") } }

            val written = CountDownLatch(1)
            val finish = CountDownLatch(1)
            val running = Thread {
                runBlocking {
                    runCatching {
                        database.transaction {
                            if (isNested) database.transaction { database.settingQueries.put("late", "1") }
                            else database.settingQueries.put("late", "1")
                            written.countDown()
                            finish.await()
                            if (!commits) database.settingQueries.put("later", "1")
                        }
                    }
                }
            }
                .apply { start() }
            written.await()

            gate.seal()
            val idle = async { gate.awaitIdle() }
            testScheduler.advanceTimeBy(900)
            testScheduler.runCurrent()
            assertFalse(idle.isCompleted)
            finish.countDown()
            running.join()
            testScheduler.advanceTimeBy(10)
            testScheduler.runCurrent()
            assertTrue(idle.isCompleted, "commits $commits, nested $isNested")
            assertEquals(if (commits) 2 else 1, count(real), "a statement after the seal undoes the whole transaction")
            real.close()
        }
    }

    /** SQLDelight tells nobody then, and the wipe must not wait for ever. */
    @Test
    fun a_commit_that_failed_holds_the_wipe_up_for_a_second_only() = runTest {
        val real = JdbcSqliteDriver(url, Properties(), schema)
        val full =
            object : SqlDriver by real {
                override fun newTransaction(): QueryResult<Transacter.Transaction> =
                    QueryResult.Value(
                        object : Transacter.Transaction() {
                            override val enclosingTransaction: Transacter.Transaction? = null

                            override fun endTransaction(successful: Boolean): QueryResult<Unit> =
                                throw SQLException("[SQLITE_FULL] no room")
                        },
                    )
            }
        val gate = DatabaseGate()
        val database = AppDatabase(gated(gate, full))
        assertFailsWith<SQLException> { database.transaction {} }
        gate.seal()
        val start = testScheduler.currentTime
        gate.awaitIdle()
        assertEquals(1_000, testScheduler.currentTime - start)
        real.close()
    }
}
