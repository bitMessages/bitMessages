package com.yet1other.bit.mesh

/**
 * What this phone spends on other phones' packets (tune). None of these times depends on how often phones scan: they
 * run on links that are Ready. A route that comes back only after a scan gap is left to the end-to-end retry.
 */
data class RelayLimits(
    /** New packets one neighbor may hand us to relay, whoever sent them: about what one GATT link carries. */
    val perNeighbor: Rate = Rate(perSecond = 20, burst = 120),
    /**
     * The same per sender and neighbor. Per neighbor, because the sender of a directed packet is not authenticated: a
     * neighbor that writes another phone's `PeerId` must not use up that phone's share on its own link.
     */
    val perSender: Rate = Rate(perSecond = 8, burst = 64),
    /**
     * Our own packets for peers that are not neighbors, which go on every link: handshakes (answers to a forged message
     * 1 included) and the rest apart, so the one cannot use up the other. Together below [perSender], so the next relay
     * takes them. A fragmented packet is taken whole.
     */
    val ownHandshakes: Rate = Rate(perSecond = 2, burst = 16),
    val ownOther: Rate = Rate(perSecond = 6, burst = 48),
    /** Sender shares remembered; past it the least recently used one starts full again. */
    val maxSenders: Int = 512,
    /** Forwards that wait for a hop ack; past it a packet is forwarded once, with no resend. */
    val maxPending: Int = 256,
    /** The same for the packets of one neighbor, so that eight of them always find a place. */
    val maxPendingPerNeighbor: Int = 32,
    /**
     * Fragments of large packets that wait on one link: the link's own bound
     * ([com.yet1other.bit.transport.link.LinkLimits.relayedPartsQueue]). Divided among the neighbors they come from.
     */
    val partsQueue: Int = 128,
    /** A forward without a hop ack goes out again this long after its write, as our own packets do (ADR-028). */
    val ackTimeoutMs: Long = 5_000,
    val resends: Int = 2,
    /**
     * Broadcasts of other phones (announces, live texts) that one neighbor may hand us first, and that one sender may
     * have us relay. Apart from the shares of directed packets, so a crowd's announces do not use those up. The sender
     * is proven by the signature here, so its share holds for all neighbors together.
     */
    val broadcastsPerNeighbor: Rate = Rate(perSecond = 10, burst = 60),
    val broadcastsPerSender: Rate = Rate(perSecond = 2, burst = 16),
) {
    data class Rate(val perSecond: Int, val burst: Int)

    companion object {
        /** Of our own share for far peers, what a large packet leaves for texts, acks and read marks. */
        const val KEPT_FOR_SMALL = 4
    }
}
