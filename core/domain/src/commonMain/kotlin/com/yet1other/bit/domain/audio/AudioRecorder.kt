package com.yet1other.bit.domain.audio

import kotlinx.coroutines.flow.Flow

/**
 * The platform recorder, one part at a time, in the format of [VoiceFormat]. Record more starts a new part;
 * [AudioJoiner] makes one file of them. Main thread only. No location and no device name go into the file.
 */
interface AudioRecorder {
    /** Starts a part at [path], which must not exist yet. False when the platform could not start: nothing records. */
    fun start(path: String): Boolean

    /** The loudest level since the last call, 0..1. */
    fun level(): Float

    /**
     * Ends the part. False when the platform could not finish a playable file. After an [interruptions] event the
     * part is already ended, and this only says whether it was kept.
     */
    fun stop(): Boolean

    /**
     * The system ended the recording on its own: a call, another app taking audio, an unplugged headset or a
     * recorder error. The part is ended and, where the platform finished it, kept; call [stop] for the answer.
     */
    val interruptions: Flow<Unit>
}
