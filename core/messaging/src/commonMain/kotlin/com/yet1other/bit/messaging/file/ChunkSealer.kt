package com.yet1other.bit.messaging.file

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
