package com.yet1other.bit.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.VoiceFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.log10

/**
 * MediaRecorder: AAC-LC in MPEG-4 ([VoiceFormat]), no location set. It holds exclusive audio focus while it records,
 * so a call or another app taking audio ends the part; so does an unplugged headset (ACTION_AUDIO_BECOMING_NOISY).
 */
internal class AndroidAudioRecorder(private val context: Context) : AudioRecorder {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val interruptions: Flow<Unit> = events

    private var recorder: MediaRecorder? = null
    private var focus: AudioFocusRequest? = null

    /** Set when the system ended the part: what [stop] reports next. */
    private var interruptedResult: Boolean? = null

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) interrupt()
        }
    }

    override fun start(path: String): Boolean {
        interruptedResult = null
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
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
        val created = newRecorder()
        try {
            created.setAudioSource(MediaRecorder.AudioSource.MIC)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioChannels(VoiceFormat.CHANNELS)
            created.setAudioSamplingRate(VoiceFormat.SAMPLE_RATE)
            created.setAudioEncodingBitRate(VoiceFormat.BIT_RATE)
            created.setOutputFile(path)
            created.setOnErrorListener { _, _, _ -> interrupt() }
            created.prepare()
            created.start()
        } catch (_: Exception) {
            created.release()
            audio.abandonAudioFocusRequest(request)
            return false
        }
        recorder = created
        focus = request
        registerNoisy()
        return true
    }

    override fun level(): Float {
        // The loudest sample since the last call, on a 60 dB scale so speech fills the bar.
        val amplitude = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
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
        if (recorder == null) return
        interruptedResult = end()
        events.tryEmit(Unit)
    }

    /** Stops and lets go of the recorder; false when it wrote no playable file (stop throws then). */
    private fun end(): Boolean {
        val current = recorder ?: return false
        recorder = null
        val finished = try {
            current.stop()
            true
        } catch (_: RuntimeException) {
            false
        } finally {
            current.release()
            focus?.let(audio::abandonAudioFocusRequest)
            focus = null
            runCatching { context.unregisterReceiver(noisy) }
        }
        return finished
    }

    private fun registerNoisy() {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(noisy, filter)
        }
    }

    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()

    private companion object {
        const val MAX_AMPLITUDE = 32_767f
        const val RANGE_DB = 60f
    }
}
