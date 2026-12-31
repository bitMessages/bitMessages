package com.yet1other.bit.messaging.delivery

import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.messaging.delivery.model.DeliveryStatus
import com.yet1other.bit.messaging.delivery.model.HopAckLatency
import com.yet1other.bit.messaging.delivery.model.LinkAckStats
import com.yet1other.bit.messaging.delivery.model.RestoredEntry
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

data class Delivery(
    val id: MessageId,
    val to: PeerId,
    val status: DeliveryStatus,
    /**
     * A part of a voice note or a photo: it goes after every message and event, a few at once
     * ([DeliveryLimits.PART_WINDOW]).
     */
    val part: Boolean = false,
    /** A Transmit effect is out and its result has not come back. */
    val transmitting: Boolean = false,
    /** It just failed: wait for the retry timer (or a reachability change) before the next transmit. */
    val held: Boolean = false,
    /**
     * Held since its last link dropped, with no timer: [DeliveryEvent.RouteChanged] or a reachability change wakes it.
     */
    val waitsForRoute: Boolean = false,
    /** An event the peer's session does not take ([DeliveryEvent.Parked]): it waits for the peer's next session. */
    val parked: Boolean = false,
    val attempts: Int = 0,
    /** The written attempt: the link it went out on and its packets still without a hop ack. */
    val link: LinkId? = null,
    /** Every link that took the attempt ([link] among them): toward relays it goes on each (3.6, `Sent.links`). */
    val links: Set<LinkId> = emptySet(),
    val unacked: Set<Long> = emptySet(),
    /** Packets of the attempt still in our link queue; the hop-ack timer starts when this is empty. */
    val unwritten: Set<Long> = emptySet(),
    /** Hop-ack timeouts in a row (backoff, ADR-028); a hop ack resets it. */
    val hopTimeouts: Int = 0,
    /** DELIVERY_ACK timeouts with a path, since the last reachability change or new session: the backoff. */
    val ackTimeouts: Int = 0,
    /**
     * It had such a timeout: it shares [DeliveryLimits.OVERDUE_WINDOW] slots ([DeliveryLimits.OVERDUE_PART_WINDOW] for
     * a part) with the other overdue entries until it is acked, so entries the peer never acks cannot keep newer ones
     * out. A reachability change does not clear it.
     */
    val overdue: Boolean = false,
    /** The session the written attempt was sealed in; only hop acks of this epoch count (ADR-028). */
    val epoch: Int = 0,
    /** The attempt went over the recipient's own link, not to relays. */
    val direct: Boolean = true,
) {
    /**
     * The recipient acks only what it opened, in the session of the attempt; a relay acks on custody, with epoch 0, and
     * that counts only for an attempt that went to relays (ADR-028 amendment 2026-12-13). It may show Sent, never more.
     */
    fun takesHopAck(epoch: Int): Boolean = epoch == this.epoch || (!direct && epoch == 0)

    val written: Boolean
        get() = status == DeliveryStatus.Sending && link != null
}

data class DeliveryState(
    /** Insertion order = enqueue order, so the window sends the oldest first. */
    val entries: Map<MessageId, Delivery> = emptyMap(),
    val reachable: Set<PeerId> = emptySet(),
    /** Relays on the route to each peer, as the directory shows it; a peer not in it counts as 0. */
    val relays: Map<PeerId, Int> = emptyMap(),
    val unexpectedEvents: Long = 0,
    val requeuedOnLinkDrop: Long = 0,
    val hopAckTimeouts: Long = 0,
    val linkAcks: LinkAckStats = LinkAckStats(),
    val hopAckLatency: HopAckLatency = HopAckLatency(),
    /**
     * Links that dropped lately ([DeliveryLimits.GONE_LINKS] kept; ids only grow). A transmit result can come after its
     * link's [DeliveryEvent.LinkDropped] (review 3.6 finding 3): such a link is no part of the attempt.
     */
    val goneLinks: Set<LinkId> = emptySet(),
) {
    /** An entry whose ack can still come now: its peer has a path and takes it ([Delivery.parked]). */
    val delivering: Boolean
        get() = entries.values.any { !it.parked && it.to in reachable }
}

