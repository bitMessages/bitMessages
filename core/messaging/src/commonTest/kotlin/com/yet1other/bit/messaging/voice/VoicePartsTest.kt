package com.yet1other.bit.messaging.voice

import com.yet1other.bit.messaging.inner.InnerPayload
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoicePartsTest {

    /** [count] frames of [size] bytes, as the recorder writes them. */
    private fun frames(count: Int, size: Int = 30) =
        (0 until count).fold(ByteArray(0)) { all, i ->
            all + byteArrayOf(size.toByte()) + ByteArray(size) { (i + it).toByte() }
        }

    @Test
    fun sixtySecondsOfTwentyMillisecondFramesFitTwelveParts() {
        val content = frames(3000)

        val parts = VoiceParts.split(content)!!

        assertEquals(12, parts.size)
        assertTrue(parts.all { it.size <= InnerPayload.MAX_PART_BYTES })
        assertContentEquals(content, parts.fold(ByteArray(0)) { all, it -> all + it })
        assertTrue(parts.all { VoiceParts.frames(it) != null }, "every part is whole frames, so it plays alone")
        assertEquals(3000, parts.sumOf { VoiceParts.frames(it)!!.size })
    }

    @Test
    fun sixtySecondsWithTheExtraFramesAnEncoderMayAddStillFitTwelveParts() {
        // Apple's encoder gives one frame more; the receiver allows two (VoiceNotes.FRAME_MARGIN).
        val content = frames(3002)

        val parts = VoiceParts.split(content)!!

        assertEquals(12, parts.size)
        assertTrue(parts.size <= InnerPayload.MAX_PARTS)
        assertEquals(3002, parts.sumOf { VoiceParts.frames(it)!!.size })
    }

    @Test
    fun aShortNoteIsOnePart() {
        val content = frames(10)

        assertEquals(listOf(content.toList()), VoiceParts.split(content)!!.map { it.toList() })
    }

    @Test
    fun aPartEndsOnAFrameBorderBelowTheLimit() {
        val content = frames(40, size = 255) // 256 B a frame: 32 frames fill 8 192 exactly

        val parts = VoiceParts.split(content)!!

        assertEquals(listOf(8192, 2048), parts.map { it.size })
    }

    @Test
    fun contentThatIsNotWholeFramesOrTooLongIsRefused() {
        assertNull(VoiceParts.split(ByteArray(0)))
        assertNull(VoiceParts.split(byteArrayOf(5, 1, 2)), "cut inside a frame")
        assertNull(VoiceParts.split(byteArrayOf(0)), "an empty frame")
        assertNull(VoiceParts.split(frames(17 * 32, size = 255)), "more than 16 parts")
        assertNull(VoiceParts.frames(byteArrayOf(2, 1)))
    }
}
