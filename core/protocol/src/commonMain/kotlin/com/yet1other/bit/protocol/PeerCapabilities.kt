package com.yet1other.bit.protocol

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.wire.Tlv

/**
 * What a peer's app understands beyond M2 (ADR draft 2026-12-11, chat extensions): the value of the handshake
 * payload's CAPABILITIES TLV (0x04), itself a TLV. Field 0x01 chatFeatures is a bitmask of [REACTIONS], [DELETE],
 * [TYPING], [READ] and [VOICE]; bit 4 (0x10) is held for live talk (ADR-047). An M2 build sends no CAPABILITIES and ignores ours, so it reads as [NONE]: nothing new is
 * sent to it. Unknown optional fields are skipped and unknown bits ignored, so later builds can add more.
 */
data class PeerCapabilities(val chatFeatures: Int) {

    fun has(feature: Int): Boolean = chatFeatures and feature == feature

    fun encode(): ByteArray = Tlv.Writer().put(CHAT_FEATURES, byteArrayOf(chatFeatures.toByte())).toByteArray()

    companion object {
        const val REACTIONS = 0x01
        const val DELETE = 0x02
        const val TYPING = 0x04
        const val READ = 0x08

        /**
         * Voice notes in parts, MEDIA_MESSAGE and MEDIA_PART (draft ADR-040 amendment 1). Bit 5. Not in [SUPPORTED] until the
         * receiving side stores and plays them: a peer is sent only what this build announces it can handle.
         */
        const val VOICE = 0x20

        /** An M2 peer, or one whose CAPABILITIES do not parse. */
        val NONE = PeerCapabilities(0)

        /** What this build sends: only the features it can handle end to end. */
        val SUPPORTED = PeerCapabilities(REACTIONS or DELETE or TYPING or READ)

        private const val CHAT_FEATURES = 0x01
        private val LIMITS = mapOf(CHAT_FEATURES to 1)

        /** Null bytes (no CAPABILITIES TLV) and anything malformed read as [NONE]: a peer is never cut off for it. */
        fun decode(bytes: ByteArray?): PeerCapabilities {
            if (bytes == null) return NONE
            val fields = (Tlv.decode(bytes, LIMITS) as? Decoded.Ok)?.value ?: return NONE
            val features = fields[CHAT_FEATURES]?.takeIf { it.size == 1 } ?: return NONE
            return PeerCapabilities(features[0].toInt() and 0xFF)
        }
    }
}
