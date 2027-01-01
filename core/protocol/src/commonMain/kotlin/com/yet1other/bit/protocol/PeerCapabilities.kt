package com.yet1other.bit.protocol

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.wire.Tlv

/**
 * What a peer's app understands beyond M2 (ADR draft 2026-12-11, chat extensions): the value of the handshake payload's
 * CAPABILITIES TLV (0x04), itself a TLV. Field 0x01 chatFeatures is one byte: [REACTIONS], [DELETE], [TYPING], [READ],
 * [CALLS] and [VOICE]. Field 0x02 moreFeatures (ADR-048) has 1..8 bytes, bit 0 the lowest bit of the first byte:
 * [EDIT], [PHOTO] and [FILE]; a short field has zeros for the bits it leaves out. An M2 build sends no CAPABILITIES and
 * ignores ours, so it reads as [NONE]: nothing new is sent to it. Unknown optional fields are skipped and unknown bits
 * ignored, so later builds can add more.
 *
 * [features] holds both fields, so that one constant names a feature of either: bits 0..7 are chatFeatures, bit 8 is
 * bit 0 of moreFeatures. There is room for 24 of its bits; those after them are not known to this build.
 */
data class PeerCapabilities(val features: Int) {

    fun has(feature: Int): Boolean = features and feature == feature

    /** moreFeatures only when it has a bit, in the fewest bytes. */
    fun encode(): ByteArray {
        val fields = Tlv.Writer().put(CHAT_FEATURES, byteArrayOf(features.toByte()))
        val more =
            generateSequence(features ushr MORE_SHIFT) { it ushr 8 }.takeWhile { it != 0 }.map { it.toByte() }.toList()
        if (more.isNotEmpty()) fields.put(MORE_FEATURES, more.toByteArray())
        return fields.toByteArray()
    }

    companion object {
        const val REACTIONS = 0x01
        const val DELETE = 0x02
        const val TYPING = 0x04
        const val READ = 0x08

        /**
         * Calls (ADR-047). Bit 4. Not in [SUPPORTED]: a phone says it only after its encoder passed a check, and where
         * calls are switched on.
         */
        const val CALLS = 0x10

        /**
         * Voice notes in parts, MEDIA_MESSAGE and MEDIA_PART (draft ADR-040 amendment 1). Bit 5. A note to a peer that
         * does not announce it waits in the Outbox for a session with one that does.
         */
        const val VOICE = 0x20

        /** The text of a sent message changes, EDIT (ADR-048). Bit 0 of moreFeatures. */
        const val EDIT = 0x100

        /** Photos, MEDIA_MESSAGE with the photo fields (ADR-049). Bit 7 of moreFeatures. */
        const val PHOTO = 0x8000

        /** Files, FILE_OFFER and its events (ADR-049 §3). Bit 8 of moreFeatures. */
        const val FILE = 0x10000

        /** Groups, GROUP_MESSAGE and the payloads 0x30 to 0x34 (ADR-061). Bit 10 of moreFeatures. */
        const val GROUPS = 0x40000

        /** An M2 peer, or one whose CAPABILITIES do not parse. */
        val NONE = PeerCapabilities(0)

        /** What this build sends: only the features it can handle end to end. */
        val SUPPORTED =
            PeerCapabilities(REACTIONS or DELETE or TYPING or READ or VOICE or EDIT or PHOTO or FILE or GROUPS)

        private const val CHAT_FEATURES = 0x01
        private const val MORE_FEATURES = 0x02
        private const val MORE_SHIFT = 8

        /** moreFeatures may have any size here: a wrong one costs its own bits, not those of chatFeatures. */
        private val LIMITS = mapOf(CHAT_FEATURES to 1, MORE_FEATURES to Tlv.MAX_LENGTH)

        /** Null bytes (no CAPABILITIES TLV) and anything malformed read as [NONE]: a peer is never cut off for it. */
        fun decode(bytes: ByteArray?): PeerCapabilities {
            if (bytes == null) return NONE
            val fields = (Tlv.decode(bytes, LIMITS) as? Decoded.Ok)?.value ?: return NONE
            val chat = fields[CHAT_FEATURES]?.takeIf { it.size == 1 } ?: return NONE
            val more = fields[MORE_FEATURES]?.takeIf { it.size in 1..8 } ?: ByteArray(0)
            return PeerCapabilities(
                // The first three bytes: what [features] has room for.
                more.take(3).foldIndexed(chat[0].toInt() and 0xFF) { i, all, byte ->
                    all or ((byte.toInt() and 0xFF) shl (MORE_SHIFT + 8 * i))
                },
            )
        }
    }
}
