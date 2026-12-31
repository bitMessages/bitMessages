package com.yet1other.bit.protocol

/**
 * Who a handshake packet comes from, as far as we can tell: the sender field is not authenticated (ADR-030). Each has
 * limits of its own, so a flood in one cannot use up the others.
 */
internal enum class HandshakeRoute {
    /** Straight over the sender's own Ready link: nobody further away can send here. */
    Direct,

    /** Relayed, in the name of a peer with a session or that the user wrote to. */
    Known,

    /** Relayed, in any other name. */
    Stranger,
}
