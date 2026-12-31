package com.yet1other.bit.messaging.file

import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.BULK_CREDIT_WINDOW_BYTES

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

/** What a neighbor may send, on one link. */
internal data class Window(
    /** Of frames that are dealt with, not granted again yet. */
    val owed: Int = 0,
    /** The last chunk, or the last time the peer was asked. */
    val lastMs: Long = 0,
    /** Asked again so often since the last chunk. */
    val silences: Int = 0,
)

internal data class TransferState(
    /** The own Ready links of peers with a session that take files. */
    val links: Map<PeerId, LinkId> = emptyMap(),
    /** In the order in which the peers asked; one at a time goes to each peer. */
    val sending: List<Sending> = emptyList(),
    /** In the order in which they were asked for; the first of a peer that can come is the one asked for on a link. */
    val receiving: List<Receiving> = emptyList(),
    val windows: Map<LinkId, Window> = emptyMap(),
    /** Links whose queue is being filled; true: once more after that. */
    val filling: Map<LinkId, Boolean> = emptyMap(),
    val counters: TransferCounters = TransferCounters(),
) {
    val moving: Set<MessageId>
        get() =
            (sending.filter { it.moves }.map { it.job.id } + receiving.filter { it.moves }.map { it.job.id }).toSet()

    /** There is something to look after from time to time. */
    val busy: Boolean
        get() = sending.any { it.job.peer in links } || receiving.any { it.job.peer in links }
}

internal sealed interface TransferEvent {
    data class Send(val job: FileJob) : TransferEvent

    data class Receive(val job: FileJob) : TransferEvent

    data class Stop(val id: MessageId, val nowMs: Long) : TransferEvent

    data class Links(val links: Map<PeerId, LinkId>, val nowMs: Long) : TransferEvent

    /** Some of [id] is on the queue of [link] now, all before [next]. */
    data class Filled(val link: LinkId, val id: MessageId, val run: Int, val next: Long) : TransferEvent

    /** A part of this phone's file [job] is not on the disk, or not as it was. */
    data class Unreadable(val job: FileJob) : TransferEvent

    /** The chunk [index] went to the radio: there is room for one more. */
    data class Gone(val link: LinkId, val id: MessageId, val run: Int, val index: Long, val nowMs: Long) : TransferEvent

    /** An authentic chunk of [job], in a frame of [frameBytes]. */
    class Came(
        val link: LinkId,
        val job: FileJob,
        val index: Long,
        val chunk: ByteArray,
        val frameBytes: Int,
        val nowMs: Long,
    ) : TransferEvent

    /** A frame that is no chunk of a file on its way here. */
    data class Refused(val link: LinkId, val frameBytes: Int, val why: Why, val nowMs: Long) : TransferEvent {
        enum class Why {
            Malformed,
            Unwanted,
            NotOpened,
        }
    }

    /** The disk has the first [bytes] of [job]; after an opening, that is where it goes on. */
    data class Opened(val job: FileJob, val bytes: Long, val nowMs: Long) : TransferEvent

    data class Kept(val job: FileJob, val bytes: Long, val nowMs: Long) : TransferEvent

    data class NotKept(val job: FileJob, val nowMs: Long) : TransferEvent

    data class Tick(val nowMs: Long) : TransferEvent
}

internal sealed interface TransferEffect {
    /** Chunks of [job] from [from] on, as many as the queue takes; ends with [TransferEvent.Filled]. */
    data class Fill(val link: LinkId, val job: FileJob, val run: Int, val from: Long) : TransferEffect

    data class Grant(val link: LinkId, val bytes: Int) : TransferEffect

    /** Ends with [TransferEvent.Opened] or [TransferEvent.NotKept]. */
    data class Open(val job: FileJob) : TransferEffect

    class Write(val job: FileJob, val chunk: ByteArray) : TransferEffect

    data class Close(val id: MessageId) : TransferEffect

    data class Store(val job: FileJob, val nextChunk: Long) : TransferEffect

    /** The accept takes the next chunk from the row, so [Store] goes before it. */
    data class Ask(val job: FileJob) : TransferEffect

