package com.yet1other.bit.audio

import com.yet1other.bit.audio.call.NativeOpus
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import dev.zacsweers.metro.Inject
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.set
import kotlinx.cinterop.value
import kotlinx.coroutines.withContext
import platform.AVFAudio.*

/**
 * [NativeOpus] for a whole note: it goes through one converter, which takes the samples in one buffer and gives the
 * frames as packets.
 */
@OptIn(ExperimentalForeignApi::class)
@Inject
internal class NativeSpeechCodec(private val dispatchers: AppDispatchers) : SpeechCodec {

    override suspend fun encode(pcm: ShortArray): List<ByteArray>? =
        withContext(dispatchers.default) {
            runCatching { encodeAll(pcm) }.getOrNull()
        }

    override suspend fun decode(frames: List<ByteArray>): ShortArray? =
        withContext(dispatchers.default) {
            runCatching { decodeAll(frames) }.getOrNull()
        }

    private fun encodeAll(pcm: ShortArray): List<ByteArray>? {
        if (pcm.isEmpty()) return null
        val pcmFormat = NativeOpus.pcm() ?: return null
        val opusFormat = NativeOpus.frames() ?: return null
        val converter = NativeOpus.encoder(pcmFormat, opusFormat, SpeechFormat.BIT_RATE)
        // Padded to whole frames, so the last one is not left in the converter.
        val count = (pcm.size + SpeechFormat.FRAME_SAMPLES - 1) / SpeechFormat.FRAME_SAMPLES
        val padded = count * SpeechFormat.FRAME_SAMPLES
        val input = AVAudioPCMBuffer(pCMFormat = pcmFormat, frameCapacity = padded.toUInt())
        input.frameLength = padded.toUInt()
        val channel = input.int16ChannelData?.get(0) ?: return null
        for (i in 0 until padded) channel[i] = if (i < pcm.size) pcm[i] else 0
        var given = false
        val frames = ArrayList<ByteArray>(count)
        while (true) {
            val output = NativeOpus.output(converter, opusFormat, BATCH)
            val status =
                converter.convertToBuffer(output, error = null) { _, inputStatus ->
                    if (given) {
                        inputStatus?.pointed?.value = AVAudioConverterInputStatus_EndOfStream
                        null
                    } else {
                        given = true
                        inputStatus?.pointed?.value = AVAudioConverterInputStatus_HaveData
                        input
                    }
                }
            if (status == AVAudioConverterOutputStatus_Error) return null
            frames += NativeOpus.read(output) ?: return null
            if (status != AVAudioConverterOutputStatus_HaveData) break
        }
        return frames.ifEmpty { null }
    }

    private fun decodeAll(frames: List<ByteArray>): ShortArray? {
        if (frames.isEmpty()) return null
        val pcmFormat = NativeOpus.pcm() ?: return null
        val opusFormat = NativeOpus.frames() ?: return null
        val converter = AVAudioConverter(fromFormat = opusFormat, toFormat = pcmFormat)
        var next = 0
        val out = ArrayList<ShortArray>()
        while (true) {
            val output = AVAudioPCMBuffer(pCMFormat = pcmFormat, frameCapacity = OUTPUT_SAMPLES)
            val status =
                converter.convertToBuffer(output, error = null) { _, inputStatus ->
                    if (next >= frames.size) {
                        inputStatus?.pointed?.value = AVAudioConverterInputStatus_EndOfStream
                        null
                    } else {
                        val frame = frames[next++]
                        inputStatus?.pointed?.value = AVAudioConverterInputStatus_HaveData
                        NativeOpus.packet(opusFormat, frame)
                    }
                }
            if (status == AVAudioConverterOutputStatus_Error) return null
            val length = output.frameLength.toInt()
            val channel = output.int16ChannelData?.get(0)
            if (length > 0 && channel != null) out += ShortArray(length) { channel[it] }
            if (status != AVAudioConverterOutputStatus_HaveData) break
        }
        val all = ShortArray(out.sumOf { it.size })
        var at = 0
        for (piece in out) {
            piece.copyInto(all, at)
            at += piece.size
        }
        return all
    }

    private companion object {
        const val BATCH = 256u
        const val OUTPUT_SAMPLES = 16_000u
    }
}
