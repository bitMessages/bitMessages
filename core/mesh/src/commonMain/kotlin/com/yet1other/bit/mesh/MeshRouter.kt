package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Packet codec, dedup, fragments, relay of directed packets and of signed broadcasts (architecture §2.2, ADR-020).
 * Knows nothing about Noise or the database.
 */
interface MeshRouter : GroupPackets {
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

    /** Peers with a Ready link, by their LINK_HELLO hint (unauthenticated; the `PeerDirectory` of M3 replaces it). */
    val neighbors: StateFlow<Set<PeerId>>

    /** The Ready link to each neighbor. A new [LinkId] for a peer means a new link (ADR-029 resets its session). */
    val neighborLinks: StateFlow<Map<PeerId, LinkId>>

    val counters: StateFlow<MeshCounters>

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

/** ADR-033 timing, in one place. Messaging reads [ANNOUNCE_INTERVAL_MS] for its schedule. */
object AnnounceTiming {
    /**
     * Our ANNOUNCE on every Ready link this often (§5; §8.6 "Normal, foreground"; phase 3 profiles replace it here).
     */
    const val ANNOUNCE_INTERVAL_MS = 15_000L

    /** A LIVE_MESSAGE from an unknown signer waits this long for its sender's announce (§6). */
    const val UNKNOWN_SIGNER_HOLD_MS = 5_000L
    const val MAX_HELD = 64
    const val MAX_HELD_PER_SENDER = 8

    /** At most one answer to ANNOUNCE_REQUEST per link this often (§7). */
    const val ANSWER_SPACING_MS = 2_000L
}

sealed interface BroadcastResult {
    /** Queued on [links] (every Ready link whose queue took it) as the one packet [packetId]. */
    data class Sent(val packetId: PacketId, val links: List<LinkId>) : BroadcastResult

    /** No Ready link: nobody nearby to hear it. */
    data object NoNeighbors : BroadcastResult

    /** Every Ready link's broadcast queue was full. */
    data object Backpressure : BroadcastResult
}

data class ReceivedPacket(
    val type: PacketType,
    val sender: PeerId,
    val packetId: PacketId,
    /** 0 = came straight from the sender (nearby). */
    val hops: Int,
    val ingress: LinkId,
    val payload: ByteArray,
    val sentAtEpochMs: Long,
    /** The packet id of every packet that carried it (its fragments; itself when not fragmented). */
    val parts: List<PacketId> = listOf(packetId),
)

/** A verified broadcast (see [MeshRouter.broadcasts]). */
sealed interface ReceivedBroadcast {
    val sender: PeerId
    val packetId: PacketId

    /**
     * The hop count as received. Not authenticated: `ttl` is outside the signature (relays change it, ADR-032), so any
     * phone in range can present a packet with any hop count, and a relay could raise the initial TTL. 0 means "nearby"
     * only as a hint, never as a security signal (not for verification, not for trust).
     */
    val hops: Int
    val ingress: LinkId
    val sentAtEpochMs: Long

    /** [announce]'s keys name [sender] and its signing key signed the packet. */
    data class AnnounceReceived(
        override val sender: PeerId,
        override val packetId: PacketId,
        override val hops: Int,
        override val ingress: LinkId,
        override val sentAtEpochMs: Long,
        val announce: Announce,
    ) : ReceivedBroadcast

    /** Signed by the signing key of [author], the latest ANNOUNCE this router verified from [sender]. */
    data class LiveReceived(
        override val sender: PeerId,
        override val packetId: PacketId,
        override val hops: Int,
        override val ingress: LinkId,
        override val sentAtEpochMs: Long,
        val message: LiveMessage,
        val author: Announce,
    ) : ReceivedBroadcast
}

sealed interface MeshSendResult {
    /**
     * Queued on [link] toward the peer. [packetIds]: every packet of this attempt (one unless fragmented); the attempt
     * is hop-acked when all of them are (ADR-028). [links]: every link that took the whole attempt, [link] first; one
     * when the peer has a bound link ([MeshRouter.setBound]). The hop ack of a relay has epoch 0.
     */
    data class Sent(val packetIds: List<PacketId>, val link: LinkId, val links: List<LinkId> = listOf(link)) :
        MeshSendResult

    /** No Ready link at all. Sent does not mean that a route to the peer exists: only its session knows. */
    data object NoRoute : MeshSendResult

