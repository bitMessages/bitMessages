package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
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
        val old = (gate.wrap { DriverResult.Ok(JdbcSqliteDriver(url, Properties(), schema)) }.create(null) as DriverResult.Ok).driver
        old.execute(null, "CREATE TABLE note(text TEXT)", 0)

        gate.seal()
        deleteDatabaseFiles(file)
        val fresh = JdbcSqliteDriver(url, Properties(), schema)
        fresh.execute(null, "CREATE TABLE note(text TEXT)", 0)

        assertFailsWith<CancellationException> { old.execute(null, "INSERT INTO note VALUES ('old')", 0) }
        assertFailsWith<CancellationException> { old.newTransaction() }
        val rows = fresh.executeQuery(null, "SELECT count(*) FROM note", { c -> c.next(); app.cash.sqldelight.db.QueryResult.Value(c.getLong(0)) }, 0).value
        assertEquals(0L, rows)
        fresh.close()
    }

    @Test
    fun no_new_driver_is_made_after_the_seal() {
        val gate = DatabaseGate()
        var made = 0
        val factory = gate.wrap { made++; DriverResult.Ok(JdbcSqliteDriver(url, Properties(), schema)) }
        gate.seal()

        assertIs<DriverResult.Failed>(factory.create(null))
        assertEquals(0, made)
        assertFalse(file.exists())
    }

    @Test
    fun await_idle_waits_for_a_statement_that_passed_the_gate_before_the_seal() = runTest {
        val gate = DatabaseGate()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val blocking = object : app.cash.sqldelight.db.SqlDriver by JdbcSqliteDriver(url, Properties(), schema) {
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
        val driver = (gate.wrap { DriverResult.Ok(blocking) }.create(null) as DriverResult.Ok).driver
        val running = Thread { driver.execute(null, "SELECT 1", 0) }.apply { start() }
        entered.await()

        gate.seal()
        val idle = async { gate.awaitIdle(); true }
        testScheduler.advanceTimeBy(100)
        testScheduler.runCurrent()
        assertFalse(idle.isCompleted)

        finish.countDown()
        running.join()
        testScheduler.advanceTimeBy(100)
        testScheduler.runCurrent()
        assertTrue(idle.await())
    }
}
