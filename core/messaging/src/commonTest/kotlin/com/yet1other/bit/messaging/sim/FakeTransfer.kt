package com.yet1other.bit.messaging.sim

import com.yet1other.bit.messaging.file.FileProgress
import com.yet1other.bit.messaging.file.FileTransfer
import com.yet1other.bit.messaging.file.model.FileJob
import com.yet1other.bit.messaging.model.MessageId
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Knows what it was told to move, and moves nothing by itself: [bring] is the radio. */
internal class FakeTransfer(val progress: FileProgress) : FileTransfer {
    val sending = mutableMapOf<MessageId, FileJob>()
    val receiving = mutableMapOf<MessageId, FileJob>()
    override val moving = MutableStateFlow(emptySet<MessageId>())

    override fun send(job: FileJob) {
        sending[job.id] = job
    }

    override fun receive(job: FileJob) {
        receiving[job.id] = job
    }

    override fun stop(id: MessageId) {
        sending -= id
        receiving -= id
        moving.update { it - id }
    }
}

/**
 * [chunks] chunks of [id], all when it is null, from this phone to [to], from where the sender was asked to begin.
 * Fails when the two do not agree on the offer and its key. [change] is what a bad radio or a bad sender makes of the
 * bytes.
 */
internal suspend fun SimNode.bring(
    id: MessageId,
    to: SimNode,
    chunks: Int? = null,
    change: (ByteArray) -> ByteArray = { it },
) {
    val out = transfer.sending.getValue(id)
    val into = to.transfer.receiving.getValue(id)
    assertEquals(out.offer to out.chunkSize, into.offer to into.chunkSize)
    assertContentEquals(out.key, into.key)
    val size = out.stored.size
    val all = ((size + out.chunkSize - 1) / out.chunkSize).toInt()
    val end = chunks?.let { minOf(all, out.nextChunk.toInt() + it) } ?: all
    val writer = checkNotNull(to.fileStore.write(into.stored))
    val from = out.nextChunk * out.chunkSize
    check(from <= writer.kept) { "a gap: the receiver has ${writer.kept}" }
    writer.append(
        checkNotNull(fileStore.read(out.stored, from, (minOf(size, end.toLong() * out.chunkSize) - from).toInt()))
            .let(change),
    )
    to.transfer.progress.arrived(into, end.toLong())
    if (end == all) to.transfer.progress.allArrived(into)
}
