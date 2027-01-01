package com.yet1other.bit.audio.call

import kotlin.concurrent.Volatile

/**
 * Samples from one thread to another without a lock, because one of the two is the phone's sound thread, which must not
 * wait. One thread only writes and one only reads. [capacity] is a power of two.
 */
internal class SampleRing(private val capacity: Int) {
    private val samples = ShortArray(capacity)

    /** Counts of all samples ever, each changed by one side only; they may overflow. */
    @Volatile private var written = 0
    @Volatile private var read = 0

    /** Samples that wait. */
    val size: Int
        get() = written - read

    init {
        require(capacity > 0 && capacity and (capacity - 1) == 0)
    }

    /** What finds no room is dropped. */
    fun write(count: Int, sample: (Int) -> Short) {
        val from = written
        val taken = minOf(count, capacity - (from - read))
        for (i in 0 until taken) samples[(from + i) and (capacity - 1)] = sample(i)
        written = from + taken
    }

    /** At most [count]; answers how many there were. */
    fun read(count: Int, take: (Int, Short) -> Unit): Int {
        val from = read
        val given = minOf(count, written - from)
        for (i in 0 until given) take(i, samples[(from + i) and (capacity - 1)])
        read = from + given
        return given
    }
}
