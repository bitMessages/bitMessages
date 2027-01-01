package com.yet1other.bit.mesh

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
    /** Sound of a call that did not come from the phone itself over its proved link, or is not shaped like one. */
    val talkFrameDrops: Long = 0,
    /** Sound of a Live talk that we asked for; and the rest: not asked for, heard before, wrongly signed, too much. */
    val liveSounds: Long = 0,
    val liveSoundDrops: Long = 0,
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
