package com.yet1other.bit.messaging.file.model

/** What went wrong with the chunks of files since the start; for diagnostics. */
data class TransferCounters(
    /** Bulk frames that are no FILE_CHUNK, or hold a chunk of another size than the offer says. */
    val malformed: Long = 0,
    /** Chunks of a file nobody here waits for: also the last ones on their way when it was stopped. */
    val unwanted: Long = 0,
    /** Chunks that name a file on its way here and are not sealed with its key. */
    val notOpened: Long = 0,
    /** Chunks that were here already. */
    val repeated: Long = 0,
    /** Chunks after one that is missing. */
    val gaps: Long = 0,
    /** The peer was asked again because nothing came. */
    val silences: Long = 0,
    /** The disk refused a chunk, or there was no room left. */
    val notKept: Long = 0,
    /** Chunks that came while too many waited for the disk already. */
    val overrun: Long = 0,
) {
    val dropped: Long
        get() = malformed + unwanted + notOpened + repeated + gaps + overrun
}
