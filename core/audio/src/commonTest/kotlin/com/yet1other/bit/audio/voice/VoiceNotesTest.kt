package com.yet1other.bit.audio.voice

import com.yet1other.bit.audio.wav.Pcm
import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.VoiceFormat
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceNotesTest {

    private val folder = Path(SystemTemporaryDirectory, "voice-notes-" + Random.nextLong().toULong().toString(16))
        .also { SystemFileSystem.createDirectories(it) }
    private val codec = FakeCodec()

    @AfterTest
    fun cleanUp() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    @Test
    fun aDraftBecomesLengthPrefixedFramesWithItsDurationAndBars() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        // 1 s: 50 frames of 20 ms.
        val draft = write("draft.wav", Wav.of(ShortArray(16_000) { 1_000 }, 16_000))

        val note = assertNotNull(notes.encode(draft))

        assertEquals(1_000L, note.durationMs)
        assertEquals(50 * 31, note.content.size, "30 B a frame and a length byte")
        assertEquals(30, note.content[0].toInt())
        assertEquals(50, assertNotNull(VoiceNotes.frames(note.content)).size)
        assertEquals(64, note.waveform.size)
        assertTrue(note.waveform.all { it in 1..255 })
    }

    @Test
    fun aDraftOfAnotherRateOrNotWaveOrEmptyIsNotEncoded() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))

        assertNull(notes.encode(write("48k.wav", Wav.of(ShortArray(4_800), 48_000))))
        assertNull(notes.encode(write("junk.wav", byteArrayOf(1, 2, 3))))
        assertNull(notes.encode(write("empty.wav", Wav.of(ShortArray(0), 16_000))))
        assertNull(notes.encode(Path(folder, "gone.wav").toString()))
    }

    @Test
    fun aDraftMoreThanASecondPastSixtySecondsIsNotEncoded() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))

        assertNull(notes.encode(write("long.wav", Wav.of(ShortArray(16_000 * 62), 16_000))))
    }

    @Test
    fun aDraftThatStoppedJustPastSixtySecondsIsCutToSixtySeconds() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))

        val note = assertNotNull(notes.encode(write("limit.wav", Wav.of(ShortArray(16_000 * 604 / 10), 16_000))))

        assertEquals(VoiceFormat.MAX_MS, note.durationMs)
        assertEquals((VoiceFormat.MAX_MS / SpeechFormat.FRAME_MS).toInt() * 31, note.content.size, "3 000 frames of 30 B")
    }

    @Test
    fun anEncoderThatFailsGivesNoNote() = runTest {
        codec.fails = true
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))

        assertNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
    }

    @Test
    fun aNoteDecodesToTheSamplesItWasMadeFrom() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val samples = ShortArray(SpeechFormat.FRAME_SAMPLES * 3) { (it / SpeechFormat.FRAME_SAMPLES * 100).toShort() }
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(samples, 16_000))))
        val target = Path(folder, "played.wav").toString()

        assertTrue(notes.decode(note.content, target))

        val played = assertNotNull(Wav.read(read(target)))
        assertEquals(16_000, played.sampleRate)
        assertContentEquals(samples, played.samples)
    }

    @Test
    fun theFirstPartsAloneDecodeToTheStartOfTheNote() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
        // Two whole frames and half of the third, as when a part has not arrived yet.
        val start = note.content.copyOf(31 * 2 + 15)
        val target = Path(folder, "start.wav").toString()

        assertTrue(notes.decode(start, target))

        assertEquals(SpeechFormat.FRAME_SAMPLES * 2, assertNotNull(Wav.read(read(target))).samples.size)
    }

    @Test
    fun contentWithoutAWholeFrameOrWithAZeroLengthDoesNotDecode() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val target = Path(folder, "x.wav").toString()

        assertFalse(notes.decode(byteArrayOf(30, 1, 2), target))
        assertFalse(notes.decode(byteArrayOf(0, 1), target))
        assertFalse(notes.decode(ByteArray(0), target))
    }

    @Test
    fun silenceDrawsEmptyBarsAndFullScaleDrawsFullOnes() {
        val half = ShortArray(640) { if (it < 320) 0 else Short.MAX_VALUE }

        val bars = VoiceNotes.waveform(Pcm(half, 16_000))

        assertEquals(64, bars.size)
        assertEquals(0, bars.first())
        assertEquals(255, bars.last())
    }

    @Test
    fun aVeryShortNoteHasOneBarPerSample() {
        assertEquals(3, VoiceNotes.waveform(Pcm(shortArrayOf(1, 2, 3), 16_000)).size)
    }

    private fun write(name: String, bytes: ByteArray): String {
        val path = Path(folder, name)
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
        return path.toString()
    }

    private fun read(path: String): ByteArray = SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }

    /** A frame of 30 B that keeps the frame's first sample, so decoding gives back a note made of flat frames. */
    private class FakeCodec : SpeechCodec {
        var fails = false

        override suspend fun encode(pcm: ShortArray): List<ByteArray>? {
            if (fails) return null
            val count = (pcm.size + SpeechFormat.FRAME_SAMPLES - 1) / SpeechFormat.FRAME_SAMPLES
            return List(count) { frame ->
                val sample = pcm[frame * SpeechFormat.FRAME_SAMPLES].toInt()
                ByteArray(30).also { it[0] = sample.toByte(); it[1] = (sample shr 8).toByte() }
            }
        }

        override suspend fun decode(frames: List<ByteArray>): ShortArray =
            ShortArray(frames.size * SpeechFormat.FRAME_SAMPLES) { i ->
                val frame = frames[i / SpeechFormat.FRAME_SAMPLES]
                ((frame[0].toInt() and 0xFF) or (frame[1].toInt() shl 8)).toShort()
            }
    }
}
