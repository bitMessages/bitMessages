package com.yet1other.bit.mesh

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
