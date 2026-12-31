package com.yet1other.bit.messaging.file

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.database.failure.databaseCallUntilDone
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.file.FileWriter
import com.yet1other.bit.messaging.file.model.FileJob
import com.yet1other.bit.messaging.file.model.TransferCounters
import com.yet1other.bit.messaging.file.model.chunks
import com.yet1other.bit.messaging.file.model.sizeOf
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.BulkSendResult
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The chunks of files on the Bulk channel: [TransferReducer] in an [ActorStateOwner], and one worker each for what is
 * sent, what goes to the disk and what goes to the rows. [scope] runs one coroutine at a time.
 */
internal class BulkFileTransfer(
    private val scope: CoroutineScope,
    private val links: LinkManager,
    private val progress: FileProgress,
    private val store: FileStore,
    /** Room on this phone for so many more bytes. */
    private val hasRoom: (Long) -> Boolean,
    private val clock: MonotonicClock,
) : FileTransfer {

    /**
     * What [FileOffers] says, in order. Bound: one per change of a file by the user or a peer; each is taken at once.
     */
    private val orders = Channel<TransferEvent>(Channel.UNLIMITED)

    /** Never full: one per link, and a link counts as filling until its worker is done. */
    private val fills = Channel<TransferEffect.Fill>(Channel.UNLIMITED)

    /** Bound: [TransferReducer.MAX_WAITING_CHUNKS] and one opening for each file. */
    private val disk = Channel<TransferEffect>(Channel.UNLIMITED)

    /**
     * Bound: one per 16 KiB of a file, one when it cannot be read, and the asks, which come at a growing distance or
     * after a chunk that came.
     */
    private val rows = Channel<TransferEffect>(Channel.UNLIMITED)

    private val mutableMoving = MutableStateFlow<Set<MessageId>>(emptySet())
    override val moving: StateFlow<Set<MessageId>> = mutableMoving.asStateFlow()

    private val owner = ActorStateOwner(scope, TransferState(), TransferReducer(), interpret = ::interpret)

    val counters: TransferCounters
        get() = owner.state.value.counters

    /** [peers]: the own Ready links of peers that have a session and take files. */
    fun start(peers: Flow<Map<PeerId, LinkId>>) {
        scope.launch { for (order in orders) submit(order) }
        scope.launch { for (fill in fills) fill(fill) }
        scope.launch {
            val writers = mutableMapOf<MessageId, FileWriter>()
            for (work in disk) write(work, writers)
        }
        scope.launch { for (work in rows) store(work) }
        scope.launch { peers.distinctUntilChanged().collect { submit(TransferEvent.Links(it, clock.nowMs())) } }
        scope.launch { links.bulk.collect(::came) }
        scope.launch { owner.state.map { it.moving }.collect { mutableMoving.value = it } }
        scope.launch {
            owner.state
                .map { it.busy }
                .distinctUntilChanged()
                .collectLatest { busy ->
                    while (busy) {
                        delay(TICK_MS)
                        owner.offer(TransferEvent.Tick(clock.nowMs()))
                    }
                }
        }
    }

    override fun send(job: FileJob) = order(TransferEvent.Send(job))

    override fun receive(job: FileJob) = order(TransferEvent.Receive(job))

    override fun stop(id: MessageId) = order(TransferEvent.Stop(id, clock.nowMs()))

    private fun order(event: TransferEvent) {
        orders.trySend(event)
    }

    /** Nothing here has a second chance but the ticks: all else waits for room in the mailbox. */
    private suspend fun submit(event: TransferEvent) {
        while (!owner.offer(event)) delay(FULL_PAUSE_MS)
    }

    private fun interpret(effect: TransferEffect) {
        when (effect) {
            is TransferEffect.Fill -> fills.trySend(effect)
            // False: the link has ended, and its end is on the way here.
            is TransferEffect.Grant -> links.grantBulk(effect.link, effect.bytes)
            is TransferEffect.Open,
            is TransferEffect.Write,
            is TransferEffect.Close -> disk.trySend(effect)
            is TransferEffect.Store,
            is TransferEffect.Ask,
            is TransferEffect.Check,
            is TransferEffect.GiveUp -> rows.trySend(effect)
        }
    }

    /** A slow collector is no harm: what waits is bounded by the grants. */
    private suspend fun came(frame: InboundFrame) {
        val size = frame.bytes.size
        fun refused(why: TransferEvent.Refused.Why) = TransferEvent.Refused(frame.link, size, why, clock.nowMs())
        val chunk = FileChunk.decode(frame.bytes) ?: return submit(refused(TransferEvent.Refused.Why.Malformed))
        val job =
            owner.state.value.receiving.firstOrNull { it.fileId == chunk.fileId }?.job
                ?: return submit(refused(TransferEvent.Refused.Why.Unwanted))
        val clear = chunk.open(job.key) ?: return submit(refused(TransferEvent.Refused.Why.NotOpened))
        submit(TransferEvent.Came(frame.link, job, chunk.index, clear, size, clock.nowMs()))
    }

    private val sealer = ChunkSealer()

    /**
     * The last piece read, of [pieceOf] from [pieceAt] on: a block of the store is opened as a whole, and holds several
     * chunks.
     */
    private var piece = ByteArray(0)
    private var pieceAt = 0L
    private var pieceOf: FileJob? = null

    private suspend fun fill(fill: TransferEffect.Fill) {
        val job = fill.job
        var next = fill.from
        try {
            while (next < job.chunks) {
                val index = next
                val chunk = chunk(job, index)
                if (chunk == null) {
                    // Before Filled, so that the next file of the peer goes with it.
                    submit(TransferEvent.Unreadable(job))
                    break
                }
                val gone = {
                    owner.offer(TransferEvent.Gone(fill.link, job.id, fill.run, index, clock.nowMs()))
                    Unit
                }
                if (links.sendBulk(fill.link, sealer.frame(job.key, index, chunk), gone) != BulkSendResult.Queued) break
                next++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The other files still go through here. This chunk is tried again by a tick.
            Log.w(TAG, "a chunk was not made (${e::class.simpleName})")
        }
        submit(TransferEvent.Filled(fill.link, job.id, fill.run, next))
    }

    private suspend fun chunk(job: FileJob, index: Long): ByteArray? {
        val at = index * job.chunkSize
        val size = job.sizeOf(index)
        if (pieceOf !== job || at !in pieceAt..pieceAt + piece.size - size) {
            piece = store.read(job.stored, at, PIECE_BYTES) ?: return null
            pieceAt = at
            pieceOf = job
        }
        val from = (at - pieceAt).toInt()
        return piece.copyOfRange(from, from + size)
    }

    private suspend fun write(work: TransferEffect, writers: MutableMap<MessageId, FileWriter>) {
        when (work) {
            is TransferEffect.Open -> {
                val job = work.job
                val writer = store.write(job.stored)?.takeIf { hasRoom(job.stored.size - it.kept) }
                if (writer == null) return submit(TransferEvent.NotKept(job, clock.nowMs()))
                writers[job.id] = writer
                submit(TransferEvent.Opened(job, writer.kept, clock.nowMs()))
            }
            is TransferEffect.Write -> {
                val job = work.job
                // Null: a chunk after one that was not kept.
                val writer = writers[job.id] ?: return
                val before = writer.kept
                val kept = writer.append(work.chunk)
                if (!kept || (writer.kept > before && !hasRoom(job.stored.size - writer.kept))) {
                    writers -= job.id
                    return submit(TransferEvent.NotKept(job, clock.nowMs()))
                }
                if (writer.kept > before) submit(TransferEvent.Kept(job, writer.kept, clock.nowMs()))
            }
            is TransferEffect.Close -> writers -= work.id
            else -> Unit
        }
    }

    private suspend fun store(work: TransferEffect) {
        databaseCallUntilDone("store the progress of a file") {
            when (work) {
                is TransferEffect.Store -> progress.arrived(work.job, work.nextChunk)
                is TransferEffect.Ask -> progress.askForTheRest(work.job)
                is TransferEffect.Check -> progress.allArrived(work.job)
                is TransferEffect.GiveUp -> progress.cannotRead(work.job)
                else -> Unit
            }
        }
    }

    private companion object {
        const val TAG = "Files"
        const val TICK_MS = 1_000L
        const val FULL_PAUSE_MS = 50L

        /** A block of the store. */
        const val PIECE_BYTES = 8 * 1_024
    }
}
