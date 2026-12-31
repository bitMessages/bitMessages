package com.yet1other.bit.audio

import com.yet1other.bit.audio.wav.wavDurationMs
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.VoiceFormat
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import platform.AVFAudio.*
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.Foundation.*
import platform.darwin.NSObjectProtocol

/**
 * AVAudioRecorder: 16-bit PCM in WAV ([VoiceFormat]; the path's .wav picks the file type), encoded to Opus when the
 * note is sent; it writes no location. A call or another app (the audio session's interruption) and an unplugged
 * headset (route change, old device unavailable) end the part. The audio session is given back when the part ends.
 */
@OptIn(ExperimentalForeignApi::class)
internal class NativeAudioRecorder : AudioRecorder {

    private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val interruptions: Flow<Unit> = events

    private var recorder: AVAudioRecorder? = null
    private var path: String? = null
    private var observers: List<NSObjectProtocol> = emptyList()
    private var interruptedResult: Boolean? = null

    override fun start(path: String): Boolean {
        interruptedResult = null
        val session = AVAudioSession.sharedInstance()
        val ready =
            session.setCategory(
                AVAudioSessionCategoryPlayAndRecord,
                mode = AVAudioSessionModeDefault,
                options = AVAudioSessionCategoryOptionDefaultToSpeaker,
                error = null,
            ) && session.setActive(true, error = null)
        if (!ready) {
            releaseAudioSession()
            return false
        }
        val settings =
            mapOf<Any?, Any?>(
                AVFormatIDKey to kAudioFormatLinearPCM.toInt(),
                AVSampleRateKey to VoiceFormat.SAMPLE_RATE.toDouble(),
                AVNumberOfChannelsKey to VoiceFormat.CHANNELS,
                AVLinearPCMBitDepthKey to VoiceFormat.BITS,
                AVLinearPCMIsFloatKey to false,
                AVLinearPCMIsBigEndianKey to false,
            )
        val created = AVAudioRecorder(uRL = NSURL.fileURLWithPath(path), settings = settings, error = null)
        created.meteringEnabled = true
        if (!created.prepareToRecord() || !created.record()) {
            created.deleteRecording()
            releaseAudioSession()
            return false
        }
        recorder = created
        this.path = path
        observe()
        return true
    }

    override fun level(): Float {
        val current = recorder ?: return 0f
        current.updateMeters()
        // dB below full scale, on a 60 dB scale so speech fills the bar.
        val decibels = current.peakPowerForChannel(0uL)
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

    /** Stops and finishes the file; it counts as kept only if its header reads as a note's. */
    private fun end(): Boolean {
        val current = recorder ?: return false
        val file = path
        recorder = null
        path = null
        observers.forEach(NSNotificationCenter.defaultCenter::removeObserver)
        observers = emptyList()
        current.stop()
        releaseAudioSession()
        return file != null && wavDurationMs(file) != null
    }

    private fun observe() {
        val center = NSNotificationCenter.defaultCenter
        val queue = NSOperationQueue.mainQueue
        observers =
            listOf(
                center.addObserverForName(AVAudioSessionInterruptionNotification, null, queue) { note: NSNotification?
                    ->
                    if (note.number(AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan.toLong())
                        interrupt()
                },
                center.addObserverForName(AVAudioSessionRouteChangeNotification, null, queue) { note: NSNotification? ->
                    if (
                        note.number(AVAudioSessionRouteChangeReasonKey) ==
                            AVAudioSessionRouteChangeReasonOldDeviceUnavailable.toLong()
                    ) {
                        interrupt()
                    }
                },
            )
    }

    private fun NSNotification?.number(key: String?): Long? =
        when (val value = this?.userInfo?.get(key)) {
            is NSNumber -> value.longLongValue
            is Number -> value.toLong()
            else -> null
        }

    private companion object {
        const val RANGE_DB = 60f
    }
}
