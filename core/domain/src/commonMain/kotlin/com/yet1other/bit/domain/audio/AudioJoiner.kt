package com.yet1other.bit.domain.audio

/**
 * Record more: a recorder cannot append to a finished file, so each run is a part of its own and this copies their
 * PCM samples ([VoiceFormat]), in order, into one new file.
 */
fun interface AudioJoiner {
    /** Writes [parts] one after the other into [target], which must not exist yet. False on any failure. */
    suspend fun join(parts: List<String>, target: String): Boolean
}
