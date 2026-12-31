package com.yet1other.bit.audio.wav

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory

class WavDurationTest {

    private val file = Path(SystemTemporaryDirectory, "wav-duration-test.wav")

    @AfterTest fun cleanUp() = SystemFileSystem.delete(file, mustExist = false)

    private fun durationOf(bytes: ByteArray): Long? {
        SystemFileSystem.sink(file).buffered().use { it.write(bytes) }
        return wavDurationMs(file.toString())
    }

    private val second = Wav.of(ShortArray(16_000), 16_000)

    @Test
    fun aFileLastsItsSamples() {
        assertEquals(1_000L, durationOf(second))
        assertEquals(20L, durationOf(Wav.of(ShortArray(320), 16_000)))
        assertEquals(0L, durationOf(Wav.header(0, 16_000)))
    }

    @Test
    fun aChunkBeforeTheSamplesIsSkipped() {
        // AVAudioRecorder pads with a FLLR chunk; an odd one is followed by one byte of padding.
        val pad = "FLLR".encodeToByteArray() + byteArrayOf(5, 0, 0, 0) + ByteArray(6)
        val bytes = second.copyOfRange(0, 36) + pad + second.copyOfRange(36, second.size)

        assertEquals(1_000L, durationOf(bytes))
    }

    @Test
    fun aSizeThatWasNeverFixedReadsToTheEndOfTheFile() {
        val bytes = Wav.header(2_000_000, 16_000) + ByteArray(16_000)

        assertEquals(500L, durationOf(bytes))
    }

    @Test
    fun anythingElseHasNoLength() {
        assertNull(durationOf(ByteArray(0)))
        assertNull(durationOf("not a sound at all, only text".encodeToByteArray()))
        assertNull(durationOf(second.copyOf(20)), "cut inside the header")
        assertNull(durationOf(second.copyOf().also { it[22] = 2 }), "two channels")
        assertNull(durationOf(second.copyOf(36)), "no samples chunk")
        assertNull(wavDurationMs(Path(SystemTemporaryDirectory, "no-such.wav").toString()))
    }
}