sealed interface DeliveryTimer {
    data class HopAckTimeout(val id: MessageId) : DeliveryTimer

    data class AckTimeout(val id: MessageId) : DeliveryTimer

    data class Retry(val id: MessageId) : DeliveryTimer
}

sealed interface DeliveryEvent {
    /** Open Outbox entries at start (architecture §8.3: nothing else survives a restart). */
    class Restored(val entries: List<RestoredEntry>) : DeliveryEvent

    /** The message and its Outbox entry are committed. */
    data class Enqueued(val id: MessageId, val to: PeerId, val part: Boolean = false) : DeliveryEvent

    /**
     * The user asks for these to go now. One that is not here (it had failed) starts as new; one that waits loses its
     * backoff and its place among the overdue; one being written stays. One for a peer that does not take it stays
     * parked. [parts]: which of them are parts.
     */
    data class SendNow(val ids: List<MessageId>, val to: PeerId, val parts: Set<MessageId> = emptySet()) : DeliveryEvent

    /** [relays]: relays on the route to each of [peers] that the directory shows over hops (the retry times grow). */
    data class Reachable(val peers: Set<PeerId>, val relays: Map<PeerId, Int> = emptyMap()) : DeliveryEvent

    data class Transmitted(val id: MessageId, val result: SessionSendResult) : DeliveryEvent

    /**
     * The transmit of an event entry did not go: the peer's handshake did not announce its feature. Nothing can change
     * that before the peer's next session, so the entry waits for [SessionEstablished] with no retry timer and no write
     * to the database.
     */
    data class Parked(val id: MessageId) : DeliveryEvent

    /**
     * LINK_ACK: the next hop opened these packets in the session [epoch], or a relay took them (0) (ADR-028). [link]
     * and [atMs] (monotonic) feed the counters of ADR-031 item 3 only, whatever the packets.
     */
    data class HopAcked(
        val packetIds: List<Long>,
        val epoch: Int = 0,
        val link: LinkId? = null,
        val atMs: Long? = null,
    ) : DeliveryEvent

    /**
     * A packet's frame left our link queue: time spent queued never counts toward the hop-ack timeout. [atMs]
     * (monotonic) feeds the hop-ack latency of ADR-031 item 3 only.
     */
    data class Written(val packetId: Long, val atMs: Long? = null) : DeliveryEvent

    /** A Ready link is gone: its written, unacked attempts go back to Queued at once (ADR-028). */
    data class LinkDropped(val link: LinkId) : DeliveryEvent

    /**
     * The Ready links changed and some are left, or a new one came: an attempt whose last link dropped may have a route
     * now (3.6; it replaces the 1 s retry). Sent after the [LinkDropped] events of the same change.
     */
    data object RouteChanged : DeliveryEvent

    /**
     * A new Noise session with [peer] is Established ([epoch]). Written attempts sealed in another session may never
     * open there: they go back to Queued and are sealed again with the new keys (the receiver dedups by message id).
     * Sent messages stay Sent if their hop ack came after the recipient opened them; those that only a relay took go
     * again too.
     */
    data class SessionEstablished(val peer: PeerId, val epoch: Int = 0) : DeliveryEvent

    /**
     * End-to-end acked by [from]. [atMs] (wall clock) is when the packet came: a read mark in the same packet must be
     * stored with this very time, else the text it acks could count as delivered after the reading.
     */
    data class Acked(val ids: List<MessageId>, val from: PeerId, val atMs: Long? = null) : DeliveryEvent

    /**
     * These entries must not be sent any more (an own reaction set superseded by a newer one before its ack); their
     * Outbox entries are already DONE. They leave the state with their timers; a transmit still out is ignored.
     */
    data class Cancelled(val ids: List<MessageId>) : DeliveryEvent

    data class Timer(val timer: DeliveryTimer) : DeliveryEvent

    /**
     * The run ends. What has no hop ack yet goes back to Queued in the Outbox, so nothing shows as being sent while the
     * mesh is off; the next run restores it ([Restored]). The last event of a run.
     */
    data object Stopped : DeliveryEvent
}

sealed interface DeliveryEffect {
    data class Transmit(val id: MessageId, val to: PeerId) : DeliveryEffect

