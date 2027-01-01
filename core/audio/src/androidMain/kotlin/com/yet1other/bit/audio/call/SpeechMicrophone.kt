package com.yet1other.bit.audio.call

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Process
import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.concurrent.thread
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** An AudioRecord with the phone's own echo canceller, read by a thread of its own until [close]. */
internal class SpeechMicrophone private constructor(private val record: AudioRecord) {

    /** Sound that waited is worth nothing: the oldest goes. */
    private val heard = Channel<ShortArray>(capacity = WAITING, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Completes when the phone stops giving sound. */
    val frames: Flow<ShortArray> = heard.receiveAsFlow()

    private val canceller =
        if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId) else null
    @Volatile private var running = true
    private val reader: Thread

    init {
        canceller?.enabled = true
        reader = thread(name = "call-microphone") { read() }
    }

    private fun read() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        while (running) {
            val frame = ShortArray(SpeechFormat.FRAME_SAMPLES)
            if (record.read(frame, 0, frame.size) < frame.size) break
            heard.trySend(frame)
        }
        heard.close()
    }

    fun close() {
        running = false
        runCatching { record.stop() }
        reader.join()
        canceller?.release()
        record.release()
    }

    companion object {
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val WAITING = 5
        private const val FRAMES = 4

        /** Null: the phone gave none. Without RECORD_AUDIO it gives none. */
        @SuppressLint("MissingPermission")
        fun start(): SpeechMicrophone? {
            val minimum = AudioRecord.getMinBufferSize(SpeechFormat.SAMPLE_RATE, CHANNEL, ENCODING)
            if (minimum <= 0) return null
            val record =
                try {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        SpeechFormat.SAMPLE_RATE,
                        CHANNEL,
                        ENCODING,
                        maxOf(minimum, FRAMES * SpeechFormat.FRAME_SAMPLES * Short.SIZE_BYTES),
                    )
                } catch (_: IllegalArgumentException) {
                    return null
                }
            val started =
                record.state == AudioRecord.STATE_INITIALIZED &&
                    runCatching { record.startRecording() }.isSuccess &&
                    record.recordingState == AudioRecord.RECORDSTATE_RECORDING
            if (started) return SpeechMicrophone(record)
            record.release()
            return null
        }
    }
}
