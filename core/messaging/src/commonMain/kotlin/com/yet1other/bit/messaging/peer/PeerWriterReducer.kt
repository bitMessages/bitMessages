package com.yet1other.bit.messaging.peer

import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.database.peer.AnnounceWrite
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.transport.PeerId

/**
 * The newest [announce] of a peer and when it, or a message signed with it, came: [atMs] wall clock, [tick] monotonic.
 */
internal data class Heard(val announce: Announce, val atMs: Long, val tick: Long)

/**
 * [stored]: the announce this run last wrote, null before the first. [seenTick]: the [Heard.tick] of the last
 * `last_seen` written. [left]: it went out of range and the last time it was heard is still to be stored; off again
 * with that write, so a peer that is heard after it left is back under the 5 minutes. [writing]: a write is on its way.
 */
internal data class PeerEntry(
    val heard: Heard,
    val stored: Announce? = null,
    val seenTick: Long? = null,
    val left: Boolean = false,
    val writing: Boolean = false,
) {
    /** Heard since the last `last_seen` written. */
    val heardSince: Boolean
        get() = seenTick == null || heard.tick > seenTick
}

/** Both maps: least recently heard first. (A new order alone is no new state to a StateFlow; a new [Heard.tick] is.) */
internal data class PeerWriterState(
    /** The peers with a row. */
    val rows: Set<PeerId> = emptySet(),
    val near: Set<PeerId> = emptySet(),
    /** Heard in this run, with a row. */
    val peers: Map<PeerId, PeerEntry> = emptyMap(),
    /** Heard, without a row: only here, never stored (ADR-055 §7.3). */
    val strangers: Map<PeerId, Heard> = emptyMap(),
)

internal sealed interface PeerWriterEvent {
    /** An announce the protocol side accepted, or a Live message signed by its sender. */
    data class Announced(val peer: PeerId, val heard: Heard) : PeerWriterEvent

    data class Rows(val peers: Set<PeerId>) : PeerWriterEvent

    data class Near(val peers: Set<PeerId>) : PeerWriterEvent

    /** Out of range for [PeerWriterReducer.LEFT_AFTER_MS]. */
    data class Left(val peer: PeerId) : PeerWriterEvent

    /** [outcome] null: the write failed. */
    data class Done(val write: PeerWriterEffect.Write, val outcome: AnnounceWrite?) : PeerWriterEvent
}

internal sealed interface PeerWriterEffect {
    /** [seen]: with `last_seen`. At most one per peer at a time. */
    data class Write(val peer: PeerId, val heard: Heard, val seen: Boolean) : PeerWriterEffect

    /**
     * Started again when the peer leaves again; one that ends while the peer is back is ignored
     * ([PeerWriterEvent.Left]).
     */
    data class StartLeaving(val peer: PeerId) : PeerWriterEffect
}

/**
 * What of the announces goes to the `peer` rows (ADR-055 §7): a new nickname or avatar at once; `last_seen` with the
 * first announce of a run, every [SEEN_EVERY_MS] while the peer stays, and when it left. An announce that changes
 * nothing writes nothing. A stranger waits in memory until something else makes its row.
 */
internal class PeerWriterReducer : Reducer<PeerWriterState, PeerWriterEvent, PeerWriterEffect> {

    override fun reduce(state: PeerWriterState, event: PeerWriterEvent): Next<PeerWriterState, PeerWriterEffect> =
        when (event) {
            is PeerWriterEvent.Announced -> announced(state, event.peer, event.heard)
            is PeerWriterEvent.Rows -> rows(state, event.peers)
            is PeerWriterEvent.Near -> near(state, event.peers)
            is PeerWriterEvent.Left ->
                if (event.peer in state.near) Next(state)
                else plan(state.change(event.peer) { it.copy(left = it.heardSince) }, event.peer)
            is PeerWriterEvent.Done -> done(state, event)
        }

    private fun announced(state: PeerWriterState, peer: PeerId, heard: Heard): Next<PeerWriterState, PeerWriterEffect> {
        val entry = state.peers[peer]
        val last = entry?.heard ?: state.strangers[peer]
        // The mesh forgets the sequence of a sender that fell out of its cache; this one may still know it.
        if (last != null && heard.announce.announceSeq < last.announce.announceSeq) return Next(state)
        if (peer !in state.rows)
            return Next(state.copy(strangers = state.strangers.putLast(peer, heard).atMost(MAX_STRANGERS)))
        return plan(state.withPeer(peer, entry?.copy(heard = heard) ?: PeerEntry(heard)), peer)
    }

