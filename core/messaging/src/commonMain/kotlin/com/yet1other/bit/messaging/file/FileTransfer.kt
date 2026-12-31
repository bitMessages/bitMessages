package com.yet1other.bit.messaging.file

import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One file on its way between this phone and [peer]. [key] seals its chunks and belongs to this [offer] alone. */
class FileJob(
    val id: MessageId,
    val peer: PeerId,
    val offer: Long,
    val key: ByteArray,
    val chunkSize: Int,
    val stored: StoredFile,
    val nextChunk: Long,
) {
    override fun toString(): String = "FileJob($id, from $nextChunk)"
}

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

/**
 * What a [FileTransfer] tells about a [FileJob]. Each call is stored when it returns, and one about a job that was
 * stopped meanwhile changes nothing.
 */
interface FileProgress {
    /**
     * The chunks before [nextChunk] are at the receiver. Lower than before after a restart, when the last ones had not
     * gone to the disk.
     */
    suspend fun arrived(job: FileJob, nextChunk: Long)

    /** Every chunk came and is on the disk: the whole is checked now. */
    suspend fun allArrived(job: FileJob)

    /** The link broke and there is one again, or the app was started again: the peer is asked for the rest. */
    suspend fun askForTheRest(job: FileJob)

    /** This phone cannot read its own file any more: the peer must not go on asking. */
    suspend fun cannotRead(job: FileJob)
}

/** Before the runtime runs: every file waits. */
internal object NothingMoves : FileTransfer {
    override val moving: StateFlow<Set<MessageId>> = MutableStateFlow(emptySet())

    override fun send(job: FileJob) = Unit

    override fun receive(job: FileJob) = Unit

    override fun stop(id: MessageId) = Unit
}
