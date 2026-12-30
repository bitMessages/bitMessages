package com.yet1other.bit.transport

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.toHex
import kotlin.jvm.JvmInline

/**
 * 8 bytes that name a peer on the wire (ADR-018). Held as a big-endian [Long] so it is a cheap map key; [compareTo] is
 * the unsigned byte order used for every tie-break (architecture §8.4). M1: random bytes from KeyVault (ADR-027); M2:
 * the first 8 bytes of the fingerprint. Never logged (architecture §9.2).
 */
@JvmInline
value class PeerId(val value: Long) : Comparable<PeerId> {
    fun toBytes(): ByteArray = value.toBytes()

    override fun compareTo(other: PeerId): Int = value.toULong().compareTo(other.value.toULong())

    /** For the UI only (a 4-hex label until nicknames arrive in M3); never for logs. */
    fun shortCode(): String = toBytes().copyOf(2).toHex().uppercase()

    companion object {
        const val SIZE = 8

        fun of(bytes: ByteArray): PeerId = PeerId(bytes.readLongAt(0))
    }
}
