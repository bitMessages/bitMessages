package com.yet1other.bit.audio.voice

import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.audio.wav.Pcm
import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.VoiceFormat
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Turns a WAV draft into the content of a voice note and back (draft ADR-040 amendment 1). Decoding takes any prefix of
 * whole frames, and parts are cut on frame borders, so the parts that have arrived can be played before the rest.
 */
class VoiceNotes(
    private val codec: SpeechCodec,
    private val writes: DraftWrites = DraftWrites(),
    private val files: FileSystem = SystemFileSystem,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : VoiceNoteFiles {

    /**
     * The note in the draft at [draft]; null when it is not a 16 kHz WAV, is empty or does not encode. A draft longer
     * than [VoiceFormat.MAX_MS] (a recording stops at the limit a little late, or later when the phone was busy) is cut
     * to [VoiceFormat.MAX_MS]: a note that reached the limit is sent, never lost for its length.
     */
    override suspend fun encode(draft: String): EncodedVoice? =
        withContext(dispatcher) {
            val whole = runCatching { read(draft) }.getOrNull()?.let(Wav::read) ?: return@withContext null
            if (whole.sampleRate != SpeechFormat.SAMPLE_RATE || whole.samples.isEmpty()) return@withContext null
            val pcm = whole.cutTo(VoiceFormat.MAX_MS)
            val frames = codec.encode(pcm.samples) ?: return@withContext null
            if (frames.isEmpty() || frames.any { it.isEmpty() || it.size > MAX_FRAME_BYTES }) return@withContext null
            val content = ByteArray(frames.sumOf { it.size + 1 })
            var at = 0
            for (frame in frames) {
                content[at++] = frame.size.toByte()
                frame.copyInto(content, at)
                at += frame.size
            }
            EncodedVoice(content, minOf(pcm.durationMs, frames.size.toLong() * SpeechFormat.FRAME_MS), waveform(pcm))
        }

    /**
     * Writes the samples of [content], or of its first whole frames, as a WAV file at [target]. False on any failure,
     * and when [content] holds more frames than a note of [durationMs] (the length its message claims, at most
     * [VoiceFormat.MAX_MS]) has, or decodes to more samples than it lasts, each with a margin of [FRAME_MARGIN] frames:
     * 128 KB of 2 B frames from a peer would otherwise be about 22 minutes of sound in memory. The checks look at the
     * whole of [content] also when only its first [firstMs] are written. The debug log gets how long the decode and the
     * write took, and nothing else.
     */
    override suspend fun decode(content: ByteArray, target: String, durationMs: Long, firstMs: Long?): Boolean =
        withContext(dispatcher) {
            val lasts = durationMs.coerceIn(0, VoiceFormat.MAX_MS)
            val most = framesIn(lasts) + FRAME_MARGIN
            val all = frames(content, maxFrames = most) ?: return@withContext false
            val frames = firstMs?.let { all.take(framesIn(it.coerceAtLeast(SpeechFormat.FRAME_MS.toLong()))) } ?: all
            val decodeStart = TimeSource.Monotonic.markNow()
            val samples = codec.decode(frames) ?: return@withContext false
            val decodeTook = decodeStart.elapsedNow()
            if (samples.size > most * SpeechFormat.FRAME_SAMPLES) return@withContext false
            val writeStart = TimeSource.Monotonic.markNow()
            val wav = Wav.of(samples, SpeechFormat.SAMPLE_RATE)
            // Refused when the emergency wipe started while the codec ran.
            val written = writes.write { files.sink(Path(target)).buffered().use { it.write(wav) } }
            Log.d(
                TAG,
                "voice decode: ${frames.size} of ${all.size} frames, codec ${decodeTook.inWholeMilliseconds} ms, " +
                    "file ${writeStart.elapsedNow().inWholeMilliseconds} ms",
            )
            written
        }

    private fun Pcm.cutTo(ms: Long): Pcm {
        val max = (ms * sampleRate / 1_000).toInt()
        return if (samples.size <= max) this else Pcm(samples.copyOf(max), sampleRate)
    }

    private fun read(path: String): ByteArray = files.source(Path(path)).buffered().use { it.readByteArray() }

    companion object {
        /** The bars of the bubble, as the MEDIA_MESSAGE carries them (1..64, each 0..255). */
        const val MAX_BARS = 64
        private const val MAX_FRAME_BYTES = 255
        private const val TAG = "Voice"

        /**
         * Frames a note may have past its duration. Apple's Opus encoder gives one packet more than the 20 ms frames it
         * was fed (its look-ahead: 1 s is 51 packets, 16 280 samples when decoded), and that packet carries the end of
         * the sound, so it is kept; two leaves room for another encoder doing the same. Content past this margin is
         * still refused before it is decoded.
         */
        const val FRAME_MARGIN = 2
        private const val RANGE_DB = 60.0

        /** Frames a note of [durationMs] is made of: one per 20 ms, the last one padded. */
        fun framesIn(durationMs: Long): Int = ((durationMs + SpeechFormat.FRAME_MS - 1) / SpeechFormat.FRAME_MS).toInt()

        /**
         * The whole frames at the start of [content]; null when there is none, a length byte is 0, or there are more
         * than [maxFrames] (counted before any is copied).
         */
        fun frames(content: ByteArray, maxFrames: Int = framesIn(VoiceFormat.MAX_MS)): List<ByteArray>? {
            val frames = mutableListOf<ByteArray>()
            var at = 0
            while (at < content.size) {
                val length = content[at].toInt() and 0xFF
                if (length == 0) return null
                if (at + 1 + length > content.size) break
                if (frames.size == maxFrames) return null
                frames += content.copyOfRange(at + 1, at + 1 + length)
                at += 1 + length
            }
            return frames.ifEmpty { null }
        }

        /** The loudest sample of each of up to [MAX_BARS] equal slices, on a 60 dB scale so speech fills the bubble. */
        fun waveform(pcm: Pcm): List<Int> {
            val samples = pcm.samples
            val bars = minOf(MAX_BARS, samples.size)
            return List(bars) { bar ->
                val from = (samples.size.toLong() * bar / bars).toInt()
                val to = (samples.size.toLong() * (bar + 1) / bars).toInt()
                var peak = 0
                for (i in from until to) peak = maxOf(peak, abs(samples[i].toInt()))
                if (peak == 0) {
                    0
                } else {
                    val decibels = 20 * log10(peak / Short.MAX_VALUE.toDouble())
                    (((decibels + RANGE_DB) / RANGE_DB).coerceIn(0.0, 1.0) * 255).roundToInt()
                }
            }
        }
    }
}
