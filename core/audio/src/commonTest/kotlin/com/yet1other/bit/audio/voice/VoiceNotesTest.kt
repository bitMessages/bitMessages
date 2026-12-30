package com.yet1other.bit.audio.voice

import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.audio.wav.Pcm
import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.VoiceFormat
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray

class VoiceNotesTest {

    private val folder =
        Path(SystemTemporaryDirectory, "voice-notes-" + Random.nextLong().toULong().toString(16)).also {
            SystemFileSystem.createDirectories(it)
        }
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
    fun aDraftOfSixtyOneAndAHalfSecondsIsCutToSixtySeconds() = runTest {
        assertCutToSixtySeconds(16_000 * 615 / 10)
    }

    @Test
    fun aDraftOfSixtyFiveSecondsIsCutToSixtySecondsNotRefused() = runTest {
        assertCutToSixtySeconds(16_000 * 65)
    }

    private suspend fun TestScope.assertCutToSixtySeconds(samples: Int) {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        // The first minute is 1, what comes after it 2: only 1 may reach the note.
        val draft = ShortArray(samples) { if (it < 16_000 * 60) 1 else 2 }

        val note = assertNotNull(notes.encode(write("long-$samples.wav", Wav.of(draft, 16_000))))

        assertEquals(VoiceFormat.MAX_MS, note.durationMs)
        val frames = assertNotNull(VoiceNotes.frames(note.content))
        assertEquals((VoiceFormat.MAX_MS / SpeechFormat.FRAME_MS).toInt(), frames.size)
        assertTrue(frames.all { it[0].toInt() == 1 }, "nothing past the minute")
    }

