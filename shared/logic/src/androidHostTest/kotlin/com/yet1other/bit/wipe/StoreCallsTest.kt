package com.yet1other.bit.wipe

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Over calls that really block their thread, which no cancellation ends. */
class StoreCallsTest {
    private val calls = StoreCalls()
    private val log = CopyOnWriteArrayList<String>()
    private val stuck = CountDownLatch(1)

    @Test
    fun a_call_that_blocks_its_thread_is_left_behind_and_the_next_one_waits_for_it() = runBlocking {
        assertNull(
            calls.inTurn(SHORT) {
                stuck.await()
                log += "first"
            },
        )
        assertNull(calls.inTurn(SHORT) { log += "nobody waits for it any more" })
        val third = async { calls.inTurn(LONG) { log += "third" } }
        delay(SHORT)
        assertEquals(emptyList(), log.toList())

        stuck.countDown()
        third.await()
        assertEquals(listOf("first", "third"), log.toList())
    }

    @Test
    fun a_read_waits_for_nothing_and_holds_nothing_up() = runBlocking {
        assertNull(calls.reading(SHORT) { stuck.await() })
        assertEquals(1, calls.inTurn(LONG) { 1 })

        assertNull(calls.inTurn(SHORT) { stuck.await() })
        assertEquals(2, calls.reading(LONG) { 2 })
        stuck.countDown()
    }

    @Test
    fun an_erase_goes_at_once_and_again_after_a_call_that_hangs() = runBlocking {
        assertNull(
            calls.inTurn(SHORT) {
                stuck.await()
                log += "a key is stored"
            },
        )

        assertFalse(calls.erase(SHORT) { log += "erase" }, "not while the other may still store one")
        assertEquals(listOf("erase"), log.toList())

        stuck.countDown()
        assertTrue(calls.erase(LONG) { log += "erase" })
        assertEquals("erase", log.last())
        val done = log.size
        assertTrue(calls.erase(LONG) { log += "erase" })
        assertEquals(done + 1, log.size, "nothing hangs, so once")
        delay(SHORT)
        assertEquals(done + 1, log.size, "and nothing lands later")
    }

    @Test
    fun an_erase_that_hangs_is_over_before_the_next_start_makes_a_key() = runBlocking {
        assertFalse(
            calls.erase(SHORT) {
                stuck.await()
                log += "erase"
            },
        )
        val start = async { calls.inTurn(LONG) { log += "a new key" } }
        delay(SHORT)
        stuck.countDown()
        start.await()
        assertEquals(listOf("erase", "a new key"), log.toList())
    }

    @Test
    fun a_refusal_is_told_and_holds_nothing_up() = runBlocking {
        assertFailsWith<IllegalStateException> { calls.erase(LONG) { error("refused") } }
        assertFailsWith<IllegalStateException> { calls.inTurn<Unit>(LONG) { error("refused") } }
        assertTrue(calls.erase(LONG) {})
    }

    private companion object {
        const val SHORT = 150L
        const val LONG = 5_000L
    }
}
