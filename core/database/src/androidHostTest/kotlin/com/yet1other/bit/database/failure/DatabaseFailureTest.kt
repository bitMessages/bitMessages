package com.yet1other.bit.database.failure

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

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
        assertFailsWith<CancellationException> { databaseCall("sealed", { failed++ }) { throw CancellationException("sealed") } }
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
        }.readAgain("read").toList()
        assertEquals(listOf("row"), rows)
        assertEquals(1_000L + 2_000 + 4_000, currentTime)
        assertFailsWith<CancellationException> { flow<Int> { throw CancellationException("sealed") }.readAgain("read").first() }
        assertEquals(60_000L, databasePauseMs(500))
    }

    @Test
    fun theNewestOfAKeyIsStoredOnceTheDatabaseWorks() = runTest {
        var works = false
        val stored = mutableListOf<String>()
        val writes = UntilStored<String, Int>(backgroundScope, "write") { key, value ->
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
