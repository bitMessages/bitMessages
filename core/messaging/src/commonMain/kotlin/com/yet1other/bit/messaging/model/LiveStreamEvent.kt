package com.yet1other.bit.messaging.model

import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.transport.PeerId

sealed interface LiveStreamEvent {
    /**
     * Peers in the area now. A peer enters with its first verified announce or text while it has a Ready link, and
     * leaves 10 s after its last Ready link closed, or at once when the runtime stops. A link back within that keeps it
     * counted, with no event and before any new announce. So 0 follows the loss of the last link by 10 s, and
     * [LiveStream.broadcast] can already fail. [stopped]: the peer that is not counted any more because this phone's
     * own mesh stopped, not because it went away.
     */
    data class AreaChanged(val inArea: Int, val stopped: PeerId? = null) : LiveStreamEvent

    /** The first announce of [sender] since it was out of the area, after the [AreaChanged] that counts it. */
    class Joined(val sender: LiveSender) : LiveStreamEvent

    /**
     * A LIVE_MESSAGE, after the [AreaChanged] that counts its sender. Except when the sender has no Ready link any more
     * (its packet waited while the link closed) or is not a neighbor: then the sender may not be counted. [sentAtMs] is
     * the signed send time, by the sender's clock.
     */
    class Message(
        val sender: LiveSender,
        val messageId: ByteArray,
        val text: String,
        val replyTo: ByteArray?,
        val sentAtMs: Long,
    ) : LiveStreamEvent
}
