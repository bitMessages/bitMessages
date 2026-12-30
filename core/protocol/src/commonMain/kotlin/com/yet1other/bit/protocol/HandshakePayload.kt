package com.yet1other.bit.protocol

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.mesh.wire.Tlv

/**
 * The payload of handshake messages 2 and 3 (ADR-029): protocol version, the Ed25519 signing key and the bind signature
 * over the handshake hash, and the optional CAPABILITIES ([PeerCapabilities]; omitted when [PeerCapabilities.NONE], as
 * M2 builds do).
 */
internal class HandshakePayload(
    val protocolVersion: Int,
    val signingKey: ByteArray,
    val bindSignature: ByteArray,
    val capabilities: PeerCapabilities = PeerCapabilities.NONE,
) {

    fun encode(): ByteArray =
        Tlv.Writer()
            .put(VERSION, byteArrayOf(protocolVersion.toByte()))
            .put(SIGNING_KEY, signingKey)
            .put(BIND_SIGNATURE, bindSignature)
            .apply { if (capabilities != PeerCapabilities.NONE) put(CAPABILITIES, capabilities.encode()) }
            .toByteArray()

    companion object {
        private const val VERSION = 0x81
        private const val SIGNING_KEY = 0x82
        private const val BIND_SIGNATURE = 0x83
        private const val CAPABILITIES = 0x04
        private val LIMITS =
            mapOf(
                VERSION to 1,
                SIGNING_KEY to KeyPair.KEY_SIZE,
                BIND_SIGNATURE to Ed25519.SIGNATURE_SIZE,
                CAPABILITIES to 64,
            )

        fun decode(bytes: ByteArray): HandshakePayload? {
            val fields = (Tlv.decode(bytes, LIMITS) as? Decoded.Ok)?.value ?: return null
            val version = fields[VERSION]?.takeIf { it.size == 1 } ?: return null
            val key = fields[SIGNING_KEY]?.takeIf { it.size == KeyPair.KEY_SIZE } ?: return null
            val signature = fields[BIND_SIGNATURE]?.takeIf { it.size == Ed25519.SIGNATURE_SIZE } ?: return null
            return HandshakePayload(
                version[0].toInt() and 0xFF,
                key,
                signature,
                PeerCapabilities.decode(fields[CAPABILITIES]),
            )
        }
    }
}
