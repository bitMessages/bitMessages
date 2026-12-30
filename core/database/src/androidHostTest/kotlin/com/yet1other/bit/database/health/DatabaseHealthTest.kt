package com.yet1other.bit.database.health

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseGate
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.health.FileCondition.Damaged
import com.yet1other.bit.database.health.FileCondition.Unknown
import com.yet1other.bit.database.health.FileCondition.Whole
import java.sql.SQLException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseHealthTest {

    private val answers = ArrayDeque<FileCondition>()
    private var reads = 0
    private var running = 0

    /** Takes 7 s, as for a large file. The last answer stays. */
    private val check = DatabaseCheck {
        check(++running == 1) { "two at a time" }
        try {
            reads++
            delay(7_000)
            if (answers.size > 1) answers.removeFirst() else answers.first()
        } finally {
            running--
        }
    }

    private fun answer(vararg conditions: FileCondition) {
        answers.clear()
        answers += conditions
    }

    /** Asks again as [com.yet1other.bit.database.failure.readAgain] does, at last once a minute. */
    private fun TestScope.asksAgain(health: DatabaseHealth) = backgroundScope.launch {
        var pause = 1_000L
        while (true) {
            health.damageSeen()
            delay(pause)
            pause = minOf(2 * pause, 60_000)
        }
    }

    private fun TestScope.health(app: CoroutineScope = backgroundScope) = DatabaseHealth(app, check, testTimeSource)

    private fun TestScope.after(millis: Long) {
        testScheduler.advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun theFileIsReadOnlyAfterAnErrorAndDamageCountsWhenItIsFoundTwice() = runTest {
        answer(Damaged)
        val health = health()
        after(24 * 60 * 60_000L)
        assertEquals(0, reads, "no error, no check")

        repeat(100) { health.damageSeen() }
        after(18_000)
        assertFalse(health.isDamaged.value, "7 s, 5 s between, 7 s")
        after(1_000)
        assertTrue(health.isDamaged.value)
        assertEquals(2, reads)

        health.damageSeen()
        after(600_000)
        assertEquals(2, reads, "it is known")
    }

    @Test
    fun whatIsGoneAtTheSecondReadWasAFaultThatPassed() = runTest {
        answer(Damaged, Whole)
        val health = health()
        health.damageSeen()
        repeat(10) {
            after(1_000)
            health.damageSeen()
        }
        after(24 * 60 * 60_000L)
        assertFalse(health.isDamaged.value)
        assertEquals(2, reads, "the errors during the check ask for no other one")
    }

    /** Otherwise it would go round for ever, with a list that stays empty. */
    @Test
    fun threeChecksThatFindNothingEndIt() = runTest {
        answer(Whole)
        val health = health()
        asksAgain(health)
        after(24_000)
        assertFalse(health.isDamaged.value)
        after(120_000)
        assertTrue(health.isDamaged.value)
        assertEquals(3, reads)
    }

    /** Faults that passed, in a process that lives for weeks. */
    @Test
    fun healthyChecksFarApartAreNoDamage() = runTest {
        answer(Whole)
        val health = health()
        repeat(20) {
            // Two close together, and the next ones a little later than counts.
            health.damageSeen()
            after(60_000)
            health.damageSeen()
            after(10 * 60_000L + 1_000)
        }
        assertEquals(40, reads)
        assertFalse(health.isDamaged.value)

        // The count began again with the last two, so it takes three new ones.
        repeat(2) {
            health.damageSeen()
            after(4 * 60_000)
            assertFalse(health.isDamaged.value)
        }
        health.damageSeen()
        after(7_000)
        assertTrue(health.isDamaged.value)
    }

    @Test
    fun aFileThatCannotBeReadNowIsNeverCalledDamaged() = runTest {
        answer(Unknown)
        val health = health()
        asksAgain(health)
        after(60 * 60_000)
        assertFalse(health.isDamaged.value)
        assertTrue(reads in 30..70, "$reads in an hour")
        answer(Damaged)
        after(120_000)
        assertTrue(health.isDamaged.value, "it goes on looking")
    }

    @Test
    fun aCheckThatThrowsDoesNotEndTheLooking() = runTest {
        var isBroken = true
        val health =
            DatabaseHealth(
                backgroundScope,
                time = testTimeSource,
                check = { if (isBroken) error("no cipher") else Damaged },
            )
        health.damageSeen()
        after(60_000)
        assertFalse(health.isDamaged.value)
        isBroken = false
        health.damageSeen()
        after(60_000)
        assertTrue(health.isDamaged.value)
    }

    /** The wipe ends the scope: the check stops, and nobody hears of it. */
    @Test
    fun aWipeDuringTheCheckEndsIt() = runTest {
        answer(Damaged)
        val app = backgroundScope + Job()
        val health = health(app)
        health.damageSeen()
        after(3_000)
        assertEquals(1, running)
        app.cancel()
        after(0)
        assertEquals(0, running)
        after(60_000)
        assertFalse(health.isDamaged.value)
        assertEquals(1, reads)
    }

    /**
     * A blocking read is told to stop, and the caller goes on only when it has: nothing reads the file behind its back.
     */
    @Test
    fun aCancelledReadIsStopped() = runTest {
        val started = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        var hasEnded = false
        val io = kotlinx.coroutines.Dispatchers.IO
        val reading =
            launch(io) {
                stoppable(io, stop = stopped::countDown) {
                    started.countDown()
                    hasEnded = stopped.await(20, TimeUnit.SECONDS)
                }
            }
        withContext(io) { started.await() }
        reading.cancel()
        reading.join()
        assertTrue(hasEnded)
    }

    /**
     * The gate tells of damage, from every kind of statement, and of nothing else. The caller has the same error as
     * before.
     */
    @Test
    fun onlyDamageIsReported() = runTest {
        answer(Damaged)
        val codes =
            mapOf(
                "SQLITE_CORRUPT" to 1,
                "SQLITE_CORRUPT_INDEX" to 1,
                "SQLITE_NOTADB" to 1,
                "SQLITE_FULL" to 0,
                "SQLITE_BUSY" to 0,
                "SQLITE_LOCKED" to 0,
                "SQLITE_IOERR" to 0,
                "SQLITE_IOERR_READ" to 0,
                "SQLITE_NOMEM" to 0,
                "SQLITE_CONSTRAINT" to 0,
                "SQLITE_READONLY" to 0,
                "SQLITE_CANTOPEN" to 0,
                "SQLITE_ERROR" to 0,
            )
        for ((code, checks) in codes) for (call in
            listOf<(SqlDriver) -> Unit>(
                { it.execute(null, "x", 0) },
                { it.executeQuery(null, "x", { QueryResult.Unit }, 0) },
                { it.newTransaction() },
            )) {
            reads = 0
            val app = backgroundScope + Job()
            val driver =
                (DatabaseGate().wrap({ DriverResult.Ok(Refusing(code)) }, health(app)).create() as DriverResult.Ok)
                    .driver
            assertTrue(code in assertFailsWith<SQLException> { call(driver) }.message!!)
            after(1_000)
            assertEquals(checks, reads, code)
            app.cancel()
            after(0)
        }
    }

    @Test
    fun aDriverThatCannotBeMadeOverADamagedFileIsReportedAndASealedOneIsNot() = runTest {
        answer(Damaged)
        val gate = DatabaseGate()
        val factory = gate.wrap({ DriverResult.Failed(SQLException("[SQLITE_CORRUPT] malformed")) }, health())
        gate.seal()
        factory.create()
        after(1_000)
        assertEquals(0, reads)
        DatabaseGate().wrap({ DriverResult.Failed(SQLException("[SQLITE_CORRUPT] malformed")) }, health()).create()
        after(1_000)
        assertEquals(1, reads)
    }

    @Test
    fun theAnswersOfSqliteAreRead() {
        val answers =
            mapOf(
                "ok" to Whole,
                "*** in database main ***\nTree 5 page 9: btreeInitPage() returns error code 11" to Damaged,
                "*** in database main ***\nTree 5 page 9 cell 3: Rowid 7 out of order" to Damaged,
                "row 3 missing from index message_chat" to Damaged,
                "*** in database main ***\nTree 5 page 9: unable to get the page. error code=10" to Unknown,
                "*** in database main ***\nTree 5 page 9: unable to get the page. error code=266" to Unknown,
                "*** in database main ***\nTree 5 page 9: btreeInitPage() returns error code 7" to Unknown,
                "*** in database main ***\nTree 5 page 9: unable to get the page. error code=5" to Unknown,
                "*** in database main ***\nTree 5 page 9: unable to get the page. error code=14" to Unknown,
                "*** in database main ***\nTree 5 page 9: unable to get the page. error code=26" to Damaged,
                "*** in database main ***\nTree 5 page 9 cell 3: failed to get page 99" to Unknown,
                "*** in database main ***\nFreelist: failed to get page 12" to Unknown,
                null to Unknown,
            )
        for ((answer, condition) in answers) assertEquals(
            condition,
            conditionOf(answer) { fail("no need to ask") },
            "$answer",
        )
        val wrong = "HMAC verification failed for page 2"
        val notRead = "error reading 4096 bytes from file page 2 at offset 4096"
        val pages =
            mapOf(
                listOf(wrong) to Damaged,
                listOf(notRead) to Unknown,
                listOf(notRead, wrong) to Damaged,
                emptyList<String>() to Unknown,
                listOf(null) to Unknown,
            )
        for ((rows, condition) in pages) for (place in listOf("Freelist", "Tree 5 page 9 cell 3")) {
            assertEquals(
                condition,
                conditionOf("*** in database main ***\n$place: Failed to read ptrmap key=3") { rows },
                "$rows",
            )
        }
        for (code in listOf("SQLITE_CORRUPT", "SQLITE_CORRUPT_VTAB", "SQLITE_NOTADB")) assertEquals(
            Damaged,
            conditionOfError(code),
        )
        for (code in
            listOf(
                "SQLITE_IOERR",
                "SQLITE_BUSY",
                "SQLITE_CANTOPEN",
                "SQLITE_NOMEM",
                "SQLITE_READONLY",
                "unknown",
            )) assertEquals(Unknown, conditionOfError(code))
    }

    private class Refusing(private val code: String) :
        SqlDriver by JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, schema = AppDatabase.Schema.synchronous()) {
        private fun refuse(): Nothing = throw SQLException("[$code] no (x)")

        override fun execute(
            identifier: Int?,
            sql: String,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ) = refuse()

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (app.cash.sqldelight.db.SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> = refuse()

        override fun newTransaction() = refuse()
    }
}
