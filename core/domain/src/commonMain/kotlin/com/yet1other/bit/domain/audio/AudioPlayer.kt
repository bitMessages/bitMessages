package com.yet1other.bit.domain.audio

/** The platform player for one file at a time. Main thread only; the caller polls [positionMs] and [isPlaying]. */
interface AudioPlayer {
    /** Starts [path] at [fromMs]. False when the file cannot be played. */
    fun play(path: String, fromMs: Long): Boolean

    fun pause()

    /** Stops and lets go of the file. */
    fun stop()

    /** False also once the file played to its end. */
    fun isPlaying(): Boolean

    fun positionMs(): Long

    /** The length of [path], or null when it cannot be read. */
    fun durationMs(path: String): Long?
}
