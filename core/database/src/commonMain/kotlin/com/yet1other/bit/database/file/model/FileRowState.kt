package com.yet1other.bit.database.file.model

/** The values of `file_message.state` (File.sq). */
object FileRowState {
    const val OFFERED = "OFFERED"
    const val WANTED = "WANTED"
    const val COMPLETE = "COMPLETE"
    const val CANCELLED = "CANCELLED"
    const val EXPIRED = "EXPIRED"
    const val BROKEN = "BROKEN"

    /** The user let the content go from this phone (ADR-063). It never comes back. */
    const val REMOVED = "REMOVED"
}
