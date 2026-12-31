package com.yet1other.bit.protocol

/** Session counters of architecture §9.3 (no identifiers). */
data class SessionCounters(
    /** Message 1 written (this side initiated). */
    val handshakesStarted: Long = 0,
    val handshakesCompleted: Long = 0,
    val handshakeFailures: Long = 0,
    val identityBindFailures: Long = 0,
    val replays: Long = 0,
    val openFailures: Long = 0,
    /** Handshake packets dropped because their claimed sender, or all senders, cost too much work or memory. */
    val handshakesLimited: Long = 0,
    // What a full queue did not take ([SessionManager] says what happens then).
    /** Packets that came while the session owner was behind: not opened, not hop-acked. */
    val packetsDropped: Long = 0,
    /** Sends answered with Backpressure for the same reason. */
    val sendsRefused: Long = 0,
    /** Opened payloads that the inbox had no room for: not hop-acked, so the sender sends them again. */
    val payloadsRefused: Long = 0,
    val doubtsDropped: Long = 0,
    /** New sessions never told to [SessionLayer.peers]. */
    val peersDropped: Long = 0,
    /**
     * LINK_BINDs that bound their link, and those that bound nothing: relayed, malformed, of an old session or with
     * another nonce.
     */
    val linksBound: Long = 0,
    val bindsRefused: Long = 0,
)
