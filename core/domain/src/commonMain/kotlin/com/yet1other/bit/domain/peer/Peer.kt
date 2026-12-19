package com.yet1other.bit.domain.peer

import kotlin.jvm.JvmInline

/** Stable 8-byte peer identity: the first 8 bytes of the fingerprint, held in big-endian order (ADR-018). */
@JvmInline
value class PeerId(val value: Long) {
    /** The first 2 bytes of the fingerprint, shown as a 4-character uppercase code. */
    fun shortCode(): String = buildString(4) {
        for (shift in 56 downTo 48 step 8) {
            val byte = (value ushr shift).toInt() and 0xFF
            append(HEX[byte ushr 4])
            append(HEX[byte and 0x0F])
        }
    }

    /** The peer's identity color: the first fingerprint byte modulo 8. */
    val colorIndex: Int
        get() = ((value ushr 56) and 0xFF).toInt() % 8

    private companion object {
        const val HEX = "0123456789ABCDEF"
    }
}

/** Public peer information and local relationship flags; keys remain in the protocol and vault layers. */
data class Peer(
    val id: PeerId,
    /** Null until a nickname arrives with an announce. */
    val nickname: String?,
    val favorite: Boolean,
    val verified: Boolean,
    val blocked: Boolean,
) {
    val shortCode: String
        get() = id.shortCode()

    val colorIndex: Int
        get() = id.colorIndex
}