    /**
     * One database transaction: Outbox state + message status. Sending with [packetId] = written (Outbox IN_FLIGHT);
     * Sent = hop-acked; Delivered = end-to-end acked. [atMs]: when that was (wall clock), null = now.
     */
    data class Persist(
        val id: MessageId,
        val status: DeliveryStatus,
        val packetId: Long? = null,
        val atMs: Long? = null,
    ) : DeliveryEffect

    data class StartTimer(val timer: DeliveryTimer, val delayMs: Long) : DeliveryEffect

    data class CancelTimer(val timer: DeliveryTimer) : DeliveryEffect

    /**
     * No hop ack or no DELIVERY_ACK in time: the peer may have lost our session without a way to tell us (it restarted
     * behind relays). [com.yet1other.bit.protocol.SessionLayer.doubt] decides whether a handshake goes beside the
     * session.
     */
    data class Doubt(val to: PeerId) : DeliveryEffect

    /** After the last [Persist] of the run ([DeliveryEvent.Stopped]). */
    data object Finish : DeliveryEffect
}

class DeliveryReducer : Reducer<DeliveryState, DeliveryEvent, DeliveryEffect> {

    override fun reduce(state: DeliveryState, event: DeliveryEvent): Next<DeliveryState, DeliveryEffect> {
        val effects = mutableListOf<DeliveryEffect>()
        val next =
            when (event) {
                is DeliveryEvent.Restored -> restored(state, event, effects)
                is DeliveryEvent.Enqueued -> enqueued(state, event, effects)
                is DeliveryEvent.SendNow -> sendNow(state, event, effects)
                is DeliveryEvent.Reachable -> reachable(state, event, effects)
                is DeliveryEvent.Transmitted -> transmitted(state, event, effects)
                is DeliveryEvent.Parked -> parked(state, event, effects)
                is DeliveryEvent.HopAcked -> hopAcked(state, event, effects)
                is DeliveryEvent.Written -> written(state, event, effects)
                is DeliveryEvent.LinkDropped -> linkDropped(state, event, effects)
                DeliveryEvent.RouteChanged -> routeChanged(state, effects)
                is DeliveryEvent.SessionEstablished -> sessionEstablished(state, event, effects)
                is DeliveryEvent.Acked -> acked(state, event, effects)
                is DeliveryEvent.Cancelled -> cancelled(state, event, effects)
                is DeliveryEvent.Timer -> timer(state, event.timer, effects)
                DeliveryEvent.Stopped -> stopped(state, effects)
            } ?: return Next(state.copy(unexpectedEvents = state.unexpectedEvents + 1))
        return Next(next, effects)
    }

