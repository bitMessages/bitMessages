package com.yet1other.bit.crypto

sealed interface HandshakeStep {
    /** [result] is set once the handshake is complete (after message 3). */
    class Write(val message: ByteArray, val result: HandshakeResult?) : HandshakeStep

    class Read(val payload: ByteArray, val hashBeforePayload: ByteArray, val result: HandshakeResult?) : HandshakeStep

    data class Failed(val reason: HandshakeFailure) : HandshakeStep
}
