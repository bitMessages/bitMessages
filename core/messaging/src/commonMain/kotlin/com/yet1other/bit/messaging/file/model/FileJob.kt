package com.yet1other.bit.messaging.file.model

import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId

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

internal val FileJob.chunks: Long
    get() = (stored.size + chunkSize - 1) / chunkSize

internal fun FileJob.sizeOf(index: Long): Int = minOf(chunkSize.toLong(), stored.size - index * chunkSize).toInt()
