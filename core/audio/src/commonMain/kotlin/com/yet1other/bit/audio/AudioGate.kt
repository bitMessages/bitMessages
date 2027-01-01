package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.AudioShutdown
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update

/**
 * The graph's one [player] and one [recorder], made from the platform's, behind the wipe's [AudioShutdown]. Until
 * [shutDown] they only pass every call on, but for the time in which a call has the sound of the phone ([giveWay]).
 * Main thread, as the platform parts; [takeBack] is for any.
 */
internal class AudioGate(
    private val platformPlayer: AudioPlayer,
    private val platformRecorder: AudioRecorder,
    /** The files the notes write beside the recorder: a decode that runs at [shutDown] writes none after it. */
    private val writes: DraftWrites,
) : AudioShutdown {

    private var shut = false

    /** Calls that have the sound. More than one only for the moment in which one takes it from the other. */
    private val calls = MutableStateFlow(0)
    private val closed: Boolean
        get() = shut || calls.value > 0

    /** A part is being recorded: [AudioRecorder.start] succeeded and [AudioRecorder.stop] has not answered it yet. */
    private var recording = false

    /** What [AudioRecorder.stop] answers for the part that a call ended. */
    private var kept: Boolean? = null
    private val stopped = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val player: AudioPlayer =
        object : AudioPlayer by platformPlayer {
            override fun play(path: String, fromMs: Long): Boolean = !closed && platformPlayer.play(path, fromMs)
        }

    val recorder: AudioRecorder =
        object : AudioRecorder {
            override fun start(path: String): Boolean {
                if (closed) return false
                kept = null
                return platformRecorder.start(path).also { recording = it }
            }

            override fun level(): Float = if (shut) 0f else platformRecorder.level()

            override fun stop(): Boolean {
                if (shut) return false
                kept?.let {
                    kept = null
                    return it
                }
                recording = false
                return platformRecorder.stop()
            }

            override val interruptions: Flow<Unit> = merge(platformRecorder.interruptions, stopped)
        }

    /** A call takes the sound: what plays or is recorded ends, and nothing starts before [takeBack]. False: shut. */
    fun giveWay(): Boolean {
        if (shut) return false
        calls.update { it + 1 }
        platformPlayer.stop()
        if (recording) {
            recording = false
            kept = platformRecorder.stop()
            stopped.tryEmit(Unit)
        }
        return true
    }

    /** One for each [giveWay]. */
    fun takeBack() {
        calls.update { it - 1 }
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
