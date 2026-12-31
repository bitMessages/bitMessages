package com.yet1other.bit.messaging.runtime

import com.yet1other.bit.mesh.MeshCounters
import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.messaging.file.model.TransferCounters
import com.yet1other.bit.messaging.group.model.GroupCounters
import com.yet1other.bit.messaging.inbox.InboxCounters
import com.yet1other.bit.protocol.SessionCounters

/** A snapshot of the counters for logs and the device tests (no identifiers, architecture §9.2). */
data class Diagnostics(
    val mesh: MeshCounters = MeshCounters(),
    val sessions: SessionCounters = SessionCounters(),
    val inbox: InboxCounters = InboxCounters(),
    val linkUnexpectedEvents: Long = 0,
    val deliveryUnexpectedEvents: Long = 0,
    val requeuedOnLinkDrop: Long = 0,
    val hopAckTimeouts: Long = 0,
    /**
     * ADR-031 item 3 (data for N of check C, M3): hop-ack timeouts on a link from which no hop ack has arrived.
     * [noHopAckTimeoutsOpen]: the highest count among the links not yet ended; [noHopAckTimeoutsMax]: the highest of
     * any link since the start; [noHopAckLinksEnded]: links that ended with at least one and no hop ack.
     */
    val noHopAckTimeoutsOpen: Long = 0,
    val noHopAckTimeoutsMax: Long = 0,
    val noHopAckLinksEnded: Long = 0,
    /**
     * Hop-ack timeouts in a row since a link's last hop ack (a link that worked and then stopped): the highest among
     * the links not yet ended, and the highest since the start.
     */
    val hopAckTimeoutsInARowOpen: Long = 0,
    val hopAckTimeoutsInARowMax: Long = 0,
    /**
     * Write to hop ack, every hop-acked packet: the maximum (ms) and counts under 1 s, 1-5 s, 5-10 s, 10 s and over.
     */
    val hopAckLatencyMaxMs: Long = 0,
    val hopAckLatencyUnder1s: Long = 0,
    val hopAckLatency1to5s: Long = 0,
    val hopAckLatency5to10s: Long = 0,
    val hopAckLatencyOver10s: Long = 0,
    /**
     * Hop-acked or waiting packets the buckets miss (an evicted write time, or a hop ack collected before its write).
     */
    val hopAckLatencyUnmeasured: Long = 0,
    val openDeliveries: Int = 0,
    /** Live texts dropped because the app's collector was too far behind ([LiveStream.events]). */
    val liveTextsDropped: Long = 0,
    /** Announces not sent because their sequence could not be stored or none is left: nobody sees us join. */
    val announcesFailed: Long = 0,
    /** Announces not looked at for the `peer` rows, and writes to those that failed (ADR-055 §7). */
    val peerAnnouncesDropped: Long = 0,
    val peerWritesFailed: Long = 0,
    /** The chunks of files (ADR-049): what was dropped, and frames beyond what the neighbor was granted. */
    val files: TransferCounters = TransferCounters(),
    val bulkFramesOverCredit: Long = 0,
    /**
     * Requests to verify from a neighbor over its share
     * ([com.yet1other.bit.messaging.verify.VerifyReducer.MAX_QUESTIONS]).
     */
    val verifyRequestsLimited: Long = 0,
    /** Requests and replies to verify that a full mailbox lost; the phone that scans asks again. */
    val verifyEventsDropped: Long = 0,
    /** The groups, over every run of this process. */
    val groups: GroupCounters = GroupCounters(),
    val timeline: List<Timeline.Entry> = emptyList(),
)
