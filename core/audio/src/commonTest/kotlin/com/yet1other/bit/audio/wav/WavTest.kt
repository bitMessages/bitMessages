package com.yet1other.bit.audio.wav

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WavTest {

    @Test
    fun aFileReadsBackItsSamplesAndRate() {
        val samples = shortArrayOf(0, 1, -1, Short.MAX_VALUE, Short.MIN_VALUE, 1234)

        val pcm = assertNotNull(Wav.read(Wav.of(samples, 16_000)))

        assertContentEquals(samples, pcm.samples)
        assertEquals(16_000, pcm.sampleRate)
    }

    @Test
    fun theHeaderIsTheCanonicalFortyFourBytes() {
        val file = Wav.of(ShortArray(10), 16_000)

        assertEquals(44 + 20, file.size)
        assertEquals("RIFF", file.decodeToString(0, 4))
        assertEquals("WAVE", file.decodeToString(8, 12))
        assertEquals("data", file.decodeToString(36, 40))
        assertEquals(20, file[40].toInt())
        assertEquals(64 - 8, file[4].toInt())
    }

    @Test
    fun otherChunksBeforeTheDataAreSkipped() {
        // As AVAudioRecorder writes it: a padding chunk between fmt and data, here of an odd size.
        val canonical = Wav.of(shortArrayOf(7, 8, 9), 16_000)
        val filler = "FLLR".encodeToByteArray() + byteArrayOf(3, 0, 0, 0, 1, 2, 3, 0)
        val file = canonical.copyOfRange(0, 36) + filler + canonical.copyOfRange(36, canonical.size)

        assertContentEquals(shortArrayOf(7, 8, 9), assertNotNull(Wav.read(file)).samples)
    }

    @Test
    fun aDataSizeLongerThanTheFileReadsToItsEnd() {
        val file = Wav.of(shortArrayOf(1, 2, 3, 4), 16_000)
        file[40] = 0xFF.toByte()
        file[41] = 0xFF.toByte()

        assertContentEquals(shortArrayOf(1, 2, 3, 4), assertNotNull(Wav.read(file)).samples)
    }

    @Test
    fun anythingButMonoSixteenBitPcmIsNotRead() {
        val stereo = Wav.of(ShortArray(4), 16_000).also { it[22] = 2 }
        val float = Wav.of(ShortArray(4), 16_000).also { it[20] = 3 }
        val eightBit = Wav.of(ShortArray(4), 16_000).also { it[34] = 8 }

        assertNull(Wav.read(stereo))
        assertNull(Wav.read(float))
        assertNull(Wav.read(eightBit))
        assertNull(Wav.read("not a wave file at all".encodeToByteArray()))
        assertNull(Wav.read(ByteArray(0)))
    }

    @Test
    fun joiningCopiesTheSamplesInOrder() {
        val joined = Wav.join(listOf(Wav.of(shortArrayOf(1, 2), 16_000), Wav.of(shortArrayOf(3), 16_000)))

        val pcm = assertNotNull(Wav.read(assertNotNull(joined)))
        assertContentEquals(shortArrayOf(1, 2, 3), pcm.samples)
        assertEquals(16_000, pcm.sampleRate)
    }

    @Test
    fun partsOfDifferentRatesOrNotWaveAreNotJoined() {
        assertNull(Wav.join(listOf(Wav.of(ShortArray(2), 16_000), Wav.of(ShortArray(2), 48_000))))
        assertNull(Wav.join(listOf(Wav.of(ShortArray(2), 16_000), ByteArray(3))))
        assertNull(Wav.join(emptyList()))
    }

    @Test
    fun durationFollowsTheSampleCount() {
        assertEquals(1_500L, Pcm(ShortArray(24_000), 16_000).durationMs)
    }
}
