package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.FrameEncoder
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.set
import kotlinx.cinterop.value
import platform.AVFAudio.AVAudioConverterInputStatus_HaveData
import platform.AVFAudio.AVAudioConverterInputStatus_NoDataNow
import platform.AVFAudio.AVAudioConverterOutputStatus_Error
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.bitRate

/** One converter of [NativeOpus] for the whole stream; between two frames it is told that nothing is there now. */
@OptIn(ExperimentalForeignApi::class)
internal class NativeFrameEncoder(pcm: AVAudioFormat, private val frames: AVAudioFormat, bitRate: Int) : FrameEncoder {
    private val converter = NativeOpus.encoder(pcm, frames, bitRate)
    private val input = AVAudioPCMBuffer(pCMFormat = pcm, frameCapacity = SpeechFormat.FRAME_SAMPLES.toUInt())
    private val ready = ArrayDeque<ByteArray>()

    override fun encode(pcm: ShortArray): ByteArray? {
        val channel = input.int16ChannelData?.get(0) ?: return null
        for (i in pcm.indices) channel[i] = pcm[i]
        input.frameLength = pcm.size.toUInt()
        val output = NativeOpus.output(converter, frames, BATCH)
        var given = false
        val status =
            converter.convertToBuffer(output, error = null) { _, inputStatus ->
                if (given) {
                    inputStatus?.pointed?.value = AVAudioConverterInputStatus_NoDataNow
                    null
                } else {
                    given = true
                    inputStatus?.pointed?.value = AVAudioConverterInputStatus_HaveData
                    input
                }
            }
        if (status != AVAudioConverterOutputStatus_Error) NativeOpus.read(output)?.let(ready::addAll)
        return ready.removeFirstOrNull()
    }

    /** ARC frees the converter. */
    override fun close() = Unit

    private companion object {
        const val BATCH = 4u
    }
}
