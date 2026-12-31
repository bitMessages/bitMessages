package com.yet1other.bit.messaging.file

import com.yet1other.bit.messaging.file.model.FileJob
import com.yet1other.bit.messaging.model.MessageId
import kotlinx.coroutines.flow.StateFlow

/**
 * Moves the content of files, in chunks, only over a direct link (ADR-049 §3). It decides nothing about a file:
 * [FileOffers] says which one moves, and hears through [FileProgress] what came. No call here waits for the radio or
 * the disk.
 */
interface FileTransfer {
    /** The files whose bytes come or go now. */
    val moving: StateFlow<Set<MessageId>>

    /**
     * The peer asked for this phone's file just now, from [FileJob.nextChunk] on; for one that goes already: on from
     * there.
     */
    fun send(job: FileJob)

    /** This phone asked for the peer's file, or did before a restart. */
    fun receive(job: FileJob)

    /** Nothing more of it, in either direction. */
    fun stop(id: MessageId)
}