    @Test
    fun aDraftThatStoppedJustPastSixtySecondsIsCutToSixtySeconds() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))

        val note = assertNotNull(notes.encode(write("limit.wav", Wav.of(ShortArray(16_000 * 604 / 10), 16_000))))

        assertEquals(VoiceFormat.MAX_MS, note.durationMs)
        assertEquals(
            (VoiceFormat.MAX_MS / SpeechFormat.FRAME_MS).toInt() * 31,
            note.content.size,
            "3 000 frames of 30 B",
        )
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

        assertTrue(notes.decode(note.content, target, VoiceFormat.MAX_MS))

        val played = assertNotNull(Wav.read(read(target)))
        assertEquals(16_000, played.sampleRate)
        assertContentEquals(samples, played.samples)
    }

    @Test
    fun contentWithMoreFramesThanItsNoteLastsIsNotDecoded() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        // 128 KB of 2 B frames: 65 536 frames, about 22 minutes, where a note has at most 3 000.
        val flood = ByteArray(128 * 1024) { if (it % 2 == 0) 1 else 0 }
        val target = Path(folder, "flood.wav").toString()

        assertFalse(notes.decode(flood, target, VoiceFormat.MAX_MS))
        assertEquals(0, codec.decoded, "nothing went to the decoder")

        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
        assertFalse(notes.decode(note.content, target, durationMs = 500), "50 frames where 500 ms has 25")
        assertTrue(notes.decode(note.content, target, durationMs = 1_000))
    }

    @Test
    fun aDecoderThatGivesMoreSamplesThanTheNoteLastsIsRefused() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
        codec.samplesPerFrame = SpeechFormat.FRAME_SAMPLES * 6 // 120 ms frames: six times the sound

        assertFalse(notes.decode(note.content, Path(folder, "long.wav").toString(), durationMs = 1_000))
    }

    @Test
    fun aNoteWhoseEncoderGaveOneFrameMoreDecodesWholeWithItsTail() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        codec.extraFrames = 1 // Apple's encoder: 51 packets for one second
        val tail: Short = 777
        codec.lastFrameSample = tail
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000) { 100 }, 16_000))))
        val target = Path(folder, "apple.wav").toString()

        assertEquals(51, assertNotNull(VoiceNotes.frames(note.content)).size)
        assertEquals(1_000L, note.durationMs, "the note still lasts what was recorded")
        assertTrue(notes.decode(note.content, target, durationMs = 1_000))
        val samples = assertNotNull(Wav.read(read(target))).samples
        assertEquals(51 * SpeechFormat.FRAME_SAMPLES, samples.size)
        assertEquals(tail, samples.last(), "the extra frame is the end of the sound and plays")
    }

    @Test
    fun aSixtySecondNoteWithTheExtraFrameDecodesAndTwoFramesPastTheMarginDoNot() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val draft = write("minute.wav", Wav.of(ShortArray(16_000 * 60), 16_000))
        val target = Path(folder, "minute-out.wav").toString()

        codec.extraFrames = 1
        val apple = assertNotNull(notes.encode(draft))
        assertEquals(3_001, assertNotNull(VoiceNotes.frames(apple.content, maxFrames = 4_000)).size)
        assertTrue(notes.decode(apple.content, target, durationMs = apple.durationMs))

        codec.extraFrames = VoiceNotes.FRAME_MARGIN + 1
        val flood = assertNotNull(notes.encode(draft))
        val decodedBefore = codec.decoded
        assertFalse(notes.decode(flood.content, target, durationMs = flood.durationMs))
        assertEquals(decodedBefore, codec.decoded, "refused before it reached the decoder")
    }

    @Test
    fun theFirstPartsAloneDecodeToTheStartOfTheNote() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
        // Two whole frames and half of the third, as when a part has not arrived yet.
        val start = note.content.copyOf(31 * 2 + 15)
        val target = Path(folder, "start.wav").toString()

        assertTrue(notes.decode(start, target, VoiceFormat.MAX_MS))

        assertEquals(SpeechFormat.FRAME_SAMPLES * 2, assertNotNull(Wav.read(read(target))).samples.size)
    }

    @Test
    fun theFirstSecondsAloneGoToTheFileAndTheWholeNoteIsStillChecked() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        // 3 s: 150 frames.
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000 * 3) { 200 }, 16_000))))
        val target = Path(folder, "first.wav").toString()

        assertTrue(notes.decode(note.content, target, durationMs = 3_000, firstMs = 1_000))
        assertEquals(50 * SpeechFormat.FRAME_SAMPLES, assertNotNull(Wav.read(read(target))).samples.size, "1 s of 3")

        assertTrue(notes.decode(note.content, target, durationMs = 3_000, firstMs = 10_000))
        assertEquals(150 * SpeechFormat.FRAME_SAMPLES, assertNotNull(Wav.read(read(target))).samples.size, "all of it")

        val decodedBefore = codec.decoded
        assertFalse(notes.decode(note.content, target, durationMs = 1_000, firstMs = 500), "150 frames for a 1 s note")
        assertEquals(decodedBefore, codec.decoded, "refused before it reached the decoder")
    }

    /** The erase starts while the codec runs: its file would come after the wipe has emptied the drafts folder. */
    @Test
    fun aDecodeThatEndsAfterTheWipesStopWritesNoFile() = runTest {
        val writes = DraftWrites()
        val notes = VoiceNotes(codec, writes, dispatcher = StandardTestDispatcher(testScheduler))
        val note = assertNotNull(notes.encode(write("draft.wav", Wav.of(ShortArray(16_000), 16_000))))
        val target = Path(folder, "late.wav")
        val codecRuns = CompletableDeferred<Unit>()
        codec.beforeDecode = { codecRuns.await() }

        val decode = async { notes.decode(note.content, target.toString(), durationMs = 1_000) }
        runCurrent()
        assertEquals(1, codec.decoded, "the codec has the note")
        writes.shutDown()
        codecRuns.complete(Unit)

        assertFalse(decode.await())
        assertFalse(SystemFileSystem.exists(target))
    }

    @Test
    fun contentWithoutAWholeFrameOrWithAZeroLengthDoesNotDecode() = runTest {
        val notes = VoiceNotes(codec, dispatcher = StandardTestDispatcher(testScheduler))
        val target = Path(folder, "x.wav").toString()

        assertFalse(notes.decode(byteArrayOf(30, 1, 2), target, VoiceFormat.MAX_MS))
        assertFalse(notes.decode(byteArrayOf(0, 1), target, VoiceFormat.MAX_MS))
        assertFalse(notes.decode(ByteArray(0), target, VoiceFormat.MAX_MS))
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

    private fun read(path: String): ByteArray =
        SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }

    /** A frame of 30 B that keeps the frame's first sample, so decoding gives back a note made of flat frames. */
    private class FakeCodec : SpeechCodec {
        var fails = false

        /** Packets past the 20 ms frames, as an encoder with look-ahead gives; they hold [lastFrameSample]. */
        var extraFrames = 0
        var lastFrameSample: Short = 0

        override suspend fun encode(pcm: ShortArray): List<ByteArray>? {
            if (fails) return null
            val count = (pcm.size + SpeechFormat.FRAME_SAMPLES - 1) / SpeechFormat.FRAME_SAMPLES
            return List(count + extraFrames) { frame ->
                val sample =
                    if (frame < count) pcm[frame * SpeechFormat.FRAME_SAMPLES].toInt() else lastFrameSample.toInt()
                ByteArray(30).also {
                    it[0] = sample.toByte()
                    it[1] = (sample shr 8).toByte()
                }
            }
        }

        var decoded = 0
        var beforeDecode: suspend () -> Unit = {}
        var samplesPerFrame = SpeechFormat.FRAME_SAMPLES

        override suspend fun decode(frames: List<ByteArray>): ShortArray {
            decoded++
            beforeDecode()
            return ShortArray(frames.size * samplesPerFrame) { i ->
                val frame = frames[i / samplesPerFrame]
                ((frame[0].toInt() and 0xFF) or (frame.getOrElse(1) { 0 }.toInt() shl 8)).toShort()
            }
        }
    }
}