    private fun restored(
        state: DeliveryState,
        event: DeliveryEvent.Restored,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState? {
        var next = state
        for (entry in event.entries) {
            if (entry.id in next.entries) continue
            next =
                if (entry.sent) {
                    // Hop-acked before the restart: the next phone has it; restart the end-to-end ack timer (ADR-028).
                    effects +=
                        DeliveryEffect.StartTimer(DeliveryTimer.AckTimeout(entry.id), DeliveryLimits.ACK_TIMEOUT_MS)
                    next.put(Delivery(entry.id, entry.to, DeliveryStatus.Sent, entry.part, attempts = 1))
                } else {
                    // Not written, or written without a hop ack: send again (the receiver dedups by message id).
                    effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
                    next.put(Delivery(entry.id, entry.to, DeliveryStatus.Queued, entry.part))
                }
        }
        return next.peers().fold(next) { s, peer -> settle(s, peer, effects) }
    }

    private fun enqueued(
        state: DeliveryState,
        event: DeliveryEvent.Enqueued,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState? {
        if (event.id in state.entries) return null
        val added = state.put(Delivery(event.id, event.to, DeliveryStatus.Queued, event.part))
        val settled = settle(added, event.to, effects)
        // The enqueue transaction already wrote a status; write the settled one if it differs from Queued.
        if (settled.entries.getValue(event.id).status == DeliveryStatus.Queued) {
            effects += DeliveryEffect.Persist(event.id, DeliveryStatus.Queued)
        }
        return settled
    }

    private fun sendNow(
        state: DeliveryState,
        event: DeliveryEvent.SendNow,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        var next = state
        for (id in event.ids) {
            val entry = next.entries[id]
            if (entry == null) {
                next = next.put(Delivery(id, event.to, DeliveryStatus.Queued, id in event.parts))
                continue
            }
            if (entry.transmitting || entry.written) continue
            if (entry.status == DeliveryStatus.Sent) next = requeue(next, entry, effects)
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.Retry(id))
            next =
                next.put(
                    next.entries
                        .getValue(id)
                        .copy(held = false, waitsForRoute = false, ackTimeouts = 0, overdue = false),
                )
        }
        val settled = settle(next, event.to, effects)
        // The database wrote a status for the new ones, as for Enqueued.
        for (id in event.ids) {
            if (id !in state.entries && settled.entries.getValue(id).status == DeliveryStatus.Queued)
                effects += DeliveryEffect.Persist(id, DeliveryStatus.Queued)
        }
        return settled
    }

    private fun reachable(
        state: DeliveryState,
        event: DeliveryEvent.Reachable,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val changed = (state.reachable - event.peers) + (event.peers - state.reachable)
        val next = state.copy(reachable = event.peers, relays = event.relays)
        return changed.fold(next) { s, peer -> settle(s, peer, effects, releaseHeld = true) }
    }

    private fun transmitted(
        state: DeliveryState,
        event: DeliveryEvent.Transmitted,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState? {
        val entry = state.entries[event.id] ?: return state // acked while the write was out: nothing left to do
        if (!entry.transmitting) return null
        val next =
            when (val result = event.result) {
                is SessionSendResult.Sent -> {
                    val live = (result.links.toSet() + result.link) - state.goneLinks
                    if (live.isEmpty()) {
                        // Every link of the attempt dropped before this result came: nothing will be written or acked
                        // there. Queued again, and settled below like any entry with a path (the mesh picks live
                        // links).
                        effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
                        return settle(
                            state.put(entry.copy(status = DeliveryStatus.Queued, transmitting = false)),
                            entry.to,
                            effects,
                        )
                    }
                    // The hop-ack timer starts when the frames leave our queue (Written), not now.
                    effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Sending, result.packetIds.first())
                    state.put(
                        entry.copy(
                            transmitting = false,
                            attempts = entry.attempts + 1,
                            link = result.link.takeIf { it in live } ?: live.first(),
                            links = live,
                            unacked = result.packetIds.toSet(),
                            unwritten = result.packetIds.toSet(),
                            epoch = result.epoch,
                            direct = result.direct,
                        ),
                    )
                }
                SessionSendResult.Backpressure -> {
                    effects +=
                        DeliveryEffect.StartTimer(DeliveryTimer.Retry(entry.id), DeliveryLimits.BACKPRESSURE_RETRY_MS)
                    state.put(entry.copy(transmitting = false, held = true))
                }
                SessionSendResult.NoRoute,
                SessionSendResult.NoSession -> {
                    effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
                    effects +=
                        DeliveryEffect.StartTimer(
                            DeliveryTimer.Retry(entry.id),
                            DeliveryLimits.retryMs(entry.attempts, state.relaysTo(entry.to)),
                        )
                    state.put(entry.copy(status = DeliveryStatus.Queued, transmitting = false, held = true))
                }
            }
        return settle(next, entry.to, effects)
    }

    private fun parked(
        state: DeliveryState,
        event: DeliveryEvent.Parked,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState? {
        val entry = state.entries[event.id] ?: return state // cancelled while the transmit was out
        if (!entry.transmitting) return null
        // It keeps its status (Sending, as the Outbox has it): nothing is written and no timer runs for it.
        val next = state.put(entry.copy(transmitting = false, parked = true))
        return settle(next, entry.to, effects)
    }

    private fun hopAcked(
        state: DeliveryState,
        event: DeliveryEvent.HopAcked,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val acked = event.packetIds.toSet()
        var next = event.link?.let { state.copy(linkAcks = state.linkAcks.hopAcked(it)) } ?: state
        if (event.atMs != null)
            next = next.copy(hopAckLatency = next.hopAckLatency.hopAcked(event.packetIds, event.atMs))
        for (entry in state.entries.values) {
            if (!entry.written || !entry.takesHopAck(event.epoch) || entry.unacked.none { it in acked }) continue
            val left = entry.unacked - acked
            next =
                if (left.isEmpty()) {
                    effects += DeliveryEffect.CancelTimer(DeliveryTimer.HopAckTimeout(entry.id))
                    effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Sent)
                    effects +=
                        DeliveryEffect.StartTimer(
                            DeliveryTimer.AckTimeout(entry.id),
                            DeliveryLimits.ackTimeoutMs(state.relaysTo(entry.to)),
                        )
                    next.put(
                        entry.copy(
                            status = DeliveryStatus.Sent,
                            link = null,
                            links = emptySet(),
                            unacked = emptySet(),
                            unwritten = emptySet(),
                            hopTimeouts = 0,
                        ),
                    )
                } else {
                    next.put(entry.copy(unacked = left))
                }
        }
        return next
    }

    private fun written(
        state: DeliveryState,
        event: DeliveryEvent.Written,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val timed =
            event.atMs?.let { state.copy(hopAckLatency = state.hopAckLatency.written(event.packetId, it)) } ?: state
        return writtenEntry(timed, event, effects)
    }

    private fun writtenEntry(
        state: DeliveryState,
        event: DeliveryEvent.Written,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val entry = state.entries.values.firstOrNull { it.written && event.packetId in it.unwritten } ?: return state
        val left = entry.unwritten - event.packetId
        if (left.isEmpty()) {
            effects +=
                DeliveryEffect.StartTimer(
                    DeliveryTimer.HopAckTimeout(entry.id),
                    DeliveryLimits.hopAckTimeoutMs(entry.hopTimeouts),
                )
        }
        return state.put(entry.copy(unwritten = left))
    }

    private fun linkDropped(
        state: DeliveryState,
        event: DeliveryEvent.LinkDropped,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val ended =
            state.copy(
                linkAcks = state.linkAcks.ended(event.link),
                goneLinks =
                    (state.goneLinks + event.link).let {
                        if (it.size > DeliveryLimits.GONE_LINKS) it.drop(it.size - DeliveryLimits.GONE_LINKS).toSet()
                        else it
                    },
            )
        val on = state.entries.values.filter { it.written && event.link in it.links }
        // An attempt that other links still carry waits for their hop acks: one of those neighbors may have it.
        var next =
            on.filter { it.links.size > 1 }
                .fold(ended) { s, entry ->
                    val left = entry.links - event.link
                    s.put(entry.copy(links = left, link = entry.link?.takeIf { it in left } ?: left.first()))
                }
        val dropped = on.filter { it.links.size == 1 }
        if (dropped.isEmpty()) return next
        next = next.copy(requeuedOnLinkDrop = state.requeuedOnLinkDrop + dropped.size)
        // Queued only: the next transmit waits for the route that follows the drop (RouteChanged: other links, a new
        // one; or a reachability change), so it never goes into a session that is about to close, and no timer spins.
        for (entry in dropped) {
            next = requeue(next, entry, effects)
            next = next.put(next.entries.getValue(entry.id).copy(held = true, waitsForRoute = true))
        }
        return next
    }

    private fun routeChanged(state: DeliveryState, effects: MutableList<DeliveryEffect>): DeliveryState {
        val woken = state.entries.values.filter { it.waitsForRoute }
        if (woken.isEmpty()) return state
        val next = woken.fold(state) { s, entry -> s.put(entry.copy(held = false, waitsForRoute = false)) }
        return woken.map { it.to }.toSet().fold(next) { s, peer -> settle(s, peer, effects) }
    }

    private fun sessionEstablished(
        state: DeliveryState,
        event: DeliveryEvent.SessionEstablished,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        var next = state
        for (entry in state.entries.values) {
            val unopened = entry.written || (entry.status == DeliveryStatus.Sent && !entry.direct)
            if (entry.to == event.peer && unopened && entry.epoch != event.epoch) next = requeue(next, entry, effects)
            // The new handshake may announce the feature: parked events go with the other entries from here on.
            if (entry.to == event.peer && entry.parked) next = next.put(entry.copy(parked = false))
        }
        return settle(next, event.peer, effects, releaseHeld = true)
    }

    private fun acked(
        state: DeliveryState,
        event: DeliveryEvent.Acked,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        var next = state
        for (id in event.ids) {
            val entry = next.entries[id] ?: continue // a duplicate ack, or an ack for a message we never had
            if (entry.to != event.from) continue
            // Any status: a DELIVERY_ACK before the hop ack means the hop ack was lost (ADR-028).
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.HopAckTimeout(id))
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.AckTimeout(id))
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.Retry(id))
            effects += DeliveryEffect.Persist(id, DeliveryStatus.Delivered, atMs = event.atMs)
            next = next.copy(entries = next.entries - id)
        }
        return settle(next, event.from, effects)
    }

    private fun cancelled(
        state: DeliveryState,
        event: DeliveryEvent.Cancelled,
        effects: MutableList<DeliveryEffect>,
    ): DeliveryState {
        val gone = event.ids.mapNotNull { state.entries[it] }
        if (gone.isEmpty()) return state
        for (entry in gone) {
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.HopAckTimeout(entry.id))
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.AckTimeout(entry.id))
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.Retry(entry.id))
        }
        val next = state.copy(entries = state.entries - gone.map { it.id }.toSet())
        // A written or Sent entry held a window slot: the next entries for that peer may go now.
        return gone.map { it.to }.toSet().fold(next) { s, peer -> settle(s, peer, effects) }
    }

    private fun stopped(state: DeliveryState, effects: MutableList<DeliveryEffect>): DeliveryState {
        state.entries.values
            .filter { it.status == DeliveryStatus.Sending }
            .forEach { effects += DeliveryEffect.Persist(it.id, DeliveryStatus.Queued) }
        effects += DeliveryEffect.Finish
        return state.copy(entries = emptyMap())
    }

    private fun timer(state: DeliveryState, timer: DeliveryTimer, effects: MutableList<DeliveryEffect>): DeliveryState {
        return when (timer) {
            is DeliveryTimer.HopAckTimeout -> {
                val entry = state.entries[timer.id]?.takeIf { it.written } ?: return state
                val counted =
                    state.copy(
                        hopAckTimeouts = state.hopAckTimeouts + 1,
                        // A healthy relay may refuse a packet (its limits): that says nothing about the link.
                        linkAcks = entry.link?.takeIf { entry.direct }?.let(state.linkAcks::timedOut) ?: state.linkAcks,
                    )
                // Over hops the last hop ack comes only from the peer once the packet opened (ADR-028): it may have
                // lost
                // our session.
                effects += DeliveryEffect.Doubt(entry.to)
                var next = requeue(counted, entry, effects)
                next = next.put(next.entries.getValue(entry.id).copy(hopTimeouts = entry.hopTimeouts + 1))
                settle(next, entry.to, effects)
            }
            is DeliveryTimer.AckTimeout -> {
                val entry = state.entries[timer.id]?.takeIf { it.status == DeliveryStatus.Sent } ?: return state
                // Sent → Queued (no end-to-end ack in 30 s). Without a path that says nothing about the peer: it goes
                // when the path is back. With one it waits for its backoff, and its window slot goes to another entry.
                effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
                val queued = entry.copy(status = DeliveryStatus.Queued)
                if (entry.to !in state.reachable) return state.put(queued)
                effects += DeliveryEffect.Doubt(entry.to)
                val timeouts = entry.ackTimeouts + 1
                effects +=
                    DeliveryEffect.StartTimer(
                        DeliveryTimer.Retry(entry.id),
                        DeliveryLimits.retryMs(timeouts, state.relaysTo(entry.to)),
                    )
                settle(state.put(queued.copy(held = true, ackTimeouts = timeouts, overdue = true)), entry.to, effects)
            }
            is DeliveryTimer.Retry -> {
                val entry = state.entries[timer.id] ?: return state
                settle(state.put(entry.copy(held = false)), entry.to, effects)
            }
        }
    }

    /** An attempt the recipient may never open goes back to Queued (ADR-028). */
    private fun requeue(state: DeliveryState, entry: Delivery, effects: MutableList<DeliveryEffect>): DeliveryState {
        effects += DeliveryEffect.CancelTimer(DeliveryTimer.HopAckTimeout(entry.id))
        if (entry.status == DeliveryStatus.Sent)
            effects += DeliveryEffect.CancelTimer(DeliveryTimer.AckTimeout(entry.id))
        effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
        return state.put(
            entry.copy(
                status = DeliveryStatus.Queued,
                link = null,
                links = emptySet(),
                unacked = emptySet(),
                unwritten = emptySet(),
            ),
        )
    }

    /**
     * Brings every entry for [peer] in line with reachability: with a path, Queued becomes Sending and the oldest go
     * out up to the window; without one, Sending that is not written becomes Queued (a written one waits for its hop
     * ack, a link drop or the hop-ack timeout). A held entry (it just failed) waits for its retry timer unless
     * [releaseHeld] (reachability changed), so a NoRoute that races a link loss cannot spin. [releaseHeld] also starts
     * the ack backoff of every entry again. Overdue entries get at most [DeliveryLimits.OVERDUE_WINDOW] slots, those
     * with the fewest attempts first; the others go in enqueue order. Parts of media go after all of them, the same
     * way, within limits of their own.
     */
    private fun settle(
        state: DeliveryState,
        peer: PeerId,
        effects: MutableList<DeliveryEffect>,
        releaseHeld: Boolean = false,
    ): DeliveryState {
        val path = peer in state.reachable
        var next = state
        if (releaseHeld) {
            state.entries.values
                .filter { it.to == peer && it.ackTimeouts > 0 }
                .forEach { next = next.put(it.copy(ackTimeouts = 0)) }
        }
        val entries = next.entries.values
        val inWindow = entries.filter {
            it.to == peer && (it.status == DeliveryStatus.Sent || it.transmitting || it.written)
        }
        var window = inWindow.size
        var parts = inWindow.count { it.part }
        var overdue = inWindow.count { it.overdue && !it.part }
        var overdueParts = inWindow.count { it.overdue && it.part }
        // Overdue entries first, up to their share, the one tried least first: entries that are never acked cannot keep
        // out one the peer would ack. A stable sort, so first attempts keep their order.
        for (entry in entries.sortedWith(SEND_ORDER)) {
            if (entry.to != peer || entry.transmitting || entry.written || entry.status == DeliveryStatus.Sent) continue
            if (entry.parked) continue
            if (!path) {
                if (entry.status == DeliveryStatus.Sending) {
                    effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Queued)
                    next = next.put(entry.copy(status = DeliveryStatus.Queued))
                }
                continue
            }
            if (entry.held && !releaseHeld) continue
            var updated = entry
            if (entry.status == DeliveryStatus.Queued) {
                effects += DeliveryEffect.CancelTimer(DeliveryTimer.Retry(entry.id))
                effects += DeliveryEffect.Persist(entry.id, DeliveryStatus.Sending)
                updated = updated.copy(status = DeliveryStatus.Sending)
            }
            updated = updated.copy(held = false, waitsForRoute = false)
            val room =
                if (entry.part) {
                    parts < DeliveryLimits.PART_WINDOW &&
                        (!entry.overdue || overdueParts < DeliveryLimits.OVERDUE_PART_WINDOW)
                } else {
                    !entry.overdue || overdue < DeliveryLimits.OVERDUE_WINDOW
                }
            if (window < DeliveryLimits.WINDOW && room) {
                effects += DeliveryEffect.Transmit(entry.id, entry.to)
                updated = updated.copy(transmitting = true)
                window++
                if (entry.part) parts++
                if (entry.overdue) if (entry.part) overdueParts++ else overdue++
            }
            next = next.put(updated)
        }
        return next
    }

    private fun DeliveryState.put(entry: Delivery) = copy(entries = entries + (entry.id to entry))

    private fun DeliveryState.relaysTo(peer: PeerId): Int = relays[peer] ?: 0

    private fun DeliveryState.peers(): Set<PeerId> = entries.values.map { it.to }.toSet()

    private companion object {
        val SEND_ORDER = compareBy<Delivery>({ it.part }, { if (it.overdue) it.attempts else Int.MAX_VALUE })
    }
}
