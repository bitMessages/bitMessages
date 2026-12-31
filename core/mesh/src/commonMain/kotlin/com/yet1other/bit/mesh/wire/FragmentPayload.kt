package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.rest
import com.yet1other.bit.common.bytes.s64
import com.yet1other.bit.common.bytes.u16
import com.yet1other.bit.common.bytes.u8
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/** FRAGMENT payload (architecture §5.5, §5.6): `fragmentId(8) index(2) count(2) origType(1) bytes`. */
data class FragmentPayload(
    val fragmentId: Long,
    val index: Int,
    val count: Int,
    val originalType: PacketType,
    val bytes: ByteArray,
) {
    fun encode(): ByteArray =
        Buffer()
            .apply {
                writeLong(fragmentId)
                writeShort(index.toShort())
                writeShort(count.toShort())
                writeByte(originalType.code.toByte())
                write(bytes)
            }
            .readByteArray()

    override fun equals(other: Any?): Boolean =
        other is FragmentPayload &&
            fragmentId == other.fragmentId &&
            index == other.index &&
            count == other.count &&
            originalType == other.originalType &&
            bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = (fragmentId.hashCode() * 31 + index) * 31 + bytes.contentHashCode()

    companion object {
        const val HEADER = 13

        fun decode(payload: ByteArray): Decoded<FragmentPayload> =
            decodeTotal(payload) {
                val id = s64("fragmentId")
                val index = u16("index")
                val count = u16("count")
                val type = PacketType(u8("origType"))
                if (count !in 2..Fragments.MAX_COUNT || index >= count) malformed("fragment index/count")
                if (type == PacketType.Fragment) malformed("nested fragment")
                val data = rest()
                if (data.isEmpty() || data.size > Fragments.MAX_DATA) malformed("fragment data size")
                FragmentPayload(id, index, count, type, data)
            }
    }
}