    data object Backpressure : MeshSendResult
}

/** The mesh counters of architecture §9.3 that M1 and M3 phase 1 have. */
data class MeshCounters(
    /** Directed packets for us and verified broadcasts, after dedup. */
    val packetsIn: Long = 0,
    /** Frames queued: a broadcast counts once per link. */
    val packetsOut: Long = 0,
    /** Duplicate directed packets. */
    val dedupDrops: Long = 0,
    /** Duplicate broadcasts (`(sender, packetId)` seen in the last 30 min), and our own broadcasts coming back. */
    val broadcastDedupDrops: Long = 0,
    /**
     * Broadcasts from senders not in range refused because the shared pool of the broadcast seen-set is full or their
     * sender used its budget (1 024 per 30 min): a flood, never a replay (review 1.2, finding 1).
     */
    val broadcastBudgetDrops: Long = 0,
    /**
     * The same for senders in range (a Ready link, or a peer the user knows), who have their own pool (review 1.2, R2).
     * Above zero only if a neighbour itself floods past its 1 024 budget, or 16 senders in range at the same time fill
     * their pool: the entries of a sender whose link went move to the shared pool (review 1.2, S2).
     */
    val broadcastBudgetDropsInRange: Long = 0,
    /**
     * Broadcasts refused because the whole broadcast seen-set is at its hard cap (65 536, review 1.2, T1), in either
     * pool. Above zero means about 48 short links with throwaway hints within 30 min: memory stays bounded, and every
     * broadcast waits until entries expire. Counted instead of the two budget counters.
     */
    val broadcastSetFullDrops: Long = 0,
    /**
     * Senders evicted whole from the broadcast seen-set to make room (newest first-seen first, never a known peer).
     * Above zero means a pool or the set was full: a flood, or limits too tight for real traffic.
     */
    val broadcastSendersEvicted: Long = 0,
    /**
     * Broadcasts refused because their sender was evicted within 30 min and they are stamped no later than the last
     * packet we had from it: a replay of an evicted entry, or a stale copy.
     */
    val evictedReplayDrops: Long = 0,
    /**
     * `bad_signature_drops`: a broadcast that is unsigned, whose signature fails, or an ANNOUNCE whose keys do not name
     * its sender (ADR-011, ADR-018).
     */
    val badSignatureDrops: Long = 0,
    /** GROUP_MESSAGEs whose collector was too far behind. They were relayed; a repeat or a sync brings them again. */
    val groupPacketsDropped: Long = 0,
    /**
     * `stale_announce_drops`: a verified ANNOUNCE with a lower sequence than the one kept for its sender (ADR-033 §2).
     */
    val staleAnnounceDrops: Long = 0,
    /**
     * `unknown_signer_drops`: a LIVE_MESSAGE whose sender's announce was not accepted within the 5 s hold, or that
     * found the hold full (ADR-033 §6), or a router with no verifier or gate.
     */
    val unknownSignerDrops: Long = 0,
    /** ANNOUNCE_REQUESTs we sent for held live messages (ADR-033 §6). */
    val announceRequestsSent: Long = 0,
    /** ANNOUNCE_REQUESTs we answered: with our announce, or with the one we keep for that peer (ADR-033 §7). */
    val announceRequestsAnswered: Long = 0,
    val versionDrops: Long = 0,
    val clockSkewDrops: Long = 0,
    /** Bad header or payload, a signed payload that does not decode, or a broadcast-only type with a recipient. */
    val malformedDrops: Long = 0,
    /** A broadcast of a type this phone does not take. Not relayed: its signature was not checked. */
    val notForMeDrops: Long = 0,
    val fragmentTimeouts: Long = 0,
    val hopAcksSent: Long = 0,
    val hopAcksReceived: Long = 0,
    /** Directed packets of other phones we forwarded (§5.7), and the frames that took, one per link. */
    val relayedPackets: Long = 0,
    val relayedFrames: Long = 0,
    /** Forwards sent again because no neighbor hop-acked them, and forwards given up after the last resend. */
    val relayResends: Long = 0,
    val relayUnacked: Long = 0,
    /** Directed packets for others not forwarded: seen before, or our own coming back. */
    val relayDuplicateDrops: Long = 0,
    /** The same: the hop limit; no other Ready link; a FILE_CHUNK (ADR-023); every queue full. */
    val relayTtlDrops: Long = 0,
    val relayNoRouteDrops: Long = 0,
    val relayFileDrops: Long = 0,
    val relayQueueDrops: Long = 0,
    /** The same: the neighbor, or the sender behind that neighbor, is over its [RelayLimits] share. */
    val relayNeighborLimitDrops: Long = 0,
    val relaySenderLimitDrops: Long = 0,
    /** Broadcasts of other phones we forwarded, and the frames that took, one per link. */
    val relayedBroadcasts: Long = 0,
    val relayedBroadcastFrames: Long = 0,
    /** Frames saved: the target has the packet another way ([BroadcastRelay]). */
    val broadcastSuppressedFrames: Long = 0,
    /**
     * Broadcasts taken but not forwarded for their first copy: the hop limit; over the share of the neighbor or the
     * sender ([RelayLimits]). A later copy from another neighbor may still go on, and then counts as relayed too.
     */
    val broadcastTtlDrops: Long = 0,
    val broadcastNeighborLimitDrops: Long = 0,
    val broadcastSenderLimitDrops: Long = 0,
    /** Frames of broadcasts refused: their part of the link's queue is full. */
    val broadcastQueueDrops: Long = 0,
    /**
     * Our own packets for peers that are not neighbors refused as Backpressure: over our share
     * ([RelayLimits.ownOther]).
     */
    val ownFloodLimitDrops: Long = 0,
)

/**
 * One router per runtime run, for the identity the vault returned. The `scope` of both methods must run one coroutine
 * at a time (a serial dispatcher such as `limitedParallelism(1)`): the router's state is plain maps that only that
 * serialisation protects (see `DefaultMeshRouter`; review 1.2, R6).
 */
interface MeshRouterFactory {
    /** A router without signing: it cannot [MeshRouter.broadcast] and delivers no broadcast (M1, M2). */
    fun create(self: PeerId, links: LinkManager, scope: CoroutineScope): MeshRouter

    /**
     * A router that signs its broadcasts with [signer] (its `self` is [PacketSigner.self]) and delivers only broadcasts
     * that [verifier] checks and whose announce [gate] accepted (M3).
     */
    fun createSigned(
        signer: PacketSigner,
        verifier: PacketVerifier,
        gate: AnnounceGate,
        links: LinkManager,
        scope: CoroutineScope,
    ): MeshRouter
}
