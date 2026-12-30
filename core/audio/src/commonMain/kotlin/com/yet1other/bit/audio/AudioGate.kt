package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.AudioShutdown
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge

/**
 * The graph's one [player] and one [recorder], made from the platform's, behind the wipe's [AudioShutdown]. Until
 * [shutDown] they only pass every call on. Main thread, as the platform parts.
 */
internal class AudioGate(
    private val platformPlayer: AudioPlayer,
    private val platformRecorder: AudioRecorder,
    /** The files the notes write beside the recorder: a decode that runs at [shutDown] writes none after it. */
    private val writes: DraftWrites,
) : AudioShutdown {

    private var shut = false

    /** A part is being recorded: [AudioRecorder.start] succeeded and [AudioRecorder.stop] has not answered it yet. */
    private var recording = false
    private val stopped = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val player: AudioPlayer =
        object : AudioPlayer by platformPlayer {
            override fun play(path: String, fromMs: Long): Boolean = !shut && platformPlayer.play(path, fromMs)
        }

    val recorder: AudioRecorder =
        object : AudioRecorder {
            override fun start(path: String): Boolean {
                if (shut) return false
                return platformRecorder.start(path).also { recording = it }
            }

            override fun level(): Float = if (shut) 0f else platformRecorder.level()

            override fun stop(): Boolean {
                if (shut) return false
                recording = false
                return platformRecorder.stop()
            }

            override val interruptions: Flow<Unit> = merge(platformRecorder.interruptions, stopped)
        }

    override fun shutDown() {
        if (shut) return
        shut = true
        // Each part is stopped even when the other throws; the first failure is reported after both were tried.
        val played = runCatching { platformPlayer.stop() }
        val recorded = runCatching {
            if (recording) {
                recording = false
                // Whatever the platform kept of the part is dropped: the chat's stop now answers false.
                platformRecorder.stop()
                stopped.tryEmit(Unit)
            }
        }
        // Last, as it may wait for a file being written: the sound and the microphone are off by then.
        writes.shutDown()
        (played.exceptionOrNull() ?: recorded.exceptionOrNull())?.let { throw it }
    }
}
