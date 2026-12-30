package com.yet1other.bit.messaging.file

import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.Sha256

/**
 * FILE_CHUNK, one frame on the Bulk channel (ADR-049, amendment 1, part 4), without the header of a mesh packet:
 * 0x40(1), [fileId](8), [index](4, big-endian), then the chunk sealed with the key of the file and [index] as the
 * nonce. A chunk that goes twice has the same bytes.
 */
internal class FileChunk(val fileId: Long, val index: Long, private val sealed: ByteArray) {

    /** The chunk in the clear; null when it is not of the file with this [key], not at this [index], or changed. */
    fun open(key: ByteArray): ByteArray? = ChaChaPoly.open(key, nonceOf(index), NO_DATA, sealed)

    companion object {
        /** What a chunk of this app holds, and the most a frame may bring. */
        const val MAX_BYTES = 1_024
        private const val TYPE: Byte = 0x40
        private const val HEADER_BYTES = 1 + 8 + 4

        /** What a frame has besides the chunk. */
        const val ADDED_BYTES = HEADER_BYTES + ChaChaPoly.TAG_SIZE
        private const val NONCE_BYTES = 12
        private const val MAX_INDEX = 0xFFFF_FFFFL
        private val NO_DATA = ByteArray(0)

        /** Names one offer, since each has a key of its own: the first 8 bytes of SHA-256 of [key]. */
        fun fileIdOf(key: ByteArray): Long = Sha256.hash(key).number(0, 8)

        /** Through [ChunkSealer] for a chunk that may go again. */
        fun encode(key: ByteArray, index: Long, chunk: ByteArray): ByteArray {
            require(chunk.size in 1..MAX_BYTES && index in 0..MAX_INDEX) { "no chunk" }
            return byteArrayOf(TYPE) +
                fileIdOf(key).toBytes(8) +
                index.toBytes(4) +
                ChaChaPoly.seal(key, nonceOf(index), NO_DATA, chunk)
        }

        /** Null for anything but a FILE_CHUNK with 1 to [MAX_BYTES] bytes in it. */
        fun decode(frame: ByteArray): FileChunk? {
            if (frame.size !in ADDED_BYTES + 1..ADDED_BYTES + MAX_BYTES || frame[0] != TYPE) return null
            return FileChunk(frame.number(1, 8), frame.number(9, 4), frame.copyOfRange(HEADER_BYTES, frame.size))
        }

        private fun nonceOf(index: Long): ByteArray = index.toBytes(NONCE_BYTES)

        private fun ByteArray.number(at: Int, size: Int): Long =
            (at until at + size).fold(0L) { all, i -> (all shl 8) or (this[i].toLong() and 0xFF) }

        private fun Long.toBytes(size: Int) =
            ByteArray(size) { i -> (size - 1 - i).let { if (it < 8) (this ushr (8 * it)).toByte() else 0 } }
    }
}

/**
 * Makes the frames of a sender. A chunk may have to go again, with the same key and nonce, and each cipher object of
 * Java refuses those of its call before. Which object a call gets is not ours to know, so a refused one is made after
 * another call. Not for use by two at once.
 */
internal class ChunkSealer(
    private val seal: (key: ByteArray, index: Long, chunk: ByteArray) -> ByteArray = FileChunk::encode,
) {
    /** The queue of a link was full: the same frame is tried again right away. */
    private var last: Triple<ByteArray, Long, ByteArray>? = null
    private var spent = 0L

    fun frame(key: ByteArray, index: Long, chunk: ByteArray): ByteArray {
        last?.let { (lastKey, lastIndex, frame) -> if (lastIndex == index && lastKey.contentEquals(key)) return frame }
        return sealed(key, index, chunk).also { last = Triple(key, index, it) }
    }

    private fun sealed(key: ByteArray, index: Long, chunk: ByteArray): ByteArray {
        repeat(TRIES) { before ->
            try {
                return seal(key, index, chunk)
            } catch (_: Exception) {
                // With a key of no file and an index that was not used before; one more each time, in case the objects
                // take turns.
                repeat(before + 1) { runCatching { seal(NO_KEY, spent++, byteArrayOf(0)) } }
            }
        }
        return seal(key, index, chunk)
    }

    private companion object {
        const val TRIES = 3
        val NO_KEY = ByteArray(32)
    }
}
