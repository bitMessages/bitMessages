package com.yet1other.bit.common.state

/** Wall time: only for timestamps shown to people and carried on the wire. */
fun interface WallClock {
    fun nowEpochMs(): Long
}
