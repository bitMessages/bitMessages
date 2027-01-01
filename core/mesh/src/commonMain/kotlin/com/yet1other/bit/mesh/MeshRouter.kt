package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.live.LivePackets
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Packet codec, dedup, fragments, relay of directed packets and of signed broadcasts (architecture §2.2, ADR-020).
 * Knows nothing about Noise or the database.
 */
interface MeshRouter : GroupPackets, SpeechPackets {
    /**
     * After dedup, the clock-skew check and reassembly; only directed packets for this phone. Never a broadcast-only
     * type (§5.5): those come only through [broadcasts], verified.
     */
    val received: Flow<ReceivedPacket>

    /**
     * Signed broadcasts for everyone (ANNOUNCE, LIVE_MESSAGE; for GROUP_MESSAGE see [groupPackets]) that passed the
     * checks: version, the 15 min clock window, dedup by `(sender, packetId)`, the signature, and for ANNOUNCE its keys
     * naming its sender. A LIVE_MESSAGE is taken only from a sender whose ANNOUNCE this router verified before.
     */
    val broadcasts: Flow<ReceivedBroadcast>

    /** The Live call: signed sound for everyone (LIVE_VOICE). The default, for test doubles, has none. */
    val live: LivePackets
        get() = LivePackets.None

    /** Peers with a Ready link, by their LINK_HELLO hint (unauthenticated; the `PeerDirectory` of M3 replaces it). */
    val neighbors: StateFlow<Set<PeerId>>

    /** The Ready link to each neighbor. A new [LinkId] for a peer means a new link (ADR-029 resets its session). */
    val neighborLinks: StateFlow<Map<PeerId, LinkId>>

    val counters: StateFlow<MeshCounters>

    /**
     * When the last frame was dropped because its time is more than 15 min from our clock, on the monotonic clock of
     * the router; null while none was. It names no peer, and the frame was not verified. The default, for test doubles
     * of other modules, never drops.
     */
    val lastClockDropMs: StateFlow<Long?>
        get() = MutableStateFlow(null)

    /** Hop acks from neighbors (ADR-028), by packet id. */
    val hopAcks: Flow<HopAck>

    /** Packet ids whose frame left our link queue (the hop-ack timer starts then, ADR-028). */
    val written: Flow<Long>

    /**
     * The session layer opened [packet] (addressed to us) in the session with [epoch]: hop-ack it and every fragment
     * that carried it (ADR-028). Packets for us are never acked before this.
     */
    fun ackOpened(packet: ReceivedPacket, epoch: Int)

    /**
     * The Ready link that each peer proved to be at the other end of (ADR-013), all of them at every change. Only over
     * such a link a directed packet, ours or a relayed one, goes to a neighbor alone (ADR-064). Any thread. The session
     * layer sets it. The default, for test doubles of other modules, does nothing.
     */
    fun setBound(links: Map<PeerId, LinkId>) = Unit

    /**
     * Directed send: on the bound link of [to] alone ([setBound]), otherwise on every Ready link, for the neighbors to
     * relay, with the link that names [to] first. Fragments when the packet would exceed 1 024 B. Never suspends.
     */
    fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean = false): MeshSendResult

    /**
     * [sendDirected] on [via] only, when it is not null: every fragment too, also when [to] is not that link's neighbor
     * (then as a packet for the neighbor to relay: no 10 s hop-ack watch, ADR-036, and our share for peers that are not
     * neighbors). NoRoute when [via] is not Ready; never another link. For the answer to a handshake, on the link the
     * request came in on.
     *
     * The default, for test doubles of other modules, ignores [via]; [DefaultMeshRouter] implements it.
     */
    fun sendDirected(
        to: PeerId,
        type: PacketType,
        payload: ByteArray,
        padded: Boolean = false,
        via: LinkId?,
    ): MeshSendResult = sendDirected(to, type, payload, padded)

    /**
     * Signs [payload] with the router's [PacketSigner] and queues it once on every Ready link, initial TTL 7
     * (architecture §5.5, §5.7). Never suspends. No hop ack, no retry: a broadcast is fire and forget (ADR-011: never
     * in the Outbox). Throws [IllegalStateException] on a router made without a signer (a wiring error).
     */
    fun broadcast(payload: SignedBroadcast): BroadcastResult

    /**
     * Our current ANNOUNCE (ADR-033 §5, §7): what [announceOn] sends and what answers an ANNOUNCE_REQUEST for our
     * `PeerId`. [broadcast] of an [Announce] sets it too. Messaging owns the schedule and the persisted sequence:
     * [announceOn] each new Ready link at once, and [broadcast] every [AnnounceTiming.ANNOUNCE_INTERVAL_MS]. Its keys
     * must be ours.
     */
    fun setAnnounce(announce: Announce)

    /**
     * Sends the current announce on [link] only (a new Ready link, ADR-033 §5). NoNeighbors if the link is not Ready.
     * Throws [IllegalStateException] before [setAnnounce].
     */
    fun announceOn(link: LinkId): BroadcastResult
}
