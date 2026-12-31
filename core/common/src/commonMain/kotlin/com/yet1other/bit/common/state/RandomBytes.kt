package com.yet1other.bit.common.state

/** Random bytes as an input (architecture §8.4), so tests can fix them. */
fun interface RandomBytes {
    fun next(size: Int): ByteArray
}
