package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.u8
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.readByteArray

/**
 * TLV of architecture §5.4 / ADR-008: `type(1) length(LEB128, 1-2 bytes) value`. Types below 0x80 are optional
 * (unknown: skipped), 0x80 and above critical (unknown: the payload is rejected). A repeated type rejects the payload.
 * Every value is checked against its declared maximum before it is read.
 */
object Tlv {
    /** The largest length two LEB128 bytes can hold. */
    const val MAX_LENGTH = 0x3FFF

    fun isCritical(type: Int): Boolean = type >= 0x80

    class Writer {
        private val buffer = Buffer()

        fun put(type: Int, value: ByteArray): Writer = apply {
            require(type in 0..0xFF) { "TLV type is one byte" }
            require(value.size <= MAX_LENGTH) { "TLV value over $MAX_LENGTH B" }
            buffer.writeByte(type.toByte())
            buffer.writeLength(value.size)
            buffer.write(value)
        }

        fun toByteArray(): ByteArray = buffer.readByteArray()
    }

    /**
     * Decodes a whole TLV sequence. [limits] names every known type with its maximum value size; unknown optional types
     * are skipped, unknown critical ones reject the payload.
     */
    fun decode(bytes: ByteArray, limits: Map<Int, Int>): Decoded<Map<Int, ByteArray>> =
        decodeTotal(bytes) {
            readAll(limits)
        }

    /** Reads TLVs until the end of this source (used after a leading code byte). */
    fun Source.readAll(limits: Map<Int, Int>): Map<Int, ByteArray> {
        val out = LinkedHashMap<Int, ByteArray>()
        val seen = HashSet<Int>()
        while (!exhausted()) {
            val type = u8("tlv type")
            val length = readLength()
            if (!seen.add(type)) malformed("duplicate tlv $type")
            val max = limits[type]
            when {
                max != null -> {
                    if (length > max) malformed("tlv $type length")
                    out[type] = bytes(length, "tlv $type")
                }
                isCritical(type) -> malformed("unknown critical tlv $type")
                else -> bytes(length, "tlv $type") // skipped, still bounded by the input
            }
        }
        return out
    }

    private fun Sink.writeLength(length: Int) {
        if (length < 0x80) {
            writeByte(length.toByte())
        } else {
            writeByte(((length and 0x7F) or 0x80).toByte())
            writeByte((length ushr 7).toByte())
        }
    }

    private fun Source.readLength(): Int {
        val first = u8("tlv length")
        if (first and 0x80 == 0) return first
        val second = u8("tlv length")
        if (second and 0x80 != 0) malformed("tlv length over 2 bytes")
        if (second == 0) malformed("tlv length not minimal")
        return (first and 0x7F) or (second shl 7)
    }
}
