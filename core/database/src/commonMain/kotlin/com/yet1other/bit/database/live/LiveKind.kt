package com.yet1other.bit.database.live

/** The `kind` and `body` values of Live area rows (Live.sq). */
object LiveKind {
    const val TEXT = "TEXT"
    const val SYSTEM = "SYSTEM"

    /** SYSTEM body: the sender joined the area. */
    const val JOINED = "JOINED"

    /** SYSTEM body: you left the area (no sender). */
    const val LEFT = "LEFT"
}
