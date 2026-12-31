package com.yet1other.bit.audio

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import dev.zacsweers.metro.Inject
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.withContext
import platform.AVFAudio.*
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatOpus
import platform.posix.memcpy

/**
 * AVAudioConverter with `kAudioFormatOpus` (ADR-047 §2): checked on a Mac, where 16 kHz mono at 12 kbit/s constant
 * gives 30 B per 20 ms and its own decoder reads them; not yet on an iPhone. A whole note goes through one converter,
 * which takes the samples in one buffer and gives the frames as packets.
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

    private fun pcmFormat(): AVAudioFormat? =
        AVAudioFormat(
            commonFormat = AVAudioPCMFormatInt16,
            sampleRate = SpeechFormat.SAMPLE_RATE.toDouble(),
            channels = 1u,
            interleaved = true,
        )

    private fun opusFormat(): AVAudioFormat? = memScoped {
        val description =
            alloc<AudioStreamBasicDescription>().apply {
                mSampleRate = SpeechFormat.SAMPLE_RATE.toDouble()
                mFormatID = kAudioFormatOpus
                mFormatFlags = 0u
                mBytesPerPacket = 0u
                mFramesPerPacket = SpeechFormat.FRAME_SAMPLES.toUInt()
                mBytesPerFrame = 0u
                mChannelsPerFrame = 1u
                mBitsPerChannel = 0u
                mReserved = 0u
            }
        AVAudioFormat(streamDescription = description.ptr)
    }

    private fun encodeAll(pcm: ShortArray): List<ByteArray>? {
        if (pcm.isEmpty()) return null
        val pcmFormat = pcmFormat() ?: return null
        val opusFormat = opusFormat() ?: return null
        val converter = AVAudioConverter(fromFormat = pcmFormat, toFormat = opusFormat)
        converter.bitRate = SpeechFormat.BIT_RATE.toLong()
        converter.bitRateStrategy = AVAudioBitRateStrategy_Constant
        // Padded to whole frames, so the last one is not left in the converter.
        val count = (pcm.size + SpeechFormat.FRAME_SAMPLES - 1) / SpeechFormat.FRAME_SAMPLES
        val padded = count * SpeechFormat.FRAME_SAMPLES
        val input = AVAudioPCMBuffer(pCMFormat = pcmFormat, frameCapacity = padded.toUInt())
        input.frameLength = padded.toUInt()
        val channel = input.int16ChannelData?.get(0) ?: return null
        for (i in 0 until padded) channel[i] = if (i < pcm.size) pcm[i] else 0
        var given = false
        val frames = ArrayList<ByteArray>(count)
        val packetSize = maxOf(converter.maximumOutputPacketSize, MIN_PACKET_BYTES)
        while (true) {
            val output =
                AVAudioCompressedBuffer(format = opusFormat, packetCapacity = BATCH, maximumPacketSize = packetSize)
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
            val descriptions = output.packetDescriptions
            val data = output.data?.reinterpret<ByteVar>()
            for (k in 0 until output.packetCount.toInt()) {
                val description = descriptions?.get(k) ?: return null
                val size = description.mDataByteSize.toInt()
                if (size > 0) frames += ((data ?: return null) + description.mStartOffset)!!.readBytes(size)
            }
            if (status != AVAudioConverterOutputStatus_HaveData) break
        }
        return frames.ifEmpty { null }
    }

    private fun decodeAll(frames: List<ByteArray>): ShortArray? {
        if (frames.isEmpty()) return null
        val pcmFormat = pcmFormat() ?: return null
        val opusFormat = opusFormat() ?: return null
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
                        packet(opusFormat, frame)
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

    /** One Opus frame as a compressed buffer of one packet. */
    private fun packet(format: AVAudioFormat, frame: ByteArray): AVAudioCompressedBuffer {
        val buffer =
            AVAudioCompressedBuffer(format = format, packetCapacity = 1u, maximumPacketSize = frame.size.toLong())
        frame.usePinned { memcpy(buffer.data, it.addressOf(0), frame.size.toULong()) }
        buffer.packetDescriptions?.get(0)?.apply {
            mStartOffset = 0
            mVariableFramesInPacket = 0u
            mDataByteSize = frame.size.toUInt()
        }
        buffer.packetCount = 1u
        buffer.byteLength = frame.size.toUInt()
        return buffer
    }

    private companion object {
        const val BATCH = 256u
        const val MIN_PACKET_BYTES = 1_500L
        const val OUTPUT_SAMPLES = 16_000u
    }
}