    data class Check(val job: FileJob) : TransferEffect

    /** The file of this phone is no more to be had. */
    data class GiveUp(val job: FileJob) : TransferEffect
}

/**
 * Which chunk goes where (ADR-049, amendment 1, part 4). The receiver leads: it asks on each new link, after a gap and
 * after a silence, and grants what it has dealt with. The sender goes on only after it was asked on the link that is
 * there.
 */
internal class TransferReducer : Reducer<TransferState, TransferEvent, TransferEffect> {

    override fun reduce(state: TransferState, event: TransferEvent): Next<TransferState, TransferEffect> =
        with(Step(state)) {
            when (event) {
                is TransferEvent.Send -> send(event.job)
                is TransferEvent.Receive -> receive(event.job)
                is TransferEvent.Stop -> stop(event)
                is TransferEvent.Links -> links(event.links, event.nowMs)
                is TransferEvent.Filled -> filled(event)
                is TransferEvent.Unreadable -> unreadable(event.job)
                is TransferEvent.Gone -> gone(event)
                is TransferEvent.Came -> came(event)
                is TransferEvent.Refused -> refused(event)
                is TransferEvent.Opened -> opened(event)
                is TransferEvent.Kept -> kept(event)
                is TransferEvent.NotKept -> notKept(event)
                is TransferEvent.Tick -> tick(event.nowMs)
            }
            Next(this.state, effects)
        }

    private class Step(var state: TransferState) {
        val effects = mutableListOf<TransferEffect>()

        // The sender.

        fun send(job: FileJob) {
            val known = state.sending.firstOrNull { it.job.same(job) }
            if (known != null) {
                update(known) {
                    copy(
                        job = job,
                        next = job.nextChunk,
                        gone = job.nextChunk,
                        stored = job.nextChunk,
                        run = run + 1,
                        asked = true,
                        stillMs = 0,
                    )
                }
            } else {
                state = state.copy(sending = state.sending.filter { it.job.id != job.id } + Sending(job))
            }
            state.links[job.peer]?.let { fill(it, job.peer) }
        }

        fun filled(event: TransferEvent.Filled) {
            val again = state.filling[event.link] == true
            state = state.copy(filling = state.filling - event.link)
            val file = state.sending.firstOrNull { it.job.id == event.id && it.run == event.run }
            if (file != null) update(file) { copy(next = event.next) }
            val peer = state.links.entries.firstOrNull { it.value == event.link }?.key ?: return
            // The end of a file leaves room for the next one.
            if (again || file == null || event.next == file.job.chunks) fill(event.link, peer)
        }

        fun unreadable(job: FileJob) {
            val file = state.sending.firstOrNull { it.job.same(job) } ?: return
            state = state.copy(sending = state.sending - file)
            effects += TransferEffect.GiveUp(job)
        }

        fun gone(event: TransferEvent.Gone) {
            val peer = state.links.entries.firstOrNull { it.value == event.link }?.key ?: return
            val file = state.sending.firstOrNull { it.job.id == event.id && it.run == event.run }
            if (file != null) {
                val gone = event.index + 1
                val store = gone == file.job.chunks || (gone - file.stored) * file.job.chunkSize >= STORE_BYTES
                update(file) {
                    copy(
                        gone = gone,
                        stored = if (store) gone else stored,
                        moves = true,
                        lastMs = event.nowMs,
                        stillMs = event.nowMs,
                    )
                }
                if (store) effects += TransferEffect.Store(file.job, gone)
            }
            fill(event.link, peer)
        }

        private fun fill(link: LinkId, peer: PeerId) {
            val file = state.sending.firstOrNull { it.job.peer == peer && it.waits } ?: return
            if (link in state.filling) {
                state = state.copy(filling = state.filling + (link to true))
                return
            }
            state = state.copy(filling = state.filling + (link to false))
            effects += TransferEffect.Fill(link, file.job, file.run, file.next)
        }

        // The receiver.

