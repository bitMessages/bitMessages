package com.yet1other.bit.common.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class StateOwnerTest {

    private val counter = Reducer<Int, Int, String> { state, event -> Next(state + event, listOf("added $event")) }

    @Test
    fun eventsAreReducedInOrderAndEffectsInterpreted() = runTest {
        val effects = mutableListOf<String>()
        val owner = ActorStateOwner(backgroundScope, 0, counter, interpret = { effects += it })

        owner.offer(1)
        owner.offer(2)
        runCurrent()

        assertEquals(3, owner.state.value)
        assertEquals(listOf("added 1", "added 2"), effects)
    }

    @Test
    fun aFullInboxDropsAndReportsTheEvent() = runTest {
        val dropped = mutableListOf<Int>()
        val owner = ActorStateOwner(backgroundScope, 0, counter, capacity = 1, onDrop = { dropped += it }) {}

        assertTrue(owner.offer(1))
        assertFalse(owner.offer(2))

        assertEquals(listOf(2), dropped)
    }

    @Test
    fun timersFireOnVirtualTimeAndCanBeReplacedOrCancelled() = runTest {
        val fired = mutableListOf<String>()
        val clock = MonotonicClock { testScheduler.currentTime }
        val timers = Timers<String>(backgroundScope, clock) { fired += it }

        timers.start("a", atMs = 1_000)
        timers.start("b", atMs = 500)
        timers.start("a", atMs = 2_000) // replaces the first "a"
        timers.cancel("b")
        advanceTimeBy(1_500)
        assertEquals(emptyList(), fired)

        advanceTimeBy(600)
        assertEquals(listOf("a"), fired)
    }
}
