package com.yet1other.bit.domain.audio

/**
 * Record more: neither MediaRecorder nor AVAudioRecorder can append to a finished file, so each run is a part of
 * its own and this copies their AAC samples, in order, into one new file without re-encoding (MediaExtractor and
 * MediaMuxer on Android, AVMutableComposition and a pass-through export on iOS).
 */
fun interface AudioJoiner {
    /** Writes [parts] one after the other into [target], which must not exist yet. False on any failure. */
    suspend fun join(parts: List<String>, target: String): Boolean
}
