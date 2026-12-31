package com.yet1other.bit.messaging.file

import com.yet1other.bit.messaging.file.model.FileJob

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
