package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.FrameDecoder
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.value
import platform.AVFAudio.AVAudioConverter
import platform.AVFAudio.AVAudioConverterInputStatus_HaveData
import platform.AVFAudio.AVAudioConverterInputStatus_NoDataNow
import platform.AVFAudio.AVAudioConverterOutputStatus_Error
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer

/** The other way of [NativeFrameEncoder]. */
@OptIn(ExperimentalForeignApi::class)
internal class NativeFrameDecoder(private val pcm: AVAudioFormat, private val frames: AVAudioFormat) : FrameDecoder {
    private val converter = AVAudioConverter(fromFormat = frames, toFormat = pcm)
    private val ready = SpeechFrames(SpeechFormat.SAMPLE_RATE)

    override fun decode(frame: ByteArray): ShortArray? {
        if (frame.isEmpty()) return null
        val output = AVAudioPCMBuffer(pCMFormat = pcm, frameCapacity = SpeechFormat.FRAME_SAMPLES.toUInt() * BATCH)
        var given = false
        val status =
            converter.convertToBuffer(output, error = null) { _, inputStatus ->
                if (given) {
                    inputStatus?.pointed?.value = AVAudioConverterInputStatus_NoDataNow
                    null
                } else {
                    given = true
                    inputStatus?.pointed?.value = AVAudioConverterInputStatus_HaveData
                    NativeOpus.packet(frames, frame)
                }
            }
        val channel = output.int16ChannelData?.get(0)
        if (status != AVAudioConverterOutputStatus_Error && channel != null) {
            for (i in 0 until output.frameLength.toInt()) ready.add(channel[i])
        }
        return ready.next()
    }

    /** ARC frees the converter. */
    override fun close() = Unit

    private companion object {
        const val BATCH = 3u
    }
}
