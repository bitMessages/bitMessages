package com.yet1other.bit.data.live

import com.yet1other.bit.transport.PeerId

/** What the mesh reports, in arrival order. */
sealed interface LiveEvent {
    /**
     * Other phones in the area now (phase 1: direct Ready links whose peer announced). [stopped]: the peer not counted
     * any more because this phone's own mesh stopped; it did not go away.
     */
    data class AreaChanged(val inArea: Int, val stopped: PeerId? = null) : LiveEvent

    /** A packet from a peer. */
    sealed interface Received : LiveEvent {
        val sender: LiveSender
    }

    /** A LIVE_MESSAGE: [messageId] (16 B), text (≤ 500 B UTF-8), [replyTo] (16 B or null), the signed send time. */
    class Message(
        override val sender: LiveSender,
        val messageId: ByteArray,
        val text: String,
        val replyTo: ByteArray?,
        val sentAtMs: Long,
    ) : Received

    /** The first announce from [sender] after they were out of the area ("Alex joined the area"). */
    class Joined(override val sender: LiveSender) : Received
}