        fun receive(job: FileJob) {
            val link = state.links[job.peer]
            val known = state.receiving.firstOrNull { it.job.id == job.id }
            // Whoever says so has asked the peer just now.
            if (known != null && known.job.same(job)) {
                if (known.disk != Receiving.Disk.Full) update(known) { copy(askedOn = link) }
                return
            }
            if (known != null) drop(known)
            state = state.copy(receiving = state.receiving + Receiving(job, askedOn = link))
            effects += TransferEffect.Open(job)
        }

        fun opened(event: TransferEvent.Opened) {
            val file = of(event.job)?.takeIf { it.disk == Receiving.Disk.Opening } ?: return
            val next = event.bytes.chunksOf(file.job)
            // What the peer was told is what the row said.
            update(file) {
                copy(
                    next = next,
                    disk = Receiving.Disk.Open,
                    askedOn = askedOn.takeIf { next == file.job.nextChunk },
                    lastMs = event.nowMs,
                )
            }
            if (event.bytes == file.job.stored.size) whole(event.job) else comeOn(file.job.peer, event.nowMs)
        }

        fun came(event: TransferEvent.Came) {
            val file = of(event.job)?.takeIf { it.disk == Receiving.Disk.Open }
            when {
                file == null -> drop(event) { copy(unwanted = unwanted + 1) }
                event.index < file.next ->
                    drop(event) { copy(repeated = repeated + 1) }.also { heard(event.link, event.nowMs) }
                event.index > file.next -> {
                    drop(event) { copy(gaps = gaps + 1) }
                    if (!file.gap) state.links[file.job.peer]?.let { ask(of(event.job) ?: return, it, event.nowMs) }
                    of(event.job)?.let { update(it) { copy(gap = true) } }
                }
                event.chunk.size != file.job.sizeOf(event.index) -> drop(event) { copy(malformed = malformed + 1) }
                file.held.size >= MAX_WAITING_CHUNKS -> drop(event) { copy(overrun = overrun + 1) }
                else -> {
                    heard(event.link, event.nowMs)
                    // A frame of a former link was paid for there.
                    val paid = if (state.links[file.job.peer] == event.link) event.frameBytes else 0
                    update(file) {
                        copy(next = next + 1, gap = false, held = held + paid, moves = true, lastMs = event.nowMs)
                    }
                    effects += TransferEffect.Write(file.job, event.chunk)
                }
            }
        }

        private fun drop(event: TransferEvent.Came, count: TransferCounters.() -> TransferCounters) {
            state = state.copy(counters = state.counters.count())
            owe(event.link, event.frameBytes)
        }

        fun refused(event: TransferEvent.Refused) {
            state =
                state.copy(
                    counters =
                        state.counters.run {
                            when (event.why) {
                                TransferEvent.Refused.Why.Malformed -> copy(malformed = malformed + 1)
                                TransferEvent.Refused.Why.Unwanted -> copy(unwanted = unwanted + 1)
                                TransferEvent.Refused.Why.NotOpened -> copy(notOpened = notOpened + 1)
                            }
                        },
                )
            owe(event.link, event.frameBytes)
        }

        fun kept(event: TransferEvent.Kept) {
            val file = of(event.job)?.takeIf { it.disk == Receiving.Disk.Open } ?: return
            val kept = event.bytes.chunksOf(file.job)
            val done = (kept - (file.next - file.held.size)).toInt().coerceIn(0, file.held.size)
            val whole = event.bytes == file.job.stored.size
            val store = !whole && (kept - file.stored) * file.job.chunkSize >= STORE_BYTES
            update(file) { copy(held = held.drop(done), stored = if (store) kept else stored) }
            if (store) effects += TransferEffect.Store(file.job, kept)
            // First: with the last file of a link gone nothing is granted again.
            if (whole) whole(file.job)
            state.links[file.job.peer]?.let { owe(it, file.held.take(done).sum()) }
            if (whole) comeOn(file.job.peer, event.nowMs)
        }

        private fun whole(job: FileJob) {
            of(job)?.let { update(it) { copy(disk = Receiving.Disk.Whole) } }
            effects += TransferEffect.Check(job)
        }

