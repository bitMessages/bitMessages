package com.yet1other.bit.messaging.file.model

import com.yet1other.bit.messaging.file.FileChunk
import com.yet1other.bit.transport.LinkId

/** A file on its way here. */
internal data class Receiving(
    val job: FileJob,
    /** The chunk that is needed next. */
    val next: Long = job.nextChunk,
    /** What the row says of [next]. */
    val stored: Long = job.nextChunk,
    val disk: Disk = Disk.Opening,
    /** The link that is up since the peer was asked. */
    val askedOn: LinkId? = null,
    /** A chunk is missing, and the peer was asked for it. */
    val gap: Boolean = false,
    /**
     * The frames of the last chunks before [next], which the disk does not have yet: their bytes are granted again when
     * it does.
     */
    val held: List<Int> = emptyList(),
    val moves: Boolean = false,
    val lastMs: Long = 0,
) {
    /** Tells its chunks from others. */
    val fileId: Long = FileChunk.fileIdOf(job.key)

    /** [Full]: refused, tried again from time to time. [Whole]: all is there and is checked. */
    enum class Disk {
        Opening,
        Open,
        Full,
        Whole,
    }
}
