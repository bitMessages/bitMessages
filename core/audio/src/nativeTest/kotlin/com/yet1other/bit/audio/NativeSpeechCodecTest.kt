package com.yet1other.bit.audio

import com.yet1other.bit.audio.voice.VoiceNotes
import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray

/**
 * The phone's own Opus (AVAudioConverter) through [VoiceNotes], as a note is sent and played: on the simulator in CI
 * and on a Mac. A note of each length encodes, stays within the frames the receiver allows, decodes, and is still
 * sound.
 */
class NativeSpeechCodecTest {

    private val folder =
        Path(SystemTemporaryDirectory, "native-codec-test").also { SystemFileSystem.createDirectories(it) }
    private val notes = VoiceNotes(NativeSpeechCodec(AppDispatchers()), dispatcher = Dispatchers.Default)

    @AfterTest
    fun cleanUp() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    @Test fun aNoteOfAFewHundredMillisecondsGoesBothWays() = roundTrip(400)

    @Test fun aOneSecondNoteGoesBothWays() = roundTrip(1_000)

    @Test fun aThreeSecondNoteGoesBothWays() = roundTrip(3_000)

    @Test fun aNoteThatEndsInsideAFrameGoesBothWays() = roundTrip(12_300)

    @Test fun aSixtySecondNoteGoesBothWays() = roundTrip(60_000)

    private fun roundTrip(ms: Long) =
        runTest(timeout = 2.minutes) {
            val count = (ms * SpeechFormat.SAMPLE_RATE / 1_000).toInt()
            // A 440 Hz tone at a quarter of full scale.
            val tone =
                ShortArray(count) { (8_000 * sin(2 * PI * 440 * it / SpeechFormat.SAMPLE_RATE)).toInt().toShort() }
            val draft = Path(folder, "draft-$ms.wav")
            SystemFileSystem.sink(draft).buffered().use { it.write(Wav.of(tone, SpeechFormat.SAMPLE_RATE)) }

            val note = assertNotNull(notes.encode(draft.toString()), "encoded")
            val frames = assertNotNull(VoiceNotes.frames(note.content, maxFrames = Int.MAX_VALUE)).size
            val expected = VoiceNotes.framesIn(ms)
            println("NativeSpeechCodec $ms ms: $frames frames for $expected, ${note.content.size} B")
            assertEquals(ms, note.durationMs)
            assertTrue(frames in expected..expected + VoiceNotes.FRAME_MARGIN, "$frames frames for $expected")

            val played = Path(folder, "played-$ms.wav")
            assertTrue(notes.decode(note.content, played.toString(), durationMs = note.durationMs), "decoded")
            val samples =
                assertNotNull(Wav.read(SystemFileSystem.source(played).buffered().use { it.readByteArray() })).samples
            println("NativeSpeechCodec $ms ms: ${samples.size} samples for $count")
            assertTrue(samples.size >= count - SpeechFormat.FRAME_SAMPLES, "${samples.size} samples for $count")
            val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
            assertTrue(rms > 1_000, "still the tone, not silence: RMS $rms")
        }
}
