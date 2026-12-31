package com.yet1other.bit.messaging.file.model

/** What a neighbor may send, on one link. */
internal data class Window(
    /** Of frames that are dealt with, not granted again yet. */
    val owed: Int = 0,
    /** The last chunk, or the last time the peer was asked. */
    val lastMs: Long = 0,
    /** Asked again so often since the last chunk. */
    val silences: Int = 0,
)
