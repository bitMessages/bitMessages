package com.yet1other.bit.messaging.file

import com.yet1other.bit.crypto.Sha256
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FileChunkTest {
    private val key = ByteArray(32) { it.toByte() }
    private val chunk = Random(1).nextBytes(FileChunk.MAX_BYTES)

    @Test
    fun aFrameHasTheTypeTheFileTheIndexAndTheSealedChunk() {
        val frame = FileChunk.encode(key, 0x01020304, chunk)
        assertEquals(1_053, frame.size)
        assertEquals(0x40, frame[0].toInt())
        assertContentEquals(Sha256.hash(key).copyOf(8), frame.copyOfRange(1, 9))
        assertContentEquals(byteArrayOf(1, 2, 3, 4), frame.copyOfRange(9, 13))

        val read = assertNotNull(FileChunk.decode(frame))
        assertEquals(FileChunk.fileIdOf(key) to 0x01020304L, read.fileId to read.index)
        assertContentEquals(chunk, read.open(key))
    }

    @Test
    fun theSmallestAndTheLastOneToo() {
        for ((index, size) in listOf(0L to 1, 0xFFFF_FFFFL to 5)) {
            val read = assertNotNull(FileChunk.decode(FileChunk.encode(key, index, chunk.copyOf(size))))
            assertEquals(index, read.index)
            assertContentEquals(chunk.copyOf(size), read.open(key))
        }
        assertFails { FileChunk.encode(key, 0, ByteArray(0)) }
        assertFails { FileChunk.encode(key, 0, ByteArray(FileChunk.MAX_BYTES + 1)) }
        assertFails { FileChunk.encode(key, -1, chunk) }
        assertFails { FileChunk.encode(key, 0x1_0000_0000, chunk) }
    }

    /** After a new link, also with nothing sealed in between. */
    @Test
    fun aChunkSentTwiceIsTheSameFrame() {
        val sealer = ChunkSealer()
        val first = sealer.frame(key, 7, chunk)
        assertContentEquals(first, sealer.frame(key, 7, chunk))
        val otherKey = ByteArray(32)
        val others = listOf(sealer.frame(key, 8, chunk), sealer.frame(otherKey, 8, chunk))
        assertContentEquals(chunk, FileChunk.decode(others[0])?.open(key))
        assertContentEquals(chunk, FileChunk.decode(others[1])?.open(otherKey))
        assertContentEquals(first, sealer.frame(key, 7, chunk))
    }

    /**
     * Whoever used the cipher before, also another part of the app: here another sealer, of the run before a restart.
     */
    @Test
    fun aChunkGoesAgainWhicheverCipherObjectIsNext() {
        val first = ChunkSealer().frame(key, 21, chunk)
        assertContentEquals(first, ChunkSealer().frame(key, 21, chunk))

        // Two objects, taken in turns, that both had this chunk last.
        val had = MutableList(2) { key.toList() to 22L }
        var call = 0
        val sealer = ChunkSealer { key, index, _ ->
            val which = call++ % 2
            check(had[which] != key.toList() to index) { "the nonce of before" }
            had[which] = key.toList() to index
            byteArrayOf(9)
        }
        assertContentEquals(byteArrayOf(9), sealer.frame(key, 22, chunk))
    }

    @Test
    fun aFrameOfAnotherSizeOrTypeIsNone() {
        val frame = FileChunk.encode(key, 4, chunk)
        assertNull(FileChunk.decode(ByteArray(0)))
        assertNull(FileChunk.decode(frame.copyOf(12)))
        assertNull(FileChunk.decode(frame.copyOf(FileChunk.ADDED_BYTES)), "an empty chunk")
        assertNotNull(FileChunk.decode(frame.copyOf(FileChunk.ADDED_BYTES + 1)))
        assertNull(FileChunk.decode(frame + 0))
        assertNull(FileChunk.decode(frame.copyOf().also { it[0] = 0x41 }))
    }

    @Test
    fun aChunkOfAnotherFileOrIndexOrAChangedOrCutOneDoesNotOpen() {
        val frame = FileChunk.encode(key, 3, chunk)
        assertNull(FileChunk.decode(frame)?.open(ByteArray(32)))
        for (at in listOf(12, 13, frame.lastIndex)) {
            assertNull(
                assertNotNull(FileChunk.decode(frame.copyOf().also { it[at] = (it[at] + 1).toByte() })).open(key),
                "byte $at",
            )
        }
        assertNull(assertNotNull(FileChunk.decode(frame.copyOf(frame.size - 1))).open(key))
    }
}