    private fun rows(state: PeerWriterState, rows: Set<PeerId>): Next<PeerWriterState, PeerWriterEffect> {
        // A row that was deleted: when that peer comes back it is new, and its row empty again.
        var next =
            state.copy(rows = rows, peers = state.peers.filterKeys { it in rows }, strangers = state.strangers - rows)
        val effects = mutableListOf<PeerWriterEffect>()
        for ((peer, heard) in state.strangers) {
            if (peer !in rows) continue
            val filled = plan(next.withPeer(peer, PeerEntry(heard)), peer)
            next = filled.state
            effects += filled.effects
        }
        return Next(next, effects)
    }

    private fun near(state: PeerWriterState, near: Set<PeerId>): Next<PeerWriterState, PeerWriterEffect> =
        Next(
            state.copy(near = near),
            (state.near - near).filter { it in state.peers }.map { PeerWriterEffect.StartLeaving(it) },
        )

    private fun done(state: PeerWriterState, event: PeerWriterEvent.Done): Next<PeerWriterState, PeerWriterEffect> {
        val (peer, written, seen) = event.write
        val entry = state.peers[peer] ?: return Next(state)
        val ok = event.outcome == AnnounceWrite.Written
        val next =
            state.change(peer) {
                it.copy(
                        stored = if (ok) written.announce else it.stored,
                        seenTick = if (ok && seen) written.tick else it.seenTick,
                        writing = false,
                    )
                    .let { done -> done.copy(left = done.left && done.heardSince) }
            }
        // Refused or failed: only something newer is tried, or this would turn in a circle.
        return if (ok || entry.heard != written) plan(next, peer) else Next(next)
    }

    /** The write that [peer]'s entry needs now, if any. */
    private fun plan(state: PeerWriterState, peer: PeerId): Next<PeerWriterState, PeerWriterEffect> {
        val entry = state.peers[peer] ?: return Next(state)
        if (entry.writing) return Next(state)
        val (heard, stored, seenTick) = entry
        val seen = seenTick == null || heard.tick - seenTick >= SEEN_EVERY_MS || entry.left
        val changed =
            stored == null ||
                stored.nickname != heard.announce.nickname ||
                stored.avatarSeed != heard.announce.avatarSeed
        if (!seen && !changed) return Next(state)
        return Next(state.change(peer) { it.copy(writing = true) }, listOf(PeerWriterEffect.Write(peer, heard, seen)))
    }

    /** At [MAX_PEERS] the least recently heard peer without a write goes; when there is none, [peer] is not taken. */
    private fun PeerWriterState.withPeer(peer: PeerId, entry: PeerEntry): PeerWriterState {
        val all = peers.putLast(peer, entry)
        if (all.size <= MAX_PEERS) return copy(peers = all)
        return copy(peers = all - (all.entries.first { !it.value.writing }.key))
    }

    private inline fun PeerWriterState.change(peer: PeerId, change: (PeerEntry) -> PeerEntry): PeerWriterState {
        val entry = peers[peer] ?: return this
        return copy(peers = peers + (peer to change(entry)))
    }

    private fun <T> Map<PeerId, T>.putLast(peer: PeerId, value: T): Map<PeerId, T> =
        LinkedHashMap(this).also {
            it.remove(peer)
            it[peer] = value
        }

    private fun <T> Map<PeerId, T>.atMost(size: Int): Map<PeerId, T> =
        if (this.size <= size) this else this - keys.first()

    companion object {
        /** Strangers kept in memory (ADR-055 §7.3). */
        const val MAX_STRANGERS = 256

        /** Peers with a row that are followed at a time: as many as the mesh pins (ADR-033 §4). */
        const val MAX_PEERS = 1_024

        const val SEEN_EVERY_MS = 5 * 60_000L

        /** A link that closes and comes back is not a peer that left; as long as the Live area waits. */
        const val LEFT_AFTER_MS = 10_000L
    }
}
