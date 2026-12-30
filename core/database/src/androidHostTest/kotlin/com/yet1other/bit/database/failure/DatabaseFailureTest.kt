package com.yet1other.bit.database.failure

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException

@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseFailureTest {
    private val full = Exception("[SQLITE_FULL] a message with 'private text'")

    @Test
    fun aFailureIsAResultAndACancellationGoesOn() = runTest {
        var failed = 0
        assertEquals("row", databaseCall("read", { failed++ }) { "row" }.getOrNull())
        assertEquals(null, databaseCall<String?>("read", { failed++ }) { null }.getOrThrow(), "no row is no failure")
        assertEquals(0, failed)
        assertTrue(databaseCall("write", { failed++ }) { throw full }.isFailure)
        assertEquals(1, failed)
        assertFailsWith<CancellationException> {
            databaseCall("sealed", { failed++ }) { throw CancellationException("sealed") }
        }
        assertEquals(1, failed)
    }

    @Test
    fun theLogHasTheCodeAndNothingOfTheMessage() {
        assertEquals("SQLITE_FULL", full.databaseCode())
        assertEquals("SQLITE_IOERR_WRITE", Exception("disk I/O error (code 778 SQLITE_IOERR_WRITE)").databaseCode())
        assertEquals("IllegalStateException", IllegalStateException("private text").databaseCode())
    }

    @Test
    fun aReadStartsAnewWithAGrowingPauseAndEndsWithACancellation() = runTest {
        var reads = 0
        val rows = flow {
            if (++reads <= 3) throw full
            emit("row")
        }
            .readAgain("read")
            .toList()
        assertEquals(listOf("row"), rows)
        assertEquals(1_000L + 2_000 + 4_000, currentTime)
        assertFailsWith<CancellationException> {
            flow<Int> { throw CancellationException("sealed") }.readAgain("read").first()
        }
        assertEquals(60_000L, databasePauseMs(500))
    }

    /** Else one short error a week ends in a wait of a minute each time. */
    @Test
    fun aValueReadStartsThePauseAnew() = runTest {
        var reads = 0
        val rows = flow {
            if (++reads == 4) emit("row")
            if (reads < 6) throw full
            emit("again")
        }
            .readAgain("read")
            .toList()
        assertEquals(listOf("row", "again"), rows)
        assertEquals(1_000L + 2_000 + 4_000 + 1_000 + 2_000, currentTime)
    }

    /**
     * A mistake of ours is no full disk: the person cannot make room for it, and tried again for ever nobody would see
     * it.
     */
    @Test
    fun onlyWhatTheDatabaseCouldNotDoIsARefusal() = runTest {
        val refused =
            listOf(
                full,
                SQLiteFullException("database or disk is full (code 13)"),
                SQLiteDiskIOException("disk I/O error"),
                SQLiteDatabaseLockedException(),
                SQLException("[SQLITE_BUSY] The database file is locked"),
                Exception("cannot rollback - no transaction is active"),
            )
        refused.forEach { assertTrue(it.isDatabaseRefusal(), "$it") }
        val others =
            listOf(
                SQLException("[SQLITE_CONSTRAINT_UNIQUE] A UNIQUE constraint failed"),
                SQLException("[SQLITE_ERROR] SQL error or missing database (no such table: chat)"),
                SQLiteConstraintException("UNIQUE constraint failed (code 1555 SQLITE_CONSTRAINT_PRIMARYKEY)"),
                IllegalStateException("private text"),
                CancellationException("[SQLITE_FULL]"),
                // A wrong key never becomes right.
                SQLiteNotADatabaseException("file is not a database (code 26)"),
                SQLException("[SQLITE_NOTADB] File opened that is not a database file"),
            )
        others.forEach { assertFalse(it.isDatabaseRefusal(), "$it") }
        assertFailsWith<IllegalStateException> { flow<Int> { throw IllegalStateException() }.readAgain("read").first() }
    }

    @Test
    fun aKeptValueWorthMoreStaysAndCanBeWrittenAtOnce() = runTest {
        var works = false
        val stored = mutableListOf<String>()
        val writes =
            UntilStored<String, Int>(backgroundScope, "write", newer = ::maxOf) { key, value ->
                if (!works) throw full
                stored += "$key $value"
            }
        writes.put("a", 5)
        writes.put("a", 3)
        writes.writeKept()
        works = true
        writes.writeKept()
        assertEquals(listOf("a 5"), stored)
        advanceTimeBy(60_000)
        assertEquals(listOf("a 5"), stored)
        writes.put("a", 3)
        assertEquals("a 3", stored.last(), "nothing is kept any more")
    }

    /** The database is sealed for a wipe while a write waits: the job ends, and so does everybody who writes later. */
    @Test
    fun aSealedDatabaseEndsTheWritesThatWait() = runTest {
        var error: Exception = full
        var asked = 0
        val job = Job()
        val writes =
            UntilStored<String, Int>(CoroutineScope(coroutineContext + job), "write") { _, _ ->
                if (++asked > 100) throw AssertionError("it never ends") // no Exception: that one would be tried again
                throw error
            }
        writes.put("a", 1)
        error = CancellationException("sealed")
        advanceTimeBy(10 * 60_000)
        assertEquals(2, asked, "the first write and one retry")
        assertEquals(0, job.children.count())
        assertTrue(job.isActive)
        assertFailsWith<CancellationException> { writes.put("b", 1) }
    }

    @Test
    fun theNewestOfAKeyIsStoredOnceTheDatabaseWorks() = runTest {
        var works = false
        val stored = mutableListOf<String>()
        val writes =
            UntilStored<String, Int>(backgroundScope, "write") { key, value ->
                if (!works || key == "never") throw full
                stored += "$key $value"
            }
        writes.put("never", 0)
        writes.put("a", 1)
        writes.put("b", 1)
        writes.put("a", 2)
        advanceTimeBy(10_000)
        assertEquals(emptyList(), stored)

        works = true
        writes.put("b", 2)
        assertEquals(listOf("b 2"), stored, "a new one does not wait for the pause")
        advanceTimeBy(60_000)
        assertEquals(listOf("b 2", "a 2"), stored, "each once, though one can never be stored")

        works = false
        writes.put("c", 1)
        works = true
        advanceTimeBy(61_000)
        assertEquals("c 1", stored.last())
    }
}
