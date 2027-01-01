package com.yet1other.bit.domain.call

/** The battery of this phone, asked before it hosts a call for others. */
fun interface Battery {
    /** Too low for an hour of connecting others, and not charging. Main thread. */
    fun isLow(): Boolean
}