        fun notKept(event: TransferEvent.NotKept) {
            val file = of(event.job)?.takeIf { it.disk != Receiving.Disk.Whole } ?: return
            update(file) {
                copy(
                    disk = Receiving.Disk.Full,
                    askedOn = null,
                    gap = false,
                    held = emptyList(),
                    moves = false,
                    lastMs = event.nowMs,
                )
            }
            state = state.copy(counters = state.counters.run { copy(notKept = notKept + 1) })
            state.links[file.job.peer]?.let { owe(it, file.held.sum()) }
            comeOn(file.job.peer, event.nowMs)
        }

        /**
         * The first file of [peer] that can come is asked for, if it was not since the link came up, and the link has
         * its first grant.
         */
        private fun comeOn(peer: PeerId, nowMs: Long) {
            val link = state.links[peer] ?: return
            val file = first(peer) ?: return
            if (link !in state.windows) {
                state = state.copy(windows = state.windows + (link to Window(lastMs = nowMs)))
                effects += TransferEffect.Grant(link, BULK_CREDIT_WINDOW_BYTES)
            }
            owe(link, 0)
            if (file.askedOn != link) ask(file, link, nowMs)
        }

        private fun ask(file: Receiving, link: LinkId, nowMs: Long) {
            if (file.next != file.stored) effects += TransferEffect.Store(file.job, file.next)
            effects += TransferEffect.Ask(file.job)
            update(file) { copy(stored = next, askedOn = link) }
            window(link) { copy(lastMs = nowMs) }
        }

        private fun heard(link: LinkId, nowMs: Long) = window(link) { copy(lastMs = nowMs, silences = 0) }

        /**
         * [bytes] of [link] are dealt with. While no file is to come they are not granted again: a sender that has not
         * heard of it yet stops by itself.
         */
        private fun owe(link: LinkId, bytes: Int) {
            window(link) { copy(owed = owed + bytes) }
            val owed = state.windows[link]?.owed ?: return
            val peer = state.links.entries.firstOrNull { it.value == link }?.key ?: return
            if (owed == 0 || first(peer) == null) return
            window(link) { copy(owed = 0) }
            effects += TransferEffect.Grant(link, owed)
        }

        private fun first(peer: PeerId) =
            state.receiving.firstOrNull { it.job.peer == peer && it.disk == Receiving.Disk.Open }

        // Both.

        fun stop(event: TransferEvent.Stop) {
            state = state.copy(sending = state.sending.filter { it.job.id != event.id })
            val file = state.receiving.firstOrNull { it.job.id == event.id } ?: return
            drop(file)
            comeOn(file.job.peer, event.nowMs)
        }

        private fun drop(file: Receiving) {
            state = state.copy(receiving = state.receiving - file)
            effects += TransferEffect.Close(file.job.id)
            state.links[file.job.peer]?.let { owe(it, file.held.sum()) }
        }

        fun links(links: Map<PeerId, LinkId>, nowMs: Long) {
            val before = state.links
            fun moved(peer: PeerId) = peer in before && before[peer] != links[peer]
            val alive = links.values.toSet()
            state =
                state.copy(
                    links = links,
                    // One that was asked for while there was no link goes with the first link; one that went before is
                    // asked for anew.
                    sending =
                        state.sending.map { if (moved(it.job.peer)) it.copy(asked = false, moves = false) else it },
                    receiving =
                        state.receiving.map {
                            if (moved(it.job.peer))
                                it.copy(askedOn = null, gap = false, moves = false, held = it.held.map { 0 })
                            else it
                        },
                    windows = state.windows.filterKeys { it in alive },
                )
            for ((peer, link) in links) {
                if (before[peer] == link) continue
                comeOn(peer, nowMs)
                fill(link, peer)
            }
        }

