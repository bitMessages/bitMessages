package com.yet1other.bit.messaging.block

import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId

/**
 * Nothing of this phone goes to a blocked peer, as if there were no session: no ack, read mark or typing either. The
 * session itself stays.
 */
internal class SessionPastBlocks(private val session: SessionLayer, private val blocks: Blocks) :
    SessionLayer by session {
    override suspend fun send(peer: PeerId, inner: ByteArray): SessionSendResult =
        if (peer in blocks) SessionSendResult.NoSession else session.send(peer, inner)

    override suspend fun sendBound(to: PeerId, inner: ByteArray): SessionSendResult =
        if (to in blocks) SessionSendResult.NoSession else session.sendBound(to, inner)
}
