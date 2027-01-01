package com.yet1other.bit.messaging.call.sound

/** The last [SIZE] numbers of a talk: each is taken once, and older ones not at all. */
internal class ReplayWindow {
    private var newest = -1L

    /** Bit n: [newest] - n was taken. */
    private var taken = 0L

    fun isNew(number: Long): Boolean {
        val behind = newest - number
        return behind < 0 || (behind < SIZE && taken and (1L shl behind.toInt()) == 0L)
    }

    fun add(number: Long) {
        val ahead = number - newest
        if (ahead > 0) {
            taken = if (ahead >= SIZE) 1 else (taken shl ahead.toInt()) or 1
            newest = number
        } else if (-ahead < SIZE) {
            taken = taken or (1L shl (-ahead).toInt())
        }
    }

    companion object {
        const val SIZE = 64
    }
}
