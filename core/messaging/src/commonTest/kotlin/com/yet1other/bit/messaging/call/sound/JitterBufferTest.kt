package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.messaging.call.sound.JitterBuffer.Taken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JitterBufferTest {
    private val buffer = JitterBuffer()

    private fun put(number: Long) = buffer.put(number, List(3) { byteArrayOf(number.toByte(), it.toByte()) })

    /** "3.1": the frame 1 of packet 3, "-": lost, "": nothing. */
    private fun next(): String =
        when (val taken = buffer.next()) {
            is Taken.Frame -> "${taken.bytes[0]}.${taken.bytes[1]}"
            Taken.Lost -> "-"
            Taken.Empty -> ""
        }

    private fun next(count: Int) = List(count) { next() }

    @Test
    fun itWaitsFor120MsThenPlaysInOrder() {
        put(0)
        assertEquals(List(5) { "" }, next(5))
        put(1)
        put(2)
        assertEquals(listOf("0.0", "0.1", "0.2", "1.0", "1.1", "1.2", "2.0"), next(7))
    }

    @Test
    fun packetsInAnotherOrderAreSorted() {
        put(1)
        assertTrue(put(0))
        assertFalse(put(1), "here already")
        assertEquals(listOf("0.0", "0.1", "0.2", "1.0"), next(4))
        assertFalse(put(0), "played already")
    }

    @Test
    fun aLostPacketIsFilledAndTheSoundGoesOn() {
        put(0)
        put(2)
        assertEquals(listOf("0.0", "0.1", "0.2", "-", "-", "-", "2.0"), next(7))
    }

    @Test
    fun aLatePacketThatIsNotPlayedYetStillCounts() {
        put(0)
        put(2)
        next(2)
        assertTrue(put(1))
        assertEquals(listOf("0.2", "1.0"), next(2))
    }

    @Test
    fun eachTimeItRunsEmptyItHoldsMoreBackUpToTheMost() {
        put(0)
        put(1)
        next(6)
        assertEquals("", next())
        assertEquals(180, buffer.targetMs)
        put(2)
        put(3)
        assertEquals("", next(), "120 ms are not enough any more")
        put(4)
        assertEquals("2.0", next())
        var number = 5L
        repeat(5) {
            while (next() != "") Unit
            repeat(4) { put(number++) }
        }
        assertEquals(240, buffer.targetMs)
    }

    @Test
    fun calmAirBringsItBackToTheLeast() {
        put(0)
        put(1)
        var number = 2L
        repeat(1_000) {
            assertTrue(next(3).none { it == "" })
            put(number++)
        }
        assertEquals(60, buffer.targetMs)
        // One packet was given up, nothing was lost but that.
        assertEquals("${(number - 1).toByte()}.0", next())
    }

    @Test
    fun whatComesAllAtOnceAfterAGapDoesNotStayBehind() {
        put(0)
        put(1)
        next(7)
        for (number in 2L..20) put(number)
        assertEquals("17.0", next(), "240 ms are left of 1 140")
    }
}
