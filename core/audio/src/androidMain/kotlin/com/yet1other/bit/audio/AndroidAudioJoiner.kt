package com.yet1other.bit.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.VoiceFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * MediaExtractor and MediaMuxer: copies each part's AAC samples, in order, into one MPEG-4 track without
 * re-encoding. Every part comes from the same recorder settings, so the first part's format fits them all; each
 * part's timestamps move on by the end of the one before (plus one AAC frame).
 */
internal class AndroidAudioJoiner : AudioJoiner {

    override suspend fun join(parts: List<String>, target: String): Boolean = withContext(Dispatchers.IO) {
        val joined = runCatching { copy(parts, target) }.getOrDefault(false)
        if (!joined) File(target).delete()
        joined
    }

    private fun copy(parts: List<String>, target: String): Boolean {
        if (parts.isEmpty()) return false
        val muxer = MediaMuxer(target, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            var track = -1
            var offsetUs = 0L
            val buffer = ByteBuffer.allocate(BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            for (part in parts) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(part)
                    if (extractor.trackCount < 1) return false
                    extractor.selectTrack(0)
                    if (!started) {
                        track = muxer.addTrack(extractor.getTrackFormat(0))
                        muxer.start()
                        started = true
                    }
                    var lastUs = -1L
                    while (true) {
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        lastUs = extractor.sampleTime + offsetUs
                        info.set(0, size, lastUs, extractor.sampleFlags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        muxer.writeSampleData(track, buffer, info)
                        extractor.advance()
                    }
                    if (lastUs >= 0) offsetUs = lastUs + FRAME_US
                } finally {
                    extractor.release()
                }
            }
            if (!started) return false
            // Throws when the file could not be finished: the join fails.
            muxer.stop()
            return true
        } finally {
            muxer.release()
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024

        /** One AAC frame: 1024 samples. */
        const val FRAME_US = 1_024L * 1_000_000 / VoiceFormat.SAMPLE_RATE
    }
}
