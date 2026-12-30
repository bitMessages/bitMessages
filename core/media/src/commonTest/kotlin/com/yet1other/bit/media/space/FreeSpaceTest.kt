package com.yet1other.bit.media.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class FreeSpaceTest {
    @Test
    fun twoHundredMegabytesAreEnoughAndOneByteLessIsNot() = runTest {
        var free = 200L * 1024 * 1024
        val space = FreeSpace(StandardTestDispatcher(testScheduler)) { free }
        assertTrue(space.isEnough())
        assertFalse(space.isEnough(more = 1))
        free--
        assertFalse(space.isEnough())
    }

    @Test
    fun aSpaceNobodyCanTellStopsNothing() = runTest {
        assertTrue(FreeSpace(StandardTestDispatcher(testScheduler)) { error("no such folder") }.isEnough())
    }

    @Test
    fun theUserIsToldWhatIsLeftOrNothing() = runTest {
        assertEquals(5, FreeSpace(StandardTestDispatcher(testScheduler)) { 5 }.left())
        assertEquals(null, FreeSpace(StandardTestDispatcher(testScheduler)) { error("no such folder") }.left())
    }

    @Test
    fun itTellsWhenTheRoomIsGoneAndWhenItIsBack() = runTest {
        var free = Long.MAX_VALUE
        var asked = 0
        val seen = mutableListOf<Boolean>()
        val job = launch {
            FreeSpace(StandardTestDispatcher(testScheduler)) { free.also { asked++ } }.isLow.collect { seen += it }
        }
        for (now in listOf(Long.MAX_VALUE, 0L, 0L, Long.MAX_VALUE)) {
            free = now
            advanceTimeBy(FreeSpace.CHECK_MS)
            runCurrent()
        }
        job.cancel()
        assertEquals(listOf(false, true, false), seen)

        val before = asked
        advanceTimeBy(60_000)
        assertEquals(before, asked, "not asked while nobody looks")
    }
}
