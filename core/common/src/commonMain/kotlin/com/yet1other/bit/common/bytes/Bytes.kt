package com.yet1other.bit.common.bytes

import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.readByteArray

/** The result of every wire decoder (architecture §5): bad input is a value, never an exception. */
sealed interface Decoded<out T> {
    data class Ok<T>(val value: T) : Decoded<T>

    data class Malformed(val reason: String) : Decoded<Nothing>
}

/** Thrown only inside [decodeTotal]; turned into [Decoded.Malformed] there. */
class MalformedInput(val reason: String) : Exception(reason)

/**
 * Runs [block] over [bytes] and turns every [MalformedInput] into [Decoded.Malformed]. With [requireEnd], bytes left
 * after [block] are malformed too. The readers below check the remaining size before reading, so a declared length
 * never allocates more than the input holds.
 */
inline fun <T> decodeTotal(bytes: ByteArray, requireEnd: Boolean = true, block: Source.() -> T): Decoded<T> {
    val source = Buffer().apply { write(bytes) }
    return try {
        val value = source.block()
        if (requireEnd && !source.exhausted()) Decoded.Malformed("trailing bytes") else Decoded.Ok(value)
    } catch (e: MalformedInput) {
        Decoded.Malformed(e.reason)
    }
}

fun malformed(reason: String): Nothing = throw MalformedInput(reason)

fun Source.need(count: Long, what: String) {
    if (count < 0 || !request(count)) malformed("short $what")
}

fun Source.u8(what: String): Int {
    need(1, what)
    return readByte().toInt() and 0xFF
}

fun Source.u16(what: String): Int {
    need(2, what)
    return readShort().toInt() and 0xFFFF
}

fun Source.s32(what: String): Int {
    need(4, what)
    return readInt()
}

fun Source.s64(what: String): Long {
    need(8, what)
    return readLong()
}

fun Source.bytes(count: Int, what: String): ByteArray {
    need(count.toLong(), what)
    return readByteArray(count)
}

fun Source.rest(): ByteArray = readByteArray()

private const val HEX = "0123456789abcdef"

fun ByteArray.toHex(): String =
    buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
    }

fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "odd hex length" }
    return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

/** Big-endian 8 bytes. */
fun Long.toBytes(): ByteArray = ByteArray(8) { i -> (this ushr (56 - 8 * i)).toByte() }

/** Big-endian 8 bytes at [offset]. */
fun ByteArray.readLongAt(offset: Int = 0): Long {
    require(size - offset >= 8) { "need 8 bytes" }
    var v = 0L
    for (i in 0 until 8) v = (v shl 8) or (this[offset + i].toLong() and 0xFF)
    return v
}
