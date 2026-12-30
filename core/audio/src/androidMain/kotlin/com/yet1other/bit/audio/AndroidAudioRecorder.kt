package com.yet1other.bit.audio

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.yet1other.bit.audio.wav.Wav
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.VoiceFormat
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * AudioRecord: 16-bit PCM at [VoiceFormat.SAMPLE_RATE], mono, into a WAV file ([Wav]), so the note can be encoded to
 * Opus when it is sent and its parts joined by copying samples. A reading thread writes the samples; the header gets
 * its sizes when the part ends. It holds exclusive audio focus while it records, so a call or another app taking audio
 * ends the part; so does an unplugged headset (ACTION_AUDIO_BECOMING_NOISY) and a read error.
 */
internal class AndroidAudioRecorder(private val context: Context) : AudioRecorder {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val interruptions: Flow<Unit> = events

    private var take: Take? = null
    private var focus: AudioFocusRequest? = null

    /** Set when the system ended the part: what [stop] reports next. */
    private var interruptedResult: Boolean? = null

    private val noisy =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) interrupt()
            }
        }

    // The chat asks for RECORD_AUDIO before it starts a recorder; without it AudioRecord fails to initialise and this
    // returns false.
    @SuppressLint("MissingPermission")
    override fun start(path: String): Boolean {
        interruptedResult = null
        val request =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener { change -> if (change < 0) interrupt() }
                .build()
        // Refused during a call: nothing records.
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        val minimum = AudioRecord.getMinBufferSize(VoiceFormat.SAMPLE_RATE, CHANNEL, ENCODING)
        val record =
            try {
                if (minimum <= 0) throw IllegalStateException("no buffer size")
                AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        VoiceFormat.SAMPLE_RATE,
                        CHANNEL,
                        ENCODING,
                        maxOf(minimum, READ_SAMPLES * 4),
                    )
                    .also {
                        if (it.state != AudioRecord.STATE_INITIALIZED) {
                            it.release()
                            throw IllegalStateException("not initialised")
                        }
                    }
            } catch (_: Exception) {
                audio.abandonAudioFocusRequest(request)
                return false
            }
        val file = File(path)
        val output =
            try {
                BufferedOutputStream(FileOutputStream(file)).also { it.write(Wav.header(0, VoiceFormat.SAMPLE_RATE)) }
            } catch (_: Exception) {
                record.release()
                audio.abandonAudioFocusRequest(request)
                return false
            }
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("not recording")
        } catch (_: Exception) {
            record.release()
            output.close()
            file.delete()
            audio.abandonAudioFocusRequest(request)
            return false
        }
        val started = Take(record, file, output)
        started.reader = thread(name = "voice-recorder") { started.read() }
        take = started
        focus = request
        registerNoisy()
        return true
    }

    override fun level(): Float {
        // The loudest sample since the last call, on a 60 dB scale so speech fills the bar.
        val amplitude = take?.takePeak() ?: return 0f
        if (amplitude <= 0) return 0f
        val decibels = 20 * log10(amplitude / MAX_AMPLITUDE)
        return ((decibels + RANGE_DB) / RANGE_DB).coerceIn(0f, 1f)
    }

    override fun stop(): Boolean {
        interruptedResult?.let {
            interruptedResult = null
            return it
        }
        return end()
    }

    private fun interrupt() {
        if (take == null) return
        interruptedResult = end()
        events.tryEmit(Unit)
    }

    /** Stops the reading thread, fixes the header and lets go of the recorder; false when no sample was written. */
    private fun end(): Boolean {
        val current = take ?: return false
        take = null
        current.running = false
        runCatching { current.record.stop() }
        current.reader?.join()
        current.record.release()
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
        runCatching { context.unregisterReceiver(noisy) }
        val kept =
            try {
                current.output.close()
                if (current.failedToWrite || current.dataBytes == 0L) {
                    false
                } else {
                    RandomAccessFile(current.file, "rw").use {
                        it.write(Wav.header(current.dataBytes.toInt(), VoiceFormat.SAMPLE_RATE))
                    }
                    true
                }
            } catch (_: Exception) {
                false
            }
        if (!kept) current.file.delete()
        return kept
    }

    private fun registerNoisy() {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(noisy, filter)
        }
    }

    /** One part being recorded: the reading thread's state. */
    private inner class Take(val record: AudioRecord, val file: File, val output: BufferedOutputStream) {
        @Volatile var running = true
        @Volatile var failedToWrite = false
        var reader: Thread? = null

        /** Written by the reading thread, read after it is joined. */
        var dataBytes = 0L

        @Volatile private var peak = 0

        fun takePeak(): Int = peak.also { peak = 0 }

        fun read() {
            val samples = ShortArray(READ_SAMPLES)
            val bytes = ByteArray(READ_SAMPLES * 2)
            while (running) {
                val count = record.read(samples, 0, samples.size)
                if (count < 0) {
                    if (running) main.post { if (take === this) interrupt() }
                    return
                }
                var loudest = peak
                for (i in 0 until count) {
                    val sample = samples[i].toInt()
                    bytes[i * 2] = sample.toByte()
                    bytes[i * 2 + 1] = (sample shr 8).toByte()
                    loudest = maxOf(loudest, abs(sample))
                }
                peak = loudest
                // Never past VoiceFormat.MAX_MS (the chat stops at it too); a file that size cannot overflow the
                // header.
                if (dataBytes + count * 2 > MAX_DATA_BYTES) continue
                try {
                    output.write(bytes, 0, count * 2)
                    dataBytes += count * 2
                } catch (_: Exception) {
                    failedToWrite = true
                    main.post { if (take === this) interrupt() }
                    return
                }
            }
        }
    }

    private companion object {
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** 20 ms at 16 kHz: the level bar moves smoothly and the thread stops quickly. */
        const val READ_SAMPLES = 320
        const val MAX_DATA_BYTES = (VoiceFormat.MAX_MS + 1_000) * VoiceFormat.SAMPLE_RATE / 1_000 * 2
        const val MAX_AMPLITUDE = 32_767f
        const val RANGE_DB = 60f
    }
}
