package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.TrafficClass

/** Queue bounds and liveness windows (architecture §8.1, §8.5). */
data class LinkLimits(
    val controlQueue: Int = 16,
    val meshQueue: Int = 64,
    /**
     * Mesh frames of other phones that we relay ([TrafficClass.Relay]); at most 64 KiB, since a packet is at most 1
     * KiB.
     */
    val relayQueue: Int = 64,
    /** Our own packets for peers that are not the neighbor ([TrafficClass.Flooded]). */
    val floodedQueue: Int = 64,
    /**
     * Our large packets ([LinkManager.sendWhole]), whole. Five parts of a voice note are 40 kB: more than a GATT link
     * writes in the second after which a refused one is tried again, and few enough to leave texts room in the delivery
     * window (16).
     */
    val largeQueue: Int = 5,
    /** Other phones' fragments of large packets ([TrafficClass.RelayedParts]). */
    val relayedPartsQueue: Int = 128,
    /** Bulk frames that wait for credit or for the air ([LinkManager.sendBulk]). */
    val bulkQueue: Int = 4,
    val keepAliveAfterMs: Long = 20_000,
    /** A frame from the neighbor after this much real time without a write of ours gets a LINK_KEEPALIVE back. */
    val answerAfterMs: Long = 10_000,
    val silentAfterMs: Long = 45_000,
    /** The silence window while a written frame waits for its hop ack, from the end of that write (§8.1). */
    val ackSilentAfterMs: Long = 10_000,
    /**
     * A closing link hangs up at the latest this long after the close was asked for, whatever is still queued or being
     * written.
     */
    val drainMs: Long = 2_000,
    /** The end of [drainMs] that is kept for the LINK_CLOSE. */
    val goodbyeMs: Long = 500,
)
