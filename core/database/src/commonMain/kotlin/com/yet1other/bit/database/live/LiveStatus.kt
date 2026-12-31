package com.yet1other.bit.database.live

/** The `status` values of `live_message` (Live.sq). */
object LiveStatus {
    const val SENT = "SENT"
    const val RECEIVED = "RECEIVED"

    /** Your own message that no phone took (ADR-046 §7). */
    const val NOT_SENT = "NOT_SENT"
}