        fun tick(nowMs: Long) {
            for ((peer, link) in state.links) {
                state.receiving
                    .filter { it.job.peer == peer && it.disk == Receiving.Disk.Full && nowMs - it.lastMs >= FULL_MS }
                    .forEach { file ->
                        update(file) { copy(disk = Receiving.Disk.Opening) }
                        effects += TransferEffect.Open(file.job)
                    }
                silence(peer, link, nowMs)
                turn(peer, link, nowMs)
            }
            state =
                state.copy(
                    sending =
                        state.sending.map {
                            if (it.moves && nowMs - it.lastMs >= STILL_MS) it.copy(moves = false) else it
                        },
                    receiving =
                        state.receiving.map {
                            if (it.moves && nowMs - it.lastMs >= STILL_MS) it.copy(moves = false) else it
                        },
                )
        }

        /**
         * Nothing came for a while: a chunk, the accept or a credit may be lost, or the sender is busy with its
         * messages.
         */
        private fun silence(peer: PeerId, link: LinkId, nowMs: Long) {
            val window = state.windows[link] ?: return
            val file = first(peer) ?: return
            if (nowMs - window.lastMs < minOf(SILENCE_MS shl minOf(window.silences, 10), MAX_SILENCE_MS)) return
            state = state.copy(counters = state.counters.run { copy(silences = silences + 1) })
            window(link) { copy(silences = silences + 1) }
            // Always: the bytes of lost frames count as under way at the sender until more is granted, and from here
            // they look like
            // bytes that did not go yet. So a sender may have more granted than a window; it still has no more than
            // that under way.
            effects += TransferEffect.Grant(link, BULK_CREDIT_WINDOW_BYTES)
            ask(file, link, nowMs)
        }

        /** A file that stands still lets the next one of its peer go, such as when the peer has no room for it. */
        private fun turn(peer: PeerId, link: LinkId, nowMs: Long) {
            val file = state.sending.firstOrNull { it.job.peer == peer && it.waits } ?: return
            if (file.stillMs == 0L) return update(file) { copy(stillMs = nowMs) }
            if (nowMs - file.stillMs < SILENCE_MS) return
            state =
                state.copy(
                    sending =
                        (state.sending - file + file).map { if (it.job.peer == peer) it.copy(stillMs = 0) else it },
                )
            // Also if the word that there is room was lost.
            fill(link, peer)
        }

        private fun of(job: FileJob) = state.receiving.firstOrNull { it.job.same(job) }

        private fun update(file: Sending, change: Sending.() -> Sending) {
            state = state.copy(sending = state.sending.map { if (it.job.id == file.job.id) it.change() else it })
        }

        private fun update(file: Receiving, change: Receiving.() -> Receiving) {
            state = state.copy(receiving = state.receiving.map { if (it.job.id == file.job.id) it.change() else it })
        }

        private fun window(link: LinkId, change: Window.() -> Window) {
            state.windows[link]?.let { state = state.copy(windows = state.windows + (link to it.change())) }
        }
    }

    companion object {
        /** Without a chunk for so long the peer is asked again; then after twice as long, up to [MAX_SILENCE_MS]. */
        const val SILENCE_MS = 10_000L
        const val MAX_SILENCE_MS = 5 * 60_000L

        /** A file is shown as moving for so long after its last chunk: an album or a voice note may go first. */
        const val STILL_MS = 30_000L

        /** A file that found no room is tried again. */
        const val FULL_MS = 60_000L

        /** How much of a file goes between two writes of its row, which wake up the chat on the screen. */
        const val STORE_BYTES = 16 * 1_024L

        /**
         * The most chunks of a file that wait for the disk: a sender that saved up its grants could send them all at
         * once.
         */
        const val MAX_WAITING_CHUNKS = 64

        private fun FileJob.same(other: FileJob) =
            id == other.id && offer == other.offer && stored.name == other.stored.name

        private fun Long.chunksOf(job: FileJob): Long =
            if (this == job.stored.size) job.chunks else this / job.chunkSize
    }
}

internal val FileJob.chunks: Long
    get() = (stored.size + chunkSize - 1) / chunkSize

internal fun FileJob.sizeOf(index: Long): Int = minOf(chunkSize.toLong(), stored.size - index * chunkSize).toInt()
