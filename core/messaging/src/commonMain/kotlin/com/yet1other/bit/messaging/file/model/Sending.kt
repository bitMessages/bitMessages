package com.yet1other.bit.messaging.file.model

/** A file on its way to a peer. */
internal data class Sending(
    val job: FileJob,
    /** The chunk that goes next. */
    val next: Long = job.nextChunk,
    /** The chunks before it went to the radio. */
    val gone: Long = job.nextChunk,
    /** What the row says of [gone]. */
    val stored: Long = job.nextChunk,
    /** Grows with each accept: what a former one still had queued does not count for this one. */
    val run: Int = 0,
    /** The peer asked since the link came up. Before that nothing goes. */
    val asked: Boolean = true,
    val moves: Boolean = false,
    val lastMs: Long = 0,
    /** Since when it is its turn and nothing of it goes; 0: not known yet. */
    val stillMs: Long = 0,
) {
    val waits: Boolean
        get() = asked && next < job.chunks
}
