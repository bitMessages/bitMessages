package com.yet1other.bit.database.message.model

/** `media_message.state`. */
object MediaState {
    const val RECEIVING = "RECEIVING"
    const val COMPLETE = "COMPLETE"
    const val BROKEN = "BROKEN"

    /** The user let the content go from this phone (ADR-063). It was whole, and it never comes back. */
    const val REMOVED = "REMOVED"
}
