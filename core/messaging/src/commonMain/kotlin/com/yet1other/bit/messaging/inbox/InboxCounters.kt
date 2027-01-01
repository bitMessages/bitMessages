package com.yet1other.bit.messaging.inbox

/** Receiver counters of architecture §9.3 (delivery part). */
data class InboxCounters(
    val messagesReceived: Long = 0,
    val duplicateMessagesReceived: Long = 0,
    val acksSent: Long = 0,
    val acksReceived: Long = 0,
    val malformedPayloads: Long = 0,
    /** Times the owed acks went out again because a link that carried one without a hop ack was gone. */
    val acksResentOnLinkDrop: Long = 0,
    /** Acks and READs sent again because no hop ack of the session came within the end-to-end timeout. */
    val acksResentUnconfirmed: Long = 0,
    /** Acks and READs counted as done after those resends (ADR-030 amendment 2, item 8); the sender recovers. */
    val acksGivenUp: Long = 0,
    /**
     * Tries to send an ack or READ that the session layer refused, by reason; one may count more than once. NoRoute and
     * NoSession follow every ordinary loss of the last link to a peer; Backpressure (a full link queue) does not.
     */
    val acksNotSentBackpressure: Long = 0,
    val acksNotSentNoRoute: Long = 0,
    val acksNotSentNoSession: Long = 0,
    /** Read marks sent riding on a DELIVERY_ACK, and as a READ packet of their own. */
    val readMarksOnAcks: Long = 0,
    val readsSent: Long = 0,
    val readMarksReceived: Long = 0,
    /**
     * Reaction sets that came before the message they react to: held for [Inbox.EARLY_REACTION_HOLD_MS], then applied
     * when it came, or dropped (time out, or more than [Inbox.MAX_EARLY_REACTIONS] held).
     */
    val earlyReactionsHeld: Long = 0,
    val earlyReactionsApplied: Long = 0,
    val earlyReactionsDropped: Long = 0,
    /** Entries of peers' reaction sets this build does not know as emoji: left out, the rest applied and acked. */
    val unknownReactionsSkipped: Long = 0,
    /**
     * Peers' edits that changed a text, and those that did not: an older version, or no text of that peer here (any
     * more).
     */
    val editsApplied: Long = 0,
    val editsIgnored: Long = 0,
    /**
     * Parts of peers' voice notes stored, copies and unfit ones left out, and parts that came before their message (not
     * acked).
     */
    val partsStored: Long = 0,
    val partsIgnored: Long = 0,
    val partsBeforeTheirMessage: Long = 0,
    /**
     * Voice notes made whole by their last part, and those whose parts did not match their size and SHA-256 (dropped).
     */
    val mediaCompleted: Long = 0,
    val mediaBroken: Long = 0,
    /** Parts of a broken note, mostly after its 72 h wait: not stored, not acked. */
    val partsLate: Long = 0,
    /** Parts of photos that came while this phone had too little free space: not stored, not acked. */
    val partsWithoutSpace: Long = 0,
    /**
     * What peers said about files, and what of it changed nothing: an old one, another offer, a file that is gone or
     * whole.
     */
    val fileEventsApplied: Long = 0,
    val fileEventsIgnored: Long = 0,
    /**
     * Payloads the database did not take: nothing of them is stored and they are not acked, so the sender sends them
     * again.
     */
    val payloadsNotStored: Long = 0,
    /** Every database call that failed here, those payloads and tries again included. Nothing else counts as one. */
    val databaseFailures: Long = 0,
    /** Payloads of blocked peers (ADR-060): not stored, not acked. */
    val payloadsOfBlocked: Long = 0,
    /** VERIFY payloads dropped because they did not come over the peer's own proven link. */
    val verifyNotNear: Long = 0,
    /** Payloads of calls dropped for the same reason. */
    val callsNotNear: Long = 0,
)
