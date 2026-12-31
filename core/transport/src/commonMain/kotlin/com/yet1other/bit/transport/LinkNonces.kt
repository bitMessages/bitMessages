package com.yet1other.bit.transport

import com.yet1other.bit.transport.frame.ControlFrame

/**
 * [sent]: the nonce of our last LINK_HELLO on this link; [received]: the neighbor's. 16 B each, in the clear on the
 * air, new for every link. The neighbor has the same two the other way round (LINK_BIND, ADR-013).
 */
class LinkNonces(sent: ByteArray, received: ByteArray) {
    private val ours = sent.copyOf()
    private val theirs = received.copyOf()

    init {
        require(ours.size == ControlFrame.NONCE_SIZE && theirs.size == ControlFrame.NONCE_SIZE) {
            "link nonces are 16 bytes"
        }
    }

    /** A copy, as [received] is: the holders of a [LinkInfo] share one object. */
    val sent: ByteArray
        get() = ours.copyOf()

    val received: ByteArray
        get() = theirs.copyOf()

    override fun equals(other: Any?) =
        other is LinkNonces && ours.contentEquals(other.ours) && theirs.contentEquals(other.theirs)

    override fun hashCode() = ours.contentHashCode() * 31 + theirs.contentHashCode()

    override fun toString() = "LinkNonces"
}
