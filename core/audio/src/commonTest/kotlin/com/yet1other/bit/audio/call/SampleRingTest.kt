package com.yet1other.bit.audio.call

import kotlin.test.Test
import kotlin.test.assertEquals

class SampleRingTest {
    private val ring = SampleRing(8)

    private fun write(vararg samples: Int) = ring.write(samples.size) { samples[it].toShort() }

    private fun read(count: Int): List<Int> = buildList { ring.read(count) { _, sample -> add(sample.toInt()) } }

    @Test
    fun givesWhatCameInItsOrderAlsoAroundItsEnd() {
        write(1, 2, 3, 4, 5, 6)
        assertEquals(listOf(1, 2, 3, 4, 5), read(5))

        write(7, 8, 9, 10, 11)

        assertEquals(6, ring.size)
        assertEquals(listOf(6, 7, 8, 9, 10, 11), read(100))
        assertEquals(emptyList(), read(1))
    }

    @Test
    fun whatFindsNoRoomIsDropped() {
        write(1, 2, 3, 4, 5, 6)
        write(7, 8, 9, 10)

        assertEquals((1..8).toList(), read(100))
    }
}
