package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class SpeechCheckTest {

    @Test
    fun aCodecThatRunsLateAndKeepsTheSizeIsGood() = runTest {
        val phone = Phone(size = 30, late = 7)

        assertTrue(phone.makesFrames(12_000))
        assertEquals(0, phone.open)
    }

    @Test
    fun framesOfAnotherSizeAreNotForACall() = runTest {
        val phone = Phone(size = 31)

        assertFalse(phone.makesFrames(12_000))
        assertEquals(0, phone.open)
    }

    @Test
    fun aCodecThatGivesNothingIsNotWaitedForForever() = runTest {
        assertFalse(Phone(30, late = 1_000).makesFrames(12_000))
    }

    @Test
    fun withoutADecoderThereIsNoCall() = runTest {
        val phone = Phone(size = 30, hasDecoder = false)

        assertFalse(phone.makesFrames(12_000))
        assertEquals(0, phone.open)
    }

    private class Phone(val size: Int, var late: Int = 0, val hasDecoder: Boolean = true) : CallAudio {
        var open = 0

        override val startsOnSpeaker = true

        override suspend fun supports(bitRate: Int) = makesFrames(bitRate)

        override fun encoder(bitRate: Int): FrameEncoder {
            open++
            return object : FrameEncoder {
                override fun encode(pcm: ShortArray) = if (late-- > 0) null else ByteArray(size)

                override fun close() {
                    open--
                }
            }
        }

        override fun decoder(): FrameDecoder? {
            if (!hasDecoder) return null
            open++
            return object : FrameDecoder {
                override fun decode(frame: ByteArray) = ShortArray(SpeechFormat.FRAME_SAMPLES)

                override fun close() {
                    open--
                }
            }
        }

        override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? = null
    }
}